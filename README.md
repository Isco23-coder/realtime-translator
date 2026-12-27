# Tap Translate

An Android app that translates the Thai on your screen into English with one tap, on top of any app.

1. Tap the floating **กA** button.
2. English cards appear over the Thai text. Tap a card to see the Thai under it.
3. Tap **✕**, or anywhere outside the cards, to close.
4. Hold the button to turn it off or open the settings.

## How it works

- Tap Translate is the phone's digital assistant app, which you choose in Android's settings. That lets a tap take one picture of the screen without screen sharing. The phone's assistant shortcut does the same.
- [Gemini](https://ai.google.dev/gemini-api/docs) reads and translates the picture. You need your own key from Google AI Studio. It's entered in the app and stored encrypted on the phone.
- Between taps nothing is captured, and the app runs no timers or background threads.

## Privacy

Every tap sends the picture of your screen to Google. On Gemini's free tier, [Google may use it to improve its products, and people may review it](https://ai.google.dev/gemini-api/terms#data-use-unpaid). Don't tap on banking, passwords or private chats. The app asks Google not to store the request for later turns, but that doesn't change those terms.

## Limits

- It needs the internet, and free Gemini keys have limits per minute and per day.
- Screens that block screenshots, such as banking apps, can't be read.
- If a phone gives the assistant no picture, only the app's own text is sent and translated. If it gives no text either, the app asks to use Android's screen capture instead.
- A phone has one digital assistant, so Tap Translate replaces the current one, such as Gemini or Bixby.
- It can't listen to speech. Android requires an assistant to name a speech service, and Tap Translate's always returns an error.

## Build

Needs JDK 17 or later and the Android SDK (platform 36).

    ./gradlew assembleDebug testDebugUnitTest lintDebug

Then install it:

    adb install app/build/outputs/apk/debug/app-debug.apk

## Updates

The app checks the latest GitHub release when its setup screen opens, and at most once a day after a translation. If there's a newer version, a red dot appears on the button and the setup screen offers **Update**. Checking contacts GitHub, and sends nothing about you or your screen.

Updates only work if phones can download the release without signing in, so the repository has to be public.

## Releases

1. Once only: add a repository secret named `SIGNING_KEY`, holding the release key (a PKCS#12 keystore, alias and password `taptranslate`) in base64. Keep a private backup. If the key is lost, installed apps can't be updated.
2. Raise `versionCode` and `versionName` in `app/build.gradle.kts` and edit `RELEASE_NOTES.txt`.
3. Push to `main`. The Release workflow tests, builds and publishes it.

To try the updater locally, build with `-PupdateUrl=http://…/`, then serve the output of `scripts/make-release.py` there.

## Don't add an accessibility service

In some countries, Thailand included, Play Protect blocks apps that use Accessibility when they're installed from a browser, chat app or file manager. That's why this app is a digital assistant instead.
