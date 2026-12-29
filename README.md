<div align="center">

<img src="assets/logo.png" alt="Maxx Logo" width="110" />

<h1>Maxx</h1>

<p><strong>Voice-controlled Android assistant with a draggable Floating Mic overlay — built for English, Hindi &amp; Hinglish.</strong></p>

<p> <a href="https://github.com/Ashish-434/maxx/releases/latest"> <img src="https://img.shields.io/github/v/release/Ashish-434/maxx?style=for-the-badge&color=2ea44f" alt="Latest Release" /> </a> <a href="https://github.com/Ashish-434/maxx/releases"> <img src="https://img.shields.io/github/downloads/Ashish-434/maxx/total?style=for-the-badge&color=0969da" alt="Total Downloads" /> </a> <a href="https://github.com/Ashish-434/maxx/stargazers"> <img src="https://img.shields.io/github/stars/Ashish-434/maxx?style=for-the-badge&color=e3b341" alt="GitHub Stars" /> </a> <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026%2B)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 8.0+" /> <a href="LICENSE"> <img src="https://img.shields.io/github/license/Ashish-434/maxx?style=for-the-badge&color=8957e5" alt="MIT License" /> </a> </p>

</div>

---

## Visual Showcase

<div align="center">

<img src="assets/hero-ui.png" alt="Maxx App Dashboard and Floating Mic Preview" width="820" /> <br /> <sub><strong>Main Dashboard</strong> — Switch languages (English, Hindi, Hinglish), monitor live voice status, or trigger Emergency Stop in one tap.</sub>

<br /><br />

<table> <tr> <td align="center" width="50%"> <img src="assets/card-floating-mic.png" alt="Floating Mic Overlay Preview" width="380" /> <br /> <strong>Floating Mic Over Any App</strong> <br /> <sub>Drag anywhere on screen. Tap to listen, long-press for Emergency Stop.</sub> </td> <td align="center" width="50%"> <img src="assets/card-safety-guard.png" alt="Built-in Safety Guard Preview" width="380" /> <br /> <strong>Built-in Safety Guard</strong> <br /> <sub>Blocks risky actions (payments, uninstalls, resets) before execution.</sub> </td> </tr> </table>

<br />

<img src="assets/feature-strip.png" alt="Maxx Core Capabilities Strip" width="820" /> <br /> <sub><strong>Core Pipeline</strong> — Speech Recognition · Multilingual Parser · Accessibility Operator · Safety Guard · Optional AI Fallback</sub>

</div>

---

## Download

<div align="center">

<p> <a href="https://github.com/Ashish-434/maxx/releases/download/v1.0.0/Maxx-v1.0.0.apk"> <img src="assets/btn-download-apk.svg" alt="Download Maxx APK for Android" width="260" /> </a> &nbsp;&nbsp; <a href="https://github.com/Ashish-434/maxx/releases"> <img src="assets/btn-all-releases.svg" alt="View All Releases" width="210" /> </a> </p>

<p> <strong>Direct links:</strong> <a href="https://github.com/Ashish-434/maxx/releases/download/v1.0.0/Maxx-v1.0.0.apk">Download APK (v1.0.0)</a> &nbsp;·&nbsp; <a href="https://github.com/Ashish-434/maxx/releases">All Releases &amp; Changelogs</a> </p>

</div>

> **Android Installation & Signing Note:**
>
> * **Install unknown apps:** Because this APK is hosted directly on GitHub Releases instead of Google Play, Android will ask you to allow **Install unknown apps** for your browser or file manager the first time you install it.
> * **APK signing:** Debug and release builds use different signing keys. If you previously installed a debug build and are upgrading to a release-signed APK (or vice versa), uninstall the older version first before installing the new APK.

---

## What You Can Do

* **Launch Apps Hands-Free:** Open any installed app with natural voice commands — e.g., *"Open WhatsApp"*, *"YouTube kholo"*, or *"Open Settings"*.
* **Tap, Scroll & Navigate Any Screen:** Interact with buttons and menus via Android Accessibility — e.g., *"Tap Search"*, *"Scroll down"*, *"Go back"*, or *"Home par jao"*.
* **Trigger Voice From Any App:** Use the draggable **Floating Mic** button while browsing, chatting, or watching videos; tap once to start/stop listening, or long-press for instant **Emergency Stop**.
* **Dictate & Enter Text:** Speak text directly into active input fields — e.g., *"Type good morning"* or *"Search weather"*.
* **Stay Protected Automatically:** Built-in **Safety Guard** intercepts high-risk actions such as payments, app uninstalls, or system resets unless explicitly allowed.
* **Extend with Optional AI Fallback:** Add an OpenAI-compatible API endpoint in Settings when you want deeper reasoning for complex multi-step commands.

---

## Features

* **Floating Mic Overlay**: Draggable on-screen mic button—tap to start/stop listening from any app, long-press for Emergency Stop.
* **Multilingual Voice Commands**: Supports English, Hindi, and Hinglish commands (open apps, tap buttons, scroll, navigate back/home, type text).
* **Optional AI Fallback**: Connects to an OpenAI-compatible API when a command needs extra reasoning.
* **Built-in Safety Guard**: Blocks risky actions (payments, uninstalls, system resets) unless explicitly allowed, plus a one-tap Emergency Stop.

## Project Structure (38 Files)

Every file in this maxxsitory is organized into a small, flat layout so you can find anything quickly:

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
├── assets/                            # Static README images & SVG download buttons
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
        │   │   │   ├── Settingsmaxxsitory.kt     # Saves language, API key, and preferences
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

1. Open the maxxsitory folder in **Android Studio** (Hedgehog or newer).
2. Wait for Gradle sync to finish.
3. Click **Run** (or **Build > Build Bundle(s) / APK(s) > Build APK(s)**).

### Option 2: Command Line

```bash
# Run unit tests and build debug APK
./gradlew testDebugUnitTest assembleDebug
```

The compiled APK will be created at: `app/build/outputs/apk/debug/app-debug.apk`

### Option 3: GitHub Actions (No Local Setup)

Push this maxxsitory to GitHub. The included `.github/workflows/android-ci.yml` workflow automatically runs unit tests and builds the debug APK on every push.

## Required Permissions (Android 8.0+ / API 26+)

* **Microphone (`RECORD_AUDIO`)**: Captures spoken voice commands.
* **Display Over Other Apps (`SYSTEM_ALERT_WINDOW`)**: Renders the draggable Floating Mic button.
* **Accessibility Service**: Reads on-screen controls and performs taps, scrolls, and text input.
* **Notifications (`POST_NOTIFICATIONS`)**: Keeps the Floating Mic foreground service visible on Android 13+.

## License

This project is licensed under the [MIT License](https://www.google.com/search?q=LICENSE).
