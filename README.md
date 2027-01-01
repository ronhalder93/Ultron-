# FRIDAY — Android

This Android app packages the supplied Agnes single-file web client in a native WebView branded as FRIDAY, with Android file picking and Hindi voice input support. It includes chat, image/video generation, roleplay characters, profile, provider settings, and chat history. The supplied FRIDAY artwork is used as the launcher icon.

Open Providers in the app and enter your own Agnes API key. Keys and app data stay in WebView local storage on that device; no API key is bundled in the APK or committed here. Default models are `agnes-3.0-flash` for chat and image-prompt refinement, `agnes-image-2.5-flash` for image generation and character references, and `agnes-video-2.5` for video. Existing saved model selections are migrated automatically without removing API keys, chats, or characters. Image requests preserve explicitly named subjects; character references guide face identity while following new pose/scene instructions. Tapping an image opens an in-app preview; Save sends it to Android Downloads without opening a browser. Agnes Video 2.5 may require a paid plan.

## Build APK with GitHub Actions
Open Actions → Build FRIDAY APK. A push to `main` that changes app source or the workflow automatically starts a build. Download the `FRIDAY-debug-apk` artifact from the completed run.

Minimum Android version: Android 8.0 (API 26). Never commit API keys to GitHub.
