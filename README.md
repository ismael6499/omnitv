# OmniTV 📺⚡

[![GitHub Release](https://img.shields.io/github/v/release/ismael6499/omnitv?color=blue&style=flat-square)](https://github.com/ismael6499/omnitv/releases)
[![Platform](https://img.shields.io/badge/Platform-Android%20TV%20%7C%20Google%20TV-green?style=flat-square)](https://android.com/tv/)
[![SmartTube AI](https://img.shields.io/badge/SmartTube-AI%20Chat%20%26%20Assistant-FF0000?style=flat-square&logo=youtube)](https://github.com/ismael6499/omnitv)
[![Gemini AI](https://img.shields.io/badge/Gemini%20AI-Video%20Intelligence-4285F4?style=flat-square&logo=google)](https://github.com/ismael6499/omnitv)
[![Voice Remote](https://img.shields.io/badge/Voice%20Search-Remote%20Mic-8A2BE2?style=flat-square)](https://github.com/ismael6499/omnitv)
[![API](https://img.shields.io/badge/API-24%2B-orange?style=flat-square)](https://android.com)
[![License](https://img.shields.io/badge/License-MIT-purple?style=flat-square)](LICENSE)

> **Topics:** `android-tv` `google-tv` `chromecast` `smarttube` `youtube` `ai-assistant` `gemini` `openrouter` `video-summary` `text-translator` `comment-translator` `youtube-comments` `ocr` `lens-ai` `remote-remapper` `accessibility-service` `screen-dimmer` `oled-saver` `sleep-timer` `subtitle-translation`

**OmniTV** is an all-in-one power-tool, AI copilot, and accessibility suite engineered specifically for **Android TV** and **Google TV** (Chromecast with Google TV, Google TV Streamer, Xiaomi Mi Box, Nvidia Shield, smart TVs, and more).

Operating as an Accessibility Service, OmniTV adds remote-friendly tools on top of Android TV apps: a **SmartTube & YouTube AI Video Assistant with TV Remote Voice Chat**, a **Text Translator for screen text and YouTube comment threads**, a Quick Menu, customizable remote key remapping, eye-care screen filters, OLED burn-in protection, scheduled sleep timers, and on-device live subtitle translation.

---

## ✨ Features

### 🤖 SmartTube & YouTube AI Video Assistant & Voice Chat (Premier Feature)
- **YouTube TV-Style Side Drawer**: 540dp non-intrusive translucent side drawer that overlays seamlessly beside active video playback (**SmartTube** & **YouTube TV**) without pausing, resizing, or interrupting your stream.
- **🎙️ Remote Voice Recognition**: Speak naturally into your TV remote microphone by pressing **[ 🎙️ Hablar ]** or the remote's Voice Assist button. OmniTV transcribes your question on-device with zero app switching or screen takeovers.
- **⚡ One-Click Smart Actions**: Instant preset pills for deep video understanding:
  - `📝 Resumir Video`: High-yield overview and executive summary of the entire video.
  - `💡 Puntos Clave`: Bulleted core takeaways and crucial arguments.
  - `🎯 Conclusiones`: Main decisions, verdicts, and final thoughts.
  - `⏱️ Momentos Clave`: Chronological breakdown and topic index with exact timestamps.
- **⏱️ Interactive Clickable Timestamps**: AI-generated timestamps (e.g. `[ ⏱️ 04:15 ]`) render as high-contrast D-pad interactive badges. Pressing **OK / D-Pad Center** immediately jumps video playback in SmartTube / YouTube to the exact second.
- **💬 Conversational Memory & Video Persistence**: Remembers full multi-turn conversation and context for the currently playing video across service reloads and screen standby. Reset cleanly at any time with **[ 🔄 Nuevo chat ]**.
- **💬 Persistent Follow-Up Questions**: Each answer keeps its three follow-up question buttons in the conversation history, so you can return and choose them later. Replies captured by voice put **Talk again** first, followed by the three questions.
- **🌐 Optional Automatic Web Search**: When Web is enabled, the assistant searches the web if the transcript or conversation does not contain enough information, or when external/current facts are needed. It can search proactively even when you do not explicitly ask, and includes returned source links. Gemini uses Google Search grounding; OpenRouter uses its web-search tool.
- **🚫 Question Deduplication**: AI dynamically generates relevant follow-up questions while actively ensuring questions already asked are never repeated.
- **🔄 Live Video Auto-Detection**: Actively tracks background video transitions in SmartTube and YouTube; automatically refreshes the active video ID and title when you switch videos.
- **🧠 Dynamic Multi-Model AI Engine**: Use Google Gemini or browse OpenRouter's live text and vision model catalogs. Models show free/paid status and an intelligence score when available. Automatic OpenRouter mode retries other free models without falling back to paid models.

### 🎮 Remote Button Remapper & Multi-Action Engine
- Intercept and remap remote buttons (Mute, YouTube, TV Input, Color keys, etc.).
- Supports **Single Click**, **Double Click**, **Triple Click**, **Long Press**, and **Key Combinations**.
- Assign actions: **Open AI Summary Overlay**, Voice Dictation into the focused app text field, Toggle Quick Menu, Cycle Brightness, Screen Dimmer, Blue Light Filter, Sleep Timer, Take Screenshot, Mute/Unmute, Open Apps, or Translate Subtitles.

### 🪟 Non-Intrusive Quick Menu Overlay
- Built using `TYPE_ACCESSIBILITY_OVERLAY` (`FLAG_NOT_TOUCH_MODAL | FLAG_LAYOUT_IN_SCREEN`).
- Opens smoothly on top of active video players (**Netflix, Disney+, YouTube, Prime Video, HBO Max**) **without pausing playback or triggering DRM blackouts**.
- 100% remote-control friendly: D-pad navigation, smooth auto-scrolling, spatial alignment, and progressive hold acceleration.
- Zero brightness flashes: pre-calibrated internal filter views match background dimming from Frame 0.

### 🌙 Eye Care & Screen Filters
- **Software Dimmer**: Dims screen brightness beyond hardware limits (0% to 95% opacity).
- **Blue Light Filter**: Warm amber color overlay (0% to 80% intensity) for late-night strain-free viewing.
- **Grayscale Mode**: Native AOSP GPU Daltonizer toggle (`accessibility_display_daltonizer`).
- **Night Schedule**: Automate blue-light and dimmer activation based on your daily bedtime hours.
- **Cinema Mode (Modo Cine)**: One-click high-contrast viewing profile with auto-reset upon screen wake.

### 🛡️ OLED Screen Saver (Anti-Burn-In Protector)
- Protect OLED and high-brightness panels from static image burn-in.
- Activates automatically after customizable minutes of inactivity (Black Screen or 95% Dimmer).
- **Zero latency dismissal**: Wakes up immediately upon pressing any remote button.

### ⏰ Smart Sleep Timer & Scheduled Power-Off
- **Quick Timers**: Set sleep countdowns (15m, 30m, 45m, 60m, 90m, 120m).
- **Scheduled Bedtime Alarms**: Exact daily CPU-wakeup sleep alarms using `AlarmManager.setAlarmClock`.
- **Pre-Sleep Warning Prompt**: Configurable on-screen countdown with single-key dismissal.
- **Skip Next Alarm**: Temporarily skip tonight's alarm without disabling your daily schedule.
- **"¿Sigues viendo?" (Still Watching)**: Smart periodic inactivity prompt with loop prevention.

### 💡 On-Screen Brightness HUD (OSD)
- Displays current brightness levels cleanly when cycling or stepping.
- Fully customizable: on-screen position anchor, background color/opacity, text color/opacity, font size, padding, offsets, and display duration.

### 🌐 On-Device Subtitle & Screen Translator
- Intercepts and translates on-screen foreign subtitles in real time.
- Powered by Google ML Kit: runs **100% locally on your TV hardware** for zero latency and complete privacy (no cloud subscription or internet needed).

### 🔤 AI Text Translator & YouTube Comment Threads
- **Four text sources:** accessible UI text, on-screen OCR, YouTube/SmartTube comments, and **Lens AI** text extraction from a screen capture.
- **Translate only when asked:** changing the destination language only changes what is displayed; use **Translate All** or a card's individual Translate action to run translations.
- **Destination languages:** Spanish, English, Korean, Japanese, and Brazilian Portuguese.
- **Comment replies as threads:** the parent comment appears above its replies. Returning with the remote's Back key restores the previous comment position and keeps loaded comments and completed translations.
- **TV remote navigation:** D-pad navigation across the source and action controls and through comment cards, including repeat while holding a direction key.
- **AI model visibility:** Lens AI shows the model configured in AI Assistant settings.

---

## 🚀 Installation & Setup

Because OmniTV interacts with system-level accessibility settings and display parameters silently, it requires the standard `WRITE_SECURE_SETTINGS` permission granted once via ADB.

### 1. Enable Developer Options on your TV
1. On your Android TV / Google TV, go to **Settings (gear icon)** > **System** > **About**.
2. Scroll down to **Android TV OS build** and press the **Center / OK** button 7 times until you see *"You are now a developer!"*.
3. Go back to **Settings** > **System** > **Developer options** and turn on **USB debugging** (or **Wireless debugging**).

### 2. Connect via ADB
From your computer terminal, connect to your TV's local IP address:
```bash
adb connect <YOUR_TV_IP>
```
*(Accept the prompt that appears on your TV screen checking "Always allow from this computer".)*

### 3. Install the APK
Download the latest `OmniTV-vX.X.X.apk` from the [Releases](https://github.com/ismael6499/omnitv/releases) page and run:
```bash
adb install -r OmniTV-v1.0.0.apk
```

### 4. Grant Required Permissions & Enable Service
Grant secure settings and voice microphone permissions:
```bash
adb shell pm grant com.nitsutech.omnitv android.permission.WRITE_SECURE_SETTINGS
adb shell pm grant com.nitsutech.omnitv android.permission.RECORD_AUDIO
```

Enable the Accessibility Service (or activate it manually in TV Settings > Accessibility):
```bash
adb shell settings put secure accessibility_enabled 1
adb shell settings put secure enabled_accessibility_services com.nitsutech.omnitv/.ButtonMappingService
```

You are ready to go! Press your mapped remote key (or open the app) to launch the Quick Menu or open the AI Assistant while watching SmartTube / YouTube!

---

## 🛠️ Building from Source

### Prerequisites
- JDK 17 or JDK 21
- Android SDK (API 34)

### Build Commands
Clone the repository:
```bash
git clone https://github.com/ismael6499/omnitv.git
cd omnitv
```

Compile and assemble the debug APK:
```bash
# On Linux / macOS:
./gradlew assembleDebug

# On Windows:
.\gradlew.bat assembleDebug
```

The compiled APK will be located at:
`app/build/outputs/apk/debug/app-debug.apk`

---

## 🤝 Contributing

Contributions, feature suggestions, and bug reports are welcome! Feel free to open an issue or submit a pull request.

1. Fork the Project
2. Create your Feature Branch (`git checkout -b feature/AmazingFeature`)
3. Commit your Changes (`git commit -m 'feat: Add AmazingFeature'`)
4. Push to the Branch (`git push origin feature/AmazingFeature`)
5. Open a Pull Request

---

## 📄 License

Distributed under the MIT License. See [LICENSE](LICENSE) for more information.
