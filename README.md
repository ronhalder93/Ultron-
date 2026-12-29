# PROJECT ULTRON — Android

## Image Studio
ULTRON includes Agnes AI image generation:
- Base URL: https://apihub.agnes-ai.com/v1
- Endpoint: POST /images/generations
- Default model: agnes-image-2.5-flash

Open API SETUP in the app and save your Agnes API key. The key is stored in private app preferences on the device and is not included in this repository. Enter a prompt in IMAGE STUDIO and tap GENERATE IMAGE.

## Build APK with GitHub Actions
Open Actions → Build ULTRON APK. A push to main that changes app source or workflow files also triggers a build. Download ULTRON-debug-apk from the completed run.

Minimum Android version: Android 8.0 (API 26). Never commit API keys to GitHub.
