package com.maxx.voice

import com.maxx.voice.*
import com.maxx.voice.core.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCommandParserTest {

    @Test
    fun scrollDownVariations_mapToSameAction() {
        val phrases = listOf(
            "Scroll down.",
            "Niche scroll karo.",
            "Thoda neeche jao.",
            "Move down.",
            "नीचे स्क्रॉल करो",
            "Hey Maxx, neeche scroll karo"
        )
        for (phrase in phrases) {
            val cmd = LocalCommandParser.parse(phrase)
            assertNotNull("Expected match for: $phrase", cmd)
            assertEquals("Failed for: $phrase", ActionType.SCROLL, cmd?.action)
            assertEquals("Wrong direction for: $phrase", Direction.DOWN, cmd?.direction)
        }
    }

    @Test
    fun backVariations_mapToBackAction() {
        val phrases = listOf("Back.", "Peeche jao.", "Ek step wapas.", "Go back.", "पीछे जाओ")
        for (phrase in phrases) {
            val cmd = LocalCommandParser.parse(phrase)
            assertEquals("Failed for: $phrase", ActionType.BACK, cmd?.action)
        }
    }

    @Test
    fun clickTargetVariations_extractTargetName() {
        val phrases = listOf(
            "Search button click karo.",
            "Search dabao.",
            "Find search and tap.",
            "Click Search"
        )
        for (phrase in phrases) {
            val cmd = LocalCommandParser.parse(phrase)
            assertEquals("Failed for: $phrase", ActionType.CLICK, cmd?.action)
            assertEquals("Wrong target for: $phrase", "search", cmd?.target)
        }
    }

    @Test
    fun doubleClickAndLongPress_parseCorrectly() {
        val dc = LocalCommandParser.parse("Double click Like")
        assertEquals(ActionType.DOUBLE_CLICK, dc?.action)
        assertEquals("like", dc?.target)

        val lp = LocalCommandParser.parse("Long press Message")
        assertEquals(ActionType.LONG_PRESS, lp?.action)
        assertEquals("message", lp?.target)
    }

    @Test
    fun swipesAndGlobalNavigation_parseCorrectly() {
        assertEquals(ActionType.HOME, LocalCommandParser.parse("Go home")?.action)
        assertEquals(ActionType.RECENTS, LocalCommandParser.parse("Open recent apps")?.action)
        assertEquals(Direction.LEFT, LocalCommandParser.parse("Swipe left")?.direction)
        assertEquals(Direction.RIGHT, LocalCommandParser.parse("Swipe right")?.direction)
        assertEquals(Direction.TOP, LocalCommandParser.parse("Scroll to top")?.direction)
        assertEquals(Direction.BOTTOM, LocalCommandParser.parse("Scroll to bottom")?.direction)
    }

    @Test
    fun typeText_preservesOriginalCasing() {
        val cmd = LocalCommandParser.parse("Type Hello Maxx")
        assertEquals(ActionType.TYPE_TEXT, cmd?.action)
        assertEquals("Hello Maxx", cmd?.text)

        val hi = LocalCommandParser.parse("Likho Namaste India")
        assertEquals(ActionType.TYPE_TEXT, hi?.action)
        assertEquals("Namaste India", hi?.text)
    }

    @Test
    fun openAppAndScreenReading_parseCorrectly() {
        val openYt = LocalCommandParser.parse("YouTube kholo")
        assertEquals(ActionType.OPEN_APP, openYt?.action)
        assertEquals("youtube", openYt?.appName)

        assertEquals(ActionType.READ_SCREEN, LocalCommandParser.parse("Read current screen")?.action)
        assertEquals(ActionType.READ_SCREEN, LocalCommandParser.parse("स्क्रीन पढ़ो")?.action)
        assertEquals(ActionType.STOP, LocalCommandParser.parse("Emergency stop")?.action)
        assertEquals(ActionType.STOP, LocalCommandParser.parse("रुको")?.action)
    }

    @Test
    fun complexOpenEndedPhrase_returnsNullForAiFallback() {
        assertNull(LocalCommandParser.parse("Find the third video from the top and tell me who uploaded it"))
    }
}

class ActionJsonValidatorTest {

    @Test
    fun validActions_passValidation() {
        val clickRes = ActionJsonValidator.parseAndValidate("""{"action":"click","target":"Search button"}""")
        assertTrue(clickRes is ActionJsonValidator.ValidationResult.Valid)
        val clickCmd = (clickRes as ActionJsonValidator.ValidationResult.Valid).command
        assertEquals(ActionType.CLICK, clickCmd.action)
        assertEquals("Search button", clickCmd.target)

        val scrollRes = ActionJsonValidator.parseAndValidate("""```json
            {"action":"scroll","direction":"down"}
            ```""".trimIndent())
        assertTrue(scrollRes is ActionJsonValidator.ValidationResult.Valid)
        val scrollCmd = (scrollRes as ActionJsonValidator.ValidationResult.Valid).command
        assertEquals(ActionType.SCROLL, scrollCmd.action)
        assertEquals(Direction.DOWN, scrollCmd.direction)

        val openRes = ActionJsonValidator.parseAndValidate("""{"action":"open_app","app_name":"YouTube"}""")
        assertTrue(openRes is ActionJsonValidator.ValidationResult.Valid)
        assertEquals("YouTube", (openRes as ActionJsonValidator.ValidationResult.Valid).command.appName)
    }

    @Test
    fun shellOrExecCommands_areRejected() {
        val shellRes = ActionJsonValidator.parseAndValidate("""{"action":"shell","shell_command":"rm -rf /"}""")
        assertTrue(shellRes is ActionJsonValidator.ValidationResult.Invalid)

        val adbRes = ActionJsonValidator.parseAndValidate("""{"action":"click","target":"ok","adb":"input tap 10 10"}""")
        assertTrue(adbRes is ActionJsonValidator.ValidationResult.Invalid)
    }

    @Test
    fun missingRequiredParameters_areRejected() {
        val missingTarget = ActionJsonValidator.parseAndValidate("""{"action":"click"}""")
        assertTrue(missingTarget is ActionJsonValidator.ValidationResult.Invalid)

        val badScrollDir = ActionJsonValidator.parseAndValidate("""{"action":"scroll","direction":"left"}""")
        assertTrue(badScrollDir is ActionJsonValidator.ValidationResult.Invalid)

        val missingText = ActionJsonValidator.parseAndValidate("""{"action":"type_text","text":""}""")
        assertTrue(missingText is ActionJsonValidator.ValidationResult.Invalid)
    }
}

class SafetyGuardTest {

    @Test
    fun duplicateCommandWithinWindow_isDetected() {
        var now = 10_000L
        val guard = SafetyGuard(duplicateWindowMs = 1_800L, clock = { now })
        val cmd = ActionCommand(ActionType.SCROLL, direction = Direction.DOWN)

        assertFalse(guard.isDuplicateCommand(cmd))
        now += 500L
        assertTrue(guard.isDuplicateCommand(cmd))
        now += 2_000L
        assertFalse(guard.isDuplicateCommand(cmd))
    }

    @Test
    fun destructiveFinancialAndSendActions_requireConfirmation() {
        val guard = SafetyGuard()

        val pay = guard.evaluate(ActionCommand(ActionType.CLICK, target = "Pay Now"))
        assertEquals(SafetyRisk.NEEDS_CONFIRMATION, pay.risk)

        val delete = guard.evaluate(ActionCommand(ActionType.CLICK, target = "Delete account"))
        assertEquals(SafetyRisk.NEEDS_CONFIRMATION, delete.risk)

        val send = guard.evaluate(ActionCommand(ActionType.CLICK, target = "Send message"))
        assertEquals(SafetyRisk.NEEDS_CONFIRMATION, send.risk)

        val safe = guard.evaluate(ActionCommand(ActionType.CLICK, target = "Search"))
        assertEquals(SafetyRisk.SAFE, safe.risk)
    }

    @Test
    fun passwordFieldTyping_isBlocked() {
        val guard = SafetyGuard()
        val passwordEl = UiElement(
            index = 0,
            text = "",
            contentDescription = "Password",
            viewId = "id/pass",
            className = "android.widget.EditText",
            packageName = "com.example",
            bounds = ElementBounds(0, 0, 200, 80),
            isClickable = true,
            isLongClickable = false,
            isScrollable = false,
            isEditable = true,
            isFocusable = true,
            isFocused = true,
            isPassword = true
        )

        val assessment = guard.evaluate(ActionCommand(ActionType.TYPE_TEXT, text = "my-secret"), passwordEl)
        assertEquals(SafetyRisk.BLOCKED, assessment.risk)
    }

    @Test
    fun emergencyStop_blocksSubsequentCommandsUntilCleared() {
        val guard = SafetyGuard()
        guard.triggerEmergencyStop()
        val res = guard.evaluate(ActionCommand(ActionType.SCROLL, direction = Direction.DOWN))
        assertEquals(SafetyRisk.BLOCKED, res.risk)

        guard.clearEmergencyStop()
        val res2 = guard.evaluate(ActionCommand(ActionType.SCROLL, direction = Direction.DOWN))
        assertEquals(SafetyRisk.SAFE, res2.risk)
    }
}

class ScreenRecognitionEngineTest {

    private fun makeEl(
        index: Int,
        text: String,
        desc: String = "",
        top: Int = index * 120,
        clickable: Boolean = true,
        isPassword: Boolean = false
    ) = UiElement(
        index = index,
        text = text,
        contentDescription = desc,
        viewId = "com.example:id/el_$index",
        className = "android.widget.Button",
        packageName = "com.example",
        bounds = ElementBounds(10, top, 300, top + 90),
        isClickable = clickable,
        isLongClickable = false,
        isScrollable = false,
        isEditable = false,
        isFocusable = true,
        isFocused = false,
        isPassword = isPassword
    )

    @Test
    fun uniqueTarget_returnsUniqueMatch() {
        val snapshot = ScreenSnapshot(
            timestampMs = 0L,
            packageName = "com.google.android.youtube",
            windowTitle = "YouTube",
            elements = listOf(
                makeEl(0, "Home"),
                makeEl(1, "", desc = "Search"),
                makeEl(2, "Subscriptions")
            ),
            screenWidth = 1080,
            screenHeight = 2400
        )

        val result = ScreenRecognitionEngine.findTarget(snapshot, "Search")
        assertTrue(result is TargetMatchResult.UniqueMatch)
        assertEquals(1, (result as TargetMatchResult.UniqueMatch).element.index)
    }

    @Test
    fun twoSimilarButtons_returnsAmbiguousMatchInsteadOfGuessing() {
        val snapshot = ScreenSnapshot(
            timestampMs = 0L,
            packageName = "com.example",
            windowTitle = "Shop",
            elements = listOf(
                makeEl(0, "Review order", top = 100),
                makeEl(1, "Review items", top = 300)
            ),
            screenWidth = 1080,
            screenHeight = 2400
        )

        val result = ScreenRecognitionEngine.findTarget(snapshot, "Review")
        assertTrue("Expected AmbiguousMatch when two similar targets exist", result is TargetMatchResult.AmbiguousMatch)
        assertEquals(2, (result as TargetMatchResult.AmbiguousMatch).candidates.size)
    }

    @Test
    fun passwordFields_areExcludedFromTargetMatching() {
        val snapshot = ScreenSnapshot(
            timestampMs = 0L,
            packageName = "com.example.bank",
            windowTitle = "Login",
            elements = listOf(
                makeEl(0, "secret123", isPassword = true)
            ),
            screenWidth = 1080,
            screenHeight = 2400
        )

        val result = ScreenRecognitionEngine.findTarget(snapshot, "secret123")
        assertTrue(result is TargetMatchResult.NoMatch)
    }
}
