# Wingman for Android (Google Gemini)

Reply ideas for **Bumble, Tinder and Hinge**, powered by **Google Gemini**. A small purple bubble floats over the dating app. Tap it and Wingman reads the chat or profile on your screen, then suggests replies. **Use** puts a reply in the message box and **you press Send**. Wingman never sends anything itself.

## Install on your Android phone (APK)

1. **Build or download `app-release.apk`:**
   - **Via GitHub Actions (no local tools needed):** push/export this project to GitHub, open the **Actions** tab → **Build Wingman** → download the **`wingman-apk`** artifact and unzip `app-release.apk`.
   - **Or build locally** (requires JDK 17+ / 21 and Android SDK 36):
     ```bash
     ./gradlew :app:assembleRelease
     # Output: app/build/outputs/apk/release/app-release.apk
     ```
2. **Copy `app-release.apk` to your phone and open it to install.**
   - If Android asks, allow your browser or Files app to install unknown apps.
   - If Play Protect warns about an unknown app, tap **More details → Install anyway**.
3. **Open Wingman and add your Google Gemini API key** (step 1 on the screen).
   - Sign in at [aistudio.google.com/apikey](https://aistudio.google.com/apikey) and create an API key (starts with `AIza`).
   - In Wingman, tap **Paste**, then **Save key**.
4. **Turn on the bubble** (step 2).
   - Tap **Turn on in Accessibility settings**.
   - Find **Wingman** (often under *Downloaded apps* or *Installed apps*), turn it on and tap **Allow**.
   - **Android 13 and later:** if the switch is greyed out or says *Restricted setting*:
     1. Try to turn it on once and close the message.
     2. In Wingman, tap **Open App info**, then **⋮** (top right) → **Allow restricted settings**, and confirm.
     3. Go back and turn Wingman on.
   - **Xiaomi, Oppo, Vivo, Realme and some Samsung phones:** also set **App info → Battery → Unrestricted**.
5. **Optional:** fill in **About you** (step 3).
6. Open Bumble, Tinder or Hinge, open a chat and **tap the bubble**.

## Models

- **Gemini 4 Flash (`gemini-4-hydrogen`)** — default, best balance of wit, speed and screenshot reading
- **Gemini 3.5 Flash Lite (`gemini-3.5-flash-lite`)** — fastest and lowest token cost

## Privacy and safety

- Reads the screen **only when you tap** the bubble, and **only** in Bumble (`com.bumble.app`), Tinder (`com.tinder`) and Hinge (`co.hinge.app`).
- Sends screen text and screenshot straight from your phone to Google Gemini using your own API key.
- **Never reads what you're typing** in the message box.
- **Can't tap, scroll, swipe, press keys or send** (`SafetyTest` enforces this in CI).

## Run tests locally

```bash
./gradlew :core:test :app:testReleaseUnitTest :app:lintRelease
./gradlew -PcoreOnly=true :core:test    # plain-Kotlin module only, no Android SDK needed
```

