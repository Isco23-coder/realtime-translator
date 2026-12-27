# Tap Translate

An Android app that translates the Thai on your screen into English with one tap, on top of any app.

1. Tap the floating **กA** button.
2. English cards appear over the Thai text. Tap a card to see its Thai.
3. Tap **✕**, or anywhere outside the cards, to close.

## How it works

- An accessibility service reads the text on screen. There are no screenshots and no OCR.
- [ML Kit](https://developers.google.com/ml-kit/language/translation) translates it on the phone. The Thai model (about 35 MB) is downloaded once from the setup screen. ML Kit may send Google usage metrics, but not the text.
- **Battery:** it asks for no accessibility events while idle and runs no timers or background threads.
- **Memory:** the model is loaded on tap and released after a minute without use.

## Limits

- Text inside pictures isn't read.
- An app has to expose its text to accessibility services. Most do, some screens don't.
- Some banking apps won't open while an accessibility service is on. Use **Turn off completely** in the app first.

## Build

Needs JDK 17 or later and the Android SDK (platform 36).

    ./gradlew assembleDebug testDebugUnitTest lintDebug

APKs are written to `app/build/outputs/apk/debug`. Most phones need `app-arm64-v8a-debug.apk`:

    adb install app/build/outputs/apk/debug/app-arm64-v8a-debug.apk

Debug builds from different computers are signed with different keys. If an update won't install, uninstall the old version first.
