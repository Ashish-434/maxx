# Maxx

Maxx is a voice-controlled Android assistant built with Kotlin and Jetpack Compose. It listens to spoken commands in English, Hindi, or Hinglish, translates them into on-screen actions using Android's Accessibility Service, and includes a draggable **Floating Mic** button that works over any app.

## Features

- **Floating Mic Overlay**: Draggable on-screen mic button—tap to start/stop listening from any app, long-press for Emergency Stop.
- **Multilingual Voice Commands**: Supports English, Hindi, and Hinglish commands (open apps, tap buttons, scroll, navigate back/home, type text).
- **Optional AI Fallback**: Connects to an OpenAI-compatible API when a command needs extra reasoning.
- **Built-in Safety Guard**: Blocks risky actions (payments, uninstalls, system resets) unless explicitly allowed, plus a one-tap Emergency Stop.

## Project Structure (38 Files)

Every file in this repository is organized into a small, flat layout so you can find anything quickly:

```text
maxx/
├── README.md                          # Project overview and file guide
├── LICENSE                            # MIT License
├── .gitignore                         # Ignores build outputs and local IDE files
├── build.gradle.kts                   # Top-level Gradle plugins
├── settings.gradle.kts                # Project name and app module
├── gradle.properties                  # Gradle memory and Compose settings
├── gradlew / gradlew.bat              # Gradle wrapper scripts (Linux/macOS/Windows)
├── gradle/wrapper/                    # Gradle wrapper launcher & version config
├── .github/workflows/android-ci.yml   # Automatic GitHub Actions build & test workflow
└── app/
    ├── build.gradle.kts               # App ID (com.maxx.voice), SDK versions, dependencies
    ├── proguard-rules.pro             # Release build shrinker rules
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml    # Permissions, MainActivity, and background services
        │   ├── java/com/maxx/voice/
        │   │   ├── MaxxApp.kt         # App startup & shared state holder
        │   │   ├── MainActivity.kt    # Entry activity & permission launchers
        │   │   ├── Models.kt          # Shared data classes (commands, plans, UI state)
        │   │   ├── core/
        │   │   │   ├── AccessibilityOperator.kt  # Reads screen elements & performs taps/scrolls
        │   │   │   ├── ActionExecutor.kt         # Runs parsed actions step-by-step
        │   │   │   ├── AiApiClient.kt            # Optional HTTP client for AI fallback
        │   │   │   ├── CommandParser.kt          # Turns speech text into structured actions
        │   │   │   ├── FloatingMicService.kt     # Draggable Floating Mic overlay service
        │   │   │   ├── MaxxOrchestrator.kt       # Coordinates voice, parser, safety, and execution
        │   │   │   ├── SafetyGuard.kt            # Checks commands against safety rules
        │   │   │   ├── ScreenCapture.kt          # Optional MediaProjection screen capture service
        │   │   │   ├── SettingsRepository.kt     # Saves language, API key, and preferences
        │   │   │   └── VoiceController.kt        # Manages Android SpeechRecognizer
        │   │   └── ui/
        │   │       ├── ThemeAndLogo.kt           # Colors, typography, and Maxx logo composable
        │   │       └── MaxxScreens.kt            # All app screens (Home, Commands, Setup, Settings)
        │   └── res/
        │       ├── drawable/                     # Adaptive icon background & mic vector
        │       ├── drawable-nodpi/               # Maxx app logo & launcher foreground PNGs
        │       ├── mipmap-anydpi-v26/            # Adaptive launcher icon definition
        │       ├── values/                       # App name, strings, and Material theme
        │       └── xml/                          # Accessibility service XML configuration
        └── test/java/com/maxx/voice/
            └── MaxxCoreTests.kt       # Unit tests for command parsing & safety rules
```

## How to Build

### Option 1: Android Studio
1. Open the repository folder in **Android Studio** (Hedgehog or newer).
2. Wait for Gradle sync to finish.
3. Click **Run** (or **Build > Build Bundle(s) / APK(s) > Build APK(s)**).

### Option 2: Command Line
```bash
# Run unit tests and build debug APK
./gradlew testDebugUnitTest assembleDebug
```
The compiled APK will be created at:
`app/build/outputs/apk/debug/app-debug.apk`

### Option 3: GitHub Actions (No Local Setup)
Push this repository to GitHub. The included `.github/workflows/android-ci.yml` workflow automatically runs unit tests and builds the debug APK on every push.

## Required Permissions (Android 8.0+ / API 26+)

- **Microphone (`RECORD_AUDIO`)**: Captures spoken voice commands.
- **Display Over Other Apps (`SYSTEM_ALERT_WINDOW`)**: Renders the draggable Floating Mic button.
- **Accessibility Service**: Reads on-screen controls and performs taps, scrolls, and text input.
- **Notifications (`POST_NOTIFICATIONS`)**: Keeps the Floating Mic foreground service visible on Android 13+.
