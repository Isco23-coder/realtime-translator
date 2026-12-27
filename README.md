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

## Updates

The app checks the latest GitHub release when its setup screen opens, and at most once a day after a translation. If there's a newer version, a red dot appears on the button and the setup screen offers **Update**. Checking contacts GitHub, and sends nothing about you or your screen.

Updates only work if phones can download the release without signing in, so the repository has to be public.

## Releases

1. Once only: add a repository secret named `SIGNING_KEY`, holding the release key (a PKCS#12 keystore, alias and password `taptranslate`) in base64. Keep a private backup. If the key is lost, installed apps can't be updated.
2. Raise `versionCode` and `versionName` in `app/build.gradle.kts` and edit `RELEASE_NOTES.txt`.
3. Push to `main`. The Release workflow tests, builds and publishes it.

To try the updater locally, build with `-PupdateUrl=http://…/`, then serve the output of `scripts/make-release.py` there.

## Installing on phones with Play Protect

In some countries, Thailand included, Play Protect blocks apps that use Accessibility when they're installed from a browser, chat app or file manager.
