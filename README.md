# Wingman for Android

Reply ideas for **Bumble, Tinder and Hinge**, written by Claude. A small purple bubble floats over the dating app. Tap it and Wingman reads the chat or profile on your screen, then suggests replies. **Use** puts a reply in the message box and **you press Send**. Wingman never sends anything itself.

## Install on your phone

1. **Get `Wingman-1.0.apk` onto the phone and open it.**
   - Download it from this repository's **Releases** page, or from the latest run in the **Actions** tab (under *Artifacts*; it arrives zipped).
   - If Android asks, allow your browser or Files app to install unknown apps.
   - If Play Protect warns about an unknown app, tap **More details → Install anyway**. It warns because the app isn't from the Play Store.
2. **Open Wingman and add your Claude API key** (step 1 on the screen).
   - Sign in at [platform.claude.com](https://platform.claude.com) and add a little credit under **Billing**.
   - Create a key under **API keys** and copy it.
   - In Wingman, tap **Paste**, then **Save key**.
3. **Turn on the bubble** (step 2).
   - Tap **Turn on in Accessibility settings**.
   - Find **Wingman** (often under *Downloaded apps* or *Installed apps*), turn it on and tap **Allow**.
   - **Android 13 and later:** if the switch is greyed out or says *Restricted setting*:
     1. Try to turn it on once and close the message.
     2. In Wingman, tap **Open App info**, then **⋮** (top right) → **Allow restricted settings**, and confirm.
     3. Go back and turn Wingman on.
   - **Xiaomi, Oppo, Vivo, Realme and some Samsung phones:** also set **App info → Battery → Unrestricted**. Otherwise the phone may switch the bubble off.
4. **Optional:** fill in **About you** (step 3). Replies can then use real things about you, because Wingman never makes facts up.
5. Open Bumble, Tinder or Hinge, open a chat and **tap the bubble**.

Want to see it first? **Try the demo** shows the real panel with a sample chat. It needs no key and sends nothing.

## Using it

- **Tap the bubble.** You get 3 to 5 replies for the chat on screen, each with a line on why it works. On a profile, you get openers based on the person's photos and prompts.
- **Use** fills in the message box (edit it if you like, then press Send). **Copy** copies it. **Tweak** offers Shorter, Funnier, Bolder, Softer or a New angle.
- **Tone:** Balanced, Playful, Flirty or Chill. Also **Steer toward a date**, **Think harder** (slower, a bit better) and **Say something specific…** (e.g. "I'm free Saturday").
- **Analyze their profile** reads a whole profile: scroll and tap **Add this part** for up to 4 screens. Wingman saves the summary and your notes about that match, and uses them in later replies.
- **Hold the bubble** for the menu:
  - analyze a profile
  - learn your texting style from a chat
  - read your own profile
  - hide the bubble until you leave the app
  - open settings
- **Drag the bubble** to move it. It snaps to the nearest edge.

Wingman only sees what's on screen. Scroll up first if older messages matter.

## Cost

You pay Anthropic directly through your own API key. Rough cost per tap:

| Model | Cost per tap |
|---|---|
| Claude Opus 5.5 (default, best replies) | 3 to 6 cents |
| Claude Sonnet 5.5 | 2 to 3 cents |
| Claude Haiku 5.5 | well under 1 cent |

Every panel shows what that tap cost, and Settings shows the running total. You can set a monthly spend limit in the Claude Console.

## Privacy and what Wingman can do

- It reads the screen **only when you tap** the bubble or one of its buttons, and **only** in Bumble (`com.bumble.app`), Tinder (`com.tinder`) and Hinge (`co.hinge.app`). The rest of the time, Android only tells it which app is open, so it knows when to show the bubble.
- What it reads goes **straight from your phone to Claude**:
  - a screenshot (Android 11 and later)
  - the text on screen
  - your "About you" details

  There's no Wingman server.
- It **never reads what you're typing** in the message box.
- Your key, your profile and notes about matches stay on the phone in Wingman's private storage. They are excluded from backups.
- It **can't tap, scroll, swipe, press keys or send**. The only thing it does inside a dating app is put text in the message box. A test (`SafetyTest`) fails the build if the code ever gains any other ability.
- Wingman doesn't automate anything in the dating apps, but check their terms if that matters to you.

## Troubleshooting

- **No bubble:**
  - Wingman's settings screen should say *On*. Reopen the dating app.
  - Check **Show the bubble** in Settings.
  - On phones that kill background apps, set Battery to *Unrestricted*, then turn Wingman off and on in Accessibility.
- **"Couldn't fill the message box":** the reply was copied instead. Long-press the box and tap **Paste**.
- **Replies ignore the photos:** before Android 11, and in apps that block screenshots, Wingman works from the screen text alone.
- **Key rejected or billing error:** check the key, and the credit balance on platform.claude.com.
- **Installing a newer version** built on another computer fails with a conflict: uninstall the old Wingman first. You'll need to re-enter your key.

## Build it yourself

You need JDK 17 or later (21 recommended) and the Android SDK with platform 36.

```bash
./gradlew :app:assembleRelease          # app/build/outputs/apk/release/app-release.apk
./gradlew :core:test :app:testReleaseUnitTest :app:lintRelease
./gradlew -PcoreOnly=true :core:test    # just the plain-Kotlin part, no Android SDK needed
```

The GitHub Actions workflow (`.github/workflows/android.yml`) runs the same checks and uploads the APK on every push. The release build is signed with the standard debug key so it installs directly. To publish anywhere, sign it with your own key.

### How it's put together

- **`core/`** is plain Kotlin.
  - Turns the dating app's view tree into a text layout of the screen (who said what, from left and right bubbles).
  - Holds the prompts, the JSON schemas for structured output, and the Claude calls through the official Java SDK (`com.anthropic:anthropic-java`).
  - The default model is Claude Opus 5.5, with low effort for replies and medium for profile reads and "Think harder".
- **`app/`** is the Android app.
  - `WingmanService` is the accessibility service. It shows the bubble, reads the screen, takes the screenshot and fills the message box.
  - `PanelController` and `PanelView` are the reply panel. `MainActivity` is the settings screen, and `AskActivity` is the text box.
  - All screens are built in code.
- **Tests:**
  - `core`: screen reading, prompts and schemas, request shape against a mock server, and the safety checks.
  - `app`: Robolectric smoke tests for the settings screen, the demo panel in every state, and the service against a fake Bumble chat.
