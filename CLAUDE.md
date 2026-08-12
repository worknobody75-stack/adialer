# CLAUDE.md — ADialer

This file is the single source of truth for Claude Code when working on this repository.
Read it fully before making any change. After every task, run the verification checklist at the bottom.

---

## Project Overview

**ADialer** is a personal Android smart dialer (`com.adialer.app`) built with a hybrid WebView
architecture: all UI lives in a single `adialer.html` file rendered inside a `WebView`, and all
device features (calls, SMS, contacts, call log) are accessed through a Kotlin `@JavascriptInterface`
bridge. Background `BroadcastReceiver`s handle auto-reply SMS on missed calls and auto-rejection of
spam calls.

**Build target:** Clean sideload APK that passes Play Protect without flagging. Publishing to
Google Play is a future goal — do not break that path.

**Design target:** A fast, smooth, native-feeling dialer that works well on Android 8.0+ (minSdk 26)
across all screen sizes. Think clean, dark-first, minimal — like a premium system app, not a web page.

---

## Build & Test Commands

```bash
# Debug APK
./gradlew assembleDebug

# Install to connected device/emulator
./gradlew installDebug

# Build + install in one step
./gradlew installDebug

# Run unit tests
./gradlew test

# Run instrumented tests (requires device/emulator)
./gradlew connectedAndroidTest

# Clean build
./gradlew clean assembleDebug

# Check for lint issues
./gradlew lint
```

Toolchain: Gradle 9.5.0 · AGP 9.3.1 · compileSdk/targetSdk 37 · minSdk 26 · Java 11
Versions live in `gradle/libs.versions.toml`. Configuration cache is enabled.

---

## Architecture

### WebView Shell (`MainActivity` + `activity_main.xml`)

- `MainActivity` is the only Activity. It goes fullscreen/edge-to-edge and loads
  `file:///android_asset/adialer.html` into the WebView.
- WebView settings: JS enabled, file/content access enabled, zoom disabled,
  media plays without user gesture.
- On `onPageFinished`, it evaluates `window.onAndroidReady()` — the JS-side init hook.
- Permission requests must be contextual (see Security Rules below — never "Grant All" on launch).

### JS ↔ Native Bridge (`AndroidBridge`)

`AndroidBridge` is injected as `window.AndroidBridge`. The HTML calls these methods directly.
All returned data is serialized as JSON string, except `isSpamNumber` (Boolean) and
`getContactNote` (String).

### Frontend (`app/src/main/assets/adialer.html`)

Single self-contained file. All CSS in `<style>`, all logic in one `<script>`.
Three tabs: **Dialer** (merged with Recents), **Contacts**, **Stats**.
All bridge calls are guarded with `if (window.AndroidBridge)` and fall back to demo data
so the HTML can be previewed in a plain browser.

### Background Receivers

- **`MissedCallReceiver`** — detects missed call, waits 3s, sends auto-reply SMS using
  user's custom message from prefs. Skips spam numbers. KEEP THIS — it is a core feature.
- **`SpamCallReceiver`** — on RINGING, rejects spam calls via `telecomManager.endCall()`.
- **`ReminderReceiver`** — fired by `setCallReminder`; posts a call reminder notification.
- **`BootReceiver`** — re-registers alarms after device reboot.

### Persistence

- **SharedPreferences** `ADialerPrefs`: `blocked_numbers` (JSON array), `spam_log`,
  `spam_blocked_count`, `note_<number>`, `auto_sms_message`, `auto_sms_enabled`.
- **`localStorage`** (`adialer_favourites`): JS-side favourite contacts store.

---

## Security Rules — Apply to Every File You Touch

These are non-negotiable. Never regress on any of these:

### 1. No Exact Alarms (Android 12+ crash fix)
- NEVER use `setExactAndAllowWhileIdle()` — replace with `setAndAllowWhileIdle()`
- Remove `SCHEDULE_EXACT_ALARM` and `USE_EXACT_ALARM` from manifest if present
- Non-exact alarms are fine for reminders — exactness is not needed

### 2. No WebView XSS — DOM Construction Only
- NEVER use `innerHTML` to render contact names, phone numbers, or call log data
- NEVER interpolate user data into `onclick="...(${variable})..."` strings
- ALWAYS use `document.createElement()` + `textContent` for user data display
- ALWAYS use `addEventListener()` with closures for event handlers that reference contact data

```js
// ❌ WRONG — XSS risk
container.innerHTML = `<div onclick="call('${number}')">${name}</div>`;

// ✅ CORRECT
const div = document.createElement('div');
div.textContent = name;
div.addEventListener('click', () => AndroidBridge.makeCall(number));
container.appendChild(div);
```

### 3. No Unused Permissions in Manifest
Only declare permissions that have actual corresponding code using them.
Never declare: `WRITE_CALL_LOG`, `WRITE_CONTACTS`, `PROCESS_OUTGOING_CALLS`,
`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_PHONE_CALL`, `USE_FULL_SCREEN_INTENT`,
`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` — unless new code genuinely needs them.

### 4. Contextual Permission Requests — Never "Grant All"
- Core dialer permissions (`READ_PHONE_STATE`, `READ_CALL_LOG`, `CALL_PHONE`): request on first launch
- `READ_CONTACTS`: request when user opens Contacts tab for the first time
- `SEND_SMS` / `RECEIVE_SMS`: request ONLY when the user first enables the auto-reply toggle
  - Show rationale: *"This lets ADialer send your saved auto-reply when you miss a call."*
  - If denied, flip the toggle back off automatically
- Never request all permissions in a single "Grant All" dialog on launch

### 5. Gate Web Debugging
```kotlin
// Always this — never hardcoded true in release
WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
```

### 6. Package Name
Package is `com.adialer.app`. Never revert to `com.example.adialer`.

---

## UI & UX Specification

### Design Language
- **Theme:** Dark-first, AMOLED-friendly (`#000000` true black backgrounds where possible)
- **Accent:** A single vibrant color (e.g. `#4CAF50` green for call actions, `#F44336` red for end/reject)
- **Typography:** Clean sans-serif, high contrast, readable at all sizes
- **Animations:** Smooth but fast — 200–300ms transitions, no jank. Use `translateY`, `opacity`,
  `transform` for GPU-accelerated transitions. Never animate `height` or `top` directly.
- **Touch targets:** Minimum 48dp for all interactive elements
- **Responsive:** Must look good from 360dp to 430dp width (covers 95% of Android phones)

### Tab Structure (3 tabs, not 4)

```
[  Dialer  ] [  Contacts  ] [  Stats  ]
```

`Dialer` and `Recents` are merged into one tab. Remove the separate Recents tab.

---

### Tab 1: Dialer (merged with Recents)

**Default state (no digits entered):**
```
┌─────────────────────────────────┐
│  Search bar (top)               │
├─────────────────────────────────┤
│                                 │
│  Recent calls list              │
│  (scrollable, last 30 days)     │
│  Each row: name/number,         │
│  call type icon, time, duration │
│                                 │
├─────────────────────────────────┤
│  [Dial pad — full size]         │
│  1  2  3                        │
│  4  5  6                        │
│  7  8  9                        │
│  *  0  #                        │
│     [📞]  [⌫]                   │
└─────────────────────────────────┘
```

**Scroll behavior (user scrolls recent calls list upward):**
- Dial pad collapses into a floating 9-dot grid button (⠿) pinned to bottom-right
- Recent calls list expands to full height
- Tapping the 9-dot button re-expands the dial pad with a smooth slide-up animation

**Digit entry state (user taps dial pad digits):**
- Typed number appears above dial pad in large text
- Recent calls list filters live to show matching numbers/names as user types
- Search also matches contact names (like iOS dialer)
- Long-press backspace (⌫) for 2+ seconds clears entire number instantly
- Single tap backspace deletes one digit

**Call row design:**
- Incoming: ↙ green arrow + name/number + timestamp
- Outgoing: ↗ blue arrow + name/number + timestamp
- Missed: ↙ red arrow + name/number + timestamp (bold/highlighted)
- Tap row → opens contact profile sheet
- Long-press row → context menu: Call, Message, Add to spam, Block, Copy number

---

### Tab 2: Contacts

**List view:**
- Alphabetically sorted with A–Z section headers
- Each row: avatar circle (initials + random color), name, primary number
- Search bar at top — filters live as user types
- Tap row → opens **Contact Profile Sheet** (full-screen bottom sheet)
- FAB (➕) to add new contact

**Contact Profile Sheet:**
```
┌─────────────────────────────────┐
│  ← Back         ⋮ Menu          │
│                                 │
│       [Avatar — large]          │
│       Contact Name              │
│       +91 XXXXX XXXXX           │
│                                 │
│  [📞 Call] [💬 SMS] [🟢 WhatsApp]│
│                                 │
│  ──── Notes ────                │
│  [text area — editable]         │
│                                 │
│  ──── Call History ────         │
│  [last 5 calls with this number]│
│                                 │
│  ──── Actions ────              │
│  Set reminder · Add to spam     │
│  Block number · Edit contact    │
└─────────────────────────────────┘
```

- All three action buttons (Call, SMS, WhatsApp) tap to act immediately
- Notes auto-save on blur
- "Add to spam" in menu → confirm dialog → adds to spam list → shows toast

---

### Tab 3: Stats

**Real-time data only — no mock/placeholder values.**
All stats must be computed fresh from `getCallHistory()` bridge data on every tab open.

**This month's summary (reset on 1st of each month):**
```
┌─────────────────────────────────┐
│  August 2026                    │
│  ─────────────────              │
│  📞 Incoming:    42 calls       │
│  📤 Outgoing:    31 calls       │
│  ❌ Missed:       8 calls       │
│  Total talk time: 4h 22m        │
├─────────────────────────────────┤
│  Most called this month         │
│  1. Priya Sharma   — 12 calls   │
│  2. Dad            — 8 calls    │
│  3. +91 98765...   — 6 calls    │
├─────────────────────────────────┤
│  Longest calls this month       │
│  1. Priya Sharma   — 38 min     │
│  2. Office         — 22 min     │
├─────────────────────────────────┤
│  Spam blocked this month: 14    │
└─────────────────────────────────┘
```

- All figures computed from actual call log data via `getCallHistory()`
- Duration totals: sum `DURATION` column from call log
- Most-called: group by normalized number, count, sort desc, show top 5
- Longest calls: sort by duration, show top 5 with formatted time (e.g. "38 min", "1h 4m")
- Spam count: from `spam_blocked_count` SharedPreference
- If call log permission is denied, show: *"Grant call log access to see your stats"* with a button

---

## Feature Specifications

### Feature 1: Auto-Reply SMS on Missed Call *(existing — keep fully intact)*

- User enables toggle in Settings → "Auto-reply to missed calls"
- User sets custom message text in the same settings screen
- When a missed call is detected, the saved custom message is sent automatically
  to the caller — no other message, no hardcoded text
- Request `SEND_SMS` only when toggle is first turned ON (not at app launch)
- Default message (editable): *"Hi! I missed your call. I'll call you back soon."*
- Works for: any non-spam, non-blocked number
- Toggle state and message persist in `ADialerPrefs`
- Show a persistent settings note: *"Auto-reply sends only when you miss a call"*

### Feature 2: Spam Caller Blocking

**Hardcoded default prefix blocks (narrow — do NOT block whole countries):**
```json
["140", "1800", "000000", "1600", "+91140", "+911800"]
```
Remove `+92` (Pakistan), `011` (Delhi landlines), and any other country-code-level prefixes.
These block legitimate calls and flag the app to scanners.

**User-managed spam list:**
- Settings → "Spam & Blocked Numbers" → list of all blocked numbers
- Dialer: long-press any call log entry → "Add to spam" option
- Contact profile: menu → "Add to spam" option
- Spam block silently rejects call + logs to `spam_log`
- User can view and remove numbers from the spam list

**Spam detection behavior:**
- On RINGING: check `isSpamNumber()` → if true, call `telecomManager.endCall()` + log it
- Never auto-reply SMS to spam numbers (already implemented — keep)

### Feature 3: Call Reminders

- From contact profile or long-press on call log: "Set reminder"
- Date/time picker → schedules `AlarmManager` non-exact alarm to `ReminderReceiver`
- Notification fires with "Call [Name]" action that opens dialer pre-filled with their number
- BootReceiver re-registers alarms after reboot
- Use `setAndAllowWhileIdle()` — never `setExactAndAllowWhileIdle()`

### Feature 4: Contact Notes

- Each contact can have a saved text note
- Visible and editable in Contact Profile sheet
- Persisted in `ADialerPrefs` as `note_<normalized_number>`
- Auto-saves on text field blur

### Feature 5: Dual-SIM Support

- Detect SIMs via `getSimCards()` bridge method
- If dual-SIM: show SIM picker on long-press of call button, or offer in settings
- Single-SIM: no SIM picker shown

### Feature 6: Favourites

- Star icon on contact profile / call log row to favourite
- Favourites appear at top of contacts list and in a horizontal scroll strip above call log on Dialer tab
- Stored in `localStorage` (`adialer_favourites`)

### Feature 7: App Icon *(new — must implement)*

- Design a custom launcher icon for ADialer
- Style: dark background, minimal, a stylized phone handset or dial/wave motif
- Provide all required densities: `mdpi`, `hdpi`, `xhdpi`, `xxhdpi`, `xxxhdpi`
- Also provide adaptive icon (`ic_launcher_foreground.xml` + `ic_launcher_background.xml`)
- Round icon variant required (`ic_launcher_round`)
- Accent color: match app's primary call-action green

### Feature 8: Settings Screen *(new — must implement)*

A settings screen accessible from a ⚙️ icon in the top-right of the Dialer tab.

Settings to include:
```
Auto-Reply
  ├── Enable auto-reply on missed calls  [toggle]
  └── Edit auto-reply message            [text field]

Spam & Blocking
  ├── View/manage spam list              [list]
  └── Block unknown numbers              [toggle]

Display
  ├── Theme                              [Dark / Light / System]
  └── Show call duration in list        [toggle]

About
  ├── App version
  └── Permissions status                 [shows which are granted]
```

---

## Suggested New Features (implement if scope allows, ask user first)

These are not in the original spec but would meaningfully improve the app:

1. **Quick callback from notification** — missed call notification has a "Call Back" action button
2. **Call search** — search bar on Dialer tab searches contacts AND call log simultaneously
3. **Swipe gestures on call log rows** — swipe right to call, swipe left to SMS
4. **Contact color avatars** — consistent color per contact based on name hash (not random per load)
5. **Call duration display** — show duration for outgoing/incoming calls in the call log list
6. **Unknown caller label** — numbers not in contacts show as "Unknown" with their number
7. **Do Not Disturb pass-through** — option to let starred favourites ring even in DND
8. **Export spam list** — share spam list as plain text or JSON
9. **In-app update prompt** — check a GitHub releases URL and prompt if newer APK available

---

## Known Issues to Fix (in priority order)

### P0 — Crashes / Security
- [ ] Replace all `setExactAndAllowWhileIdle()` with `setAndAllowWhileIdle()` (Android 12+ crash)
- [ ] Fix WebView XSS in `renderContacts()` and `renderCalls()` — use DOM construction, not innerHTML

### P1 — Play Protect Flags
- [ ] Remove unused permissions from manifest: `WRITE_CALL_LOG`, `WRITE_CONTACTS`,
      `PROCESS_OUTGOING_CALLS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_PHONE_CALL`,
      `USE_FULL_SCREEN_INTENT`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`
- [ ] Move `SEND_SMS` request to auto-reply toggle flow, out of launch permission dump
- [ ] Gate `setWebContentsDebuggingEnabled` behind `BuildConfig.DEBUG`
- [ ] Narrow spam prefix list — remove country-code level entries

### P2 — UX Bugs
- [ ] `filterCalls` is defined twice (lines ~1006 and ~1072) — remove the dead first definition
- [ ] Long-press backspace clears full number (currently only single-deletes)
- [ ] Package still `com.example.adialer` — rename to `com.adialer.app`

### P3 — New UI
- [ ] Merge Dialer + Recents tabs into one (3 tabs total)
- [ ] Scroll-to-collapse dial pad behavior
- [ ] Contact Profile bottom sheet
- [ ] Real-time Stats tab
- [ ] Settings screen
- [ ] Custom app icon
- [ ] Smooth tab and screen transitions

---

## Code Style Rules

- **Kotlin:** Follow standard Kotlin conventions. Use `val` over `var` where possible.
  All bridge methods must be annotated `@JavascriptInterface`.
- **HTML/JS:** Vanilla JS only — no external libraries (app is offline).
  Use `const`/`let`, arrow functions, template literals for static strings only.
  **Never** template literals or string concatenation for rendering user-supplied data.
- **CSS:** Use CSS custom properties (`--color-bg`, `--color-accent`, etc.) at `:root` level
  so theming (dark/light) is a single toggle. All animations use `transform` and `opacity` only.
- **No cleartext HTTP** anywhere. All URLs must be `https://`.

---

## Verification Checklist

Run after every change. Do not mark complete unless each item is confirmed:

**Security**
- [ ] No `setExactAndAllowWhileIdle()` calls remain anywhere
- [ ] No `innerHTML` used with contact/number/call-log data in `adialer.html`
- [ ] No `onclick="...(${variable})..."` patterns remain in `adialer.html`
- [ ] `setWebContentsDebuggingEnabled(BuildConfig.DEBUG)` — not hardcoded `true`
- [ ] `SEND_SMS` not requested at launch — only when auto-reply toggle is turned on

**Permissions**
- [ ] Manifest contains only permissions with actual corresponding code usage
- [ ] `WRITE_CALL_LOG`, `WRITE_CONTACTS`, `PROCESS_OUTGOING_CALLS` absent from manifest
- [ ] `FOREGROUND_SERVICE`, `USE_FULL_SCREEN_INTENT`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` absent

**Core Features Intact**
- [ ] Auto-reply SMS works: toggle ON/OFF, custom message editable, sends on missed call
- [ ] Spam blocking works: hardcoded prefixes narrow, user list editable
- [ ] Call reminders work: set, survive reboot, fire notification
- [ ] Contacts load and display correctly
- [ ] Call log loads and displays correctly
- [ ] Dual-SIM call works if device supports it
- [ ] Stats show real data from call log (not mock)

**Build**
- [ ] `./gradlew assembleDebug` completes with 0 errors
- [ ] `./gradlew lint` shows no new issues introduced by this change
- [ ] APK installs on a physical Android device without Play Protect warning
- [ ] App runs on minSdk 26 (Android 8.0) without crashes

**Package**
- [ ] `applicationId` in `build.gradle` is `com.adialer.app`
- [ ] All Kotlin file package declarations are `com.adialer.app`
- [ ] Manifest package is `com.adialer.app`
