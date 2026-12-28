# Pulse Keyboard — Android Alpha (0.7.0)

An **offline, Classic 3×4 and English (US) QWERTY Android keyboard** for Filipino/English typing.

## Current alpha

Tap QWERTY or 3×4 to change layouts. Numeric fields open with digits. Split or join QWERTY on wider screens. Hold top-row letters for digits. Tap Edit on either layout, turn on Select and move with arrows. Use the back arrow to resume typing. Clipboard and history actions rely on editor support and are disabled in password fields.


- Native Android input method (IME), no internet or account needed.
- **Classic ABC multi-tap is the default**: press 6 once for M, twice for N, three times for O. T9 predictive typing is optional, and the last selected mode is remembered.
- Three suggestions with an offline English/Tagalog starter dictionary.
- User-added personal words are stored **locally**; no automatic harvesting of typed text.
- **Full-width split keyboard:** 25% compact utility panel on the left, 75% 3×4 keypad on the right. Switch sides if needed; adjust the main keypad share to 65–85% in settings. Key height 38–66dp (default 44dp).
- Compact layout, 3×4 keypad: 1–9, * = Backspace, 0 = Space, # = Enter.
- Left-panel controls: ABC/T9, save-word (+), Symbols, Emoji, Clipboard paste, Switch Keyboard and Settings. Hide keyboard, manual Shift and cursor ← / → live at the upper-right of the second (toolbar) row. Right arrow confirms an active multi-tap letter.
- Three suggestions on the very top row; full-width action toolbar immediately underneath, with the cursor arrows at the far right. Shift, numeric mode, symbols, simple emoji/recent choices, and manual clipboard paste.
- A dedicated 🌐 switcher on the keyboard and **Switch Keyboard** in Settings open Android's input-method picker to return to your old keyboard.
- Password fields suppress suggestions, word saving, and clipboard access.
- Theme follows Android light/dark mode.

- In normal text fields, tap `0 / SPACE` twice within 500 ms after a word to insert `. ` without capitalizing the next letter. Typing starts lowercase after opening a field, punctuation, spaces or Enter; uppercase is manual via Shift. Slow taps remain separate spaces. Numeric, password, email and URL fields are excluded.

## Get the APK

1. Open **[Releases](https://github.com/jhayeroe/pulse-keyboard/releases)** and select the newest **Alpha Build**.
2. Download **PulseKeyboard-alpha.apk** to Android and install (allow this install source if Android requests it).
3. Open **Pulse Keyboard**, choose **Enable Keyboard**, enable Pulse Keyboard in Android settings, then press **Choose Keyboard** and select it.
4. Use **Keyboard Settings** to adjust keypad width, height, and side.

This is a testing build, **not yet Play Store ready**. Current CI builds use a permanent signing key; install over a compatible signed build to preserve local settings and words. Very early alpha builds may have a different signature. Type passwords only after testing on your phone.

## Build and test

GitHub Actions → **Pulse Keyboard APK** runs automatically on updates to main or manually through **Run workflow**. It:

1. Sets up Java 17, Android SDK 35 and Gradle 8.9.
2. Runs JUnit tests and Android lint.
3. Builds the debug APK.
4. Uploads a downloadable PulseKeyboard-alpha-debug-apk artifact.
5. On main, publishes the APK as a GitHub **pre-release**.

On a machine with Java 17, Gradle 8.9 and Android SDK 35:

    gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug

APK output: app/build/outputs/apk/debug/app-debug.apk.

## Privacy

No INTERNET permission, tracking SDK, or background network calls. Personal dictionary uses private Android SharedPreferences. This is a keyboard and can read the text you enter into fields where it is enabled; review the source before trusting it with sensitive data.

## Planned follow-ups

Real-device testing, richer Filipino dictionary, more advanced emoji/clipboard UI, accessibility refinements, and stable release signing.

## Typing example

**T9 mode**: To write **ano na pare koy**, press `266`, Space, `62`, Space, `7273`, Space, `569` (then Space). Tap one number for each letter. The T9 dictionary prioritizes these Tagalog words.

**ABC multi-tap**: Tap key `6` twice quickly for `n`, then press the right-arrow key (→) to confirm before using key `6` three times for `o`. You can also pause for 1.2 seconds instead of pressing →. Unlike the first alpha, cycling replaces the already committed last letter, for better compatibility with chat editors. Time window: 1.8 seconds.

**Updating from Alpha 0.1:** GitHub builds may use different debug signing certificates. If Android says **App not installed** when updating, select another keyboard in Android Settings, uninstall the old Pulse Keyboard app, then install this build. Your locally saved personal words and layout settings are reset when uninstalling.

## Alpha 0.3 typing fix

The keyboard now selects **ABC multi-tap** on first launch and once when upgrading from an earlier alpha. After that, it remembers the mode you choose. In ABC mode, each rapid press on the same digit **replaces** the prior letter, rather than appending another. The editor receives a committed letter plus an atomic delete-and-replace within a batch edit; the old composing-span-only approach was unreliable in some chat applications. Phone testing is still required.

## Alpha 0.4 layout update

The previously 75%-wide *entire keyboard* is now replaced by a **full-width 25/75 split**. The left panel contains compact utility controls, while the 3×4 phone keypad receives 75% of the available width. The 3×4 bottom row remains `* = Backspace`, `0 = Space`, `# = Enter / Next`. The width slider now means **main keypad share**, not overall keyboard width. The build workflow remains unchanged and should produce a fresh alpha prerelease after this commit if GitHub Actions succeeds.

## Alpha 0.5 layout update

- **First row:** Three predictive suggestions, full screen width.
- **Second row:** PULSE, 123/ABC, side-switch, save-word, hide-keyboard, **←, →** (arrows at upper-right).
- **Bottom:** 25% left utility panel and 75% right 3×4 keypad, customizable in Settings.
- **Gesture-bar clearance:** Extra 16dp of blank space (22dp total bottom padding) below the last key row.
- In the utility panel the old cursor row was removed, so the four remaining rows align with the 3×4 keypad.

Test keypad position and arrow behavior on your phone. This is not a verified device build until testing completes.

## Alpha 0.6.2 manual capitalization

- Toolbar: PULSE, 123/ABC, side-switch, hide keyboard, Shift, ←, →.
- The save-word (+) shortcut moves to the former Shift position in the utility panel.
- No automatic uppercase at input start, after sentence punctuation, double-space periods, or Enter. Manual Shift works in ABC and T9 modes.
