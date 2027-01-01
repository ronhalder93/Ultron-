# FRIDAY — Android

This Android app packages the supplied Agnes single-file web client in a native WebView branded as FRIDAY, with Android file picking and Hindi voice input support. It includes chat, image/video generation, roleplay characters, profile, provider settings, and chat history. The existing FRIDAY launcher icon is used by the app.

Open Providers in the app and enter your own Agnes API key. Keys and app data stay in WebView local storage on that device; no API key is bundled in the APK or committed here. The client uses the Agnes API for chat, images, and videos. Character avatar/reference photos are sent to the image-edit endpoint; generation does not silently drop references and fall back to a random image.

## Build APK with GitHub Actions
Open Actions → Build FRIDAY APK. A push to `main` that changes app source or the workflow automatically starts a build. Download the `FRIDAY-debug-apk` artifact from the completed run.

Minimum Android version: Android 8.0 (API 26). Never commit API keys to GitHub.
