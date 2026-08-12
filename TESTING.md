# ADialer — Feature List & Testing Guide

This file lists every feature in the ADialer app and exactly how to test it.
It is meant to be read alongside the running app (see **How to run** below).

---

## 1. How to run

### On a device / emulator (recommended for real features)
1. Open the project folder in **Android Studio**.
2. Connect a device (or start an emulator, min Android 8.0 / API 26).
3. Press **Run ▶** (or build from the terminal: `./gradlew assembleDebug` then `./gradlew installDebug`).
4. On first launch, ADialer requests **all permissions at once** — grant them all (calls, call log, contacts, SMS, phone state, notifications, etc.). If you deny some, parts of the app degrade silently, so grant everything for a full test.
5. To enable background features (auto-reply, spam blocking, reminders), also **ignore battery optimization** when the prompt appears, and check the app is "not restricted" under **Settings → Battery**.
6. Later, you will see an app with a **green phone icon on a dark background** — that is the new launcher icon (test in **Feature 12**).

> **Note:** On Android 12+ the "end spam call" and missed-call features only work when `READ_PHONE_STATE` is granted. The app requests it; just make sure it isn't revoked.

### In a browser (fast UI-only preview)
The UI is a single HTML file that falls back to **demo data** when no phone bridge is present:
1. Open `app/src/main/assets/adialer.html` directly in Chrome.
2. You can test all **layout, navigation, dial-pad, search, profile and stats demo** interactions, but there is **no real calling, SMS, or persistence** in the browser.

---

## 2. Feature-by-feature test plan

### Feature 1 — Bottom navigation (4 tabs)
The app has 4 tabs: **Dialer, Contacts, Stats, Settings**.

| Step | Action | Expected result |
|------|--------|-----------------|
| 1 | Tap each tab in the bottom nav | The matching screen opens, the tab shows the active indicator |
| 2 | Re-open the app (or rotate) | You land back on the last-used state without a crash |

### Feature 2 — Merged Dialer + Recents (one screen)
The Dialer tab shows **call history behind/above the dial pad** — no separate Recents tab.

| Step | Action | Expected result |
|------|--------|-----------------|
| 1 | Open the **Dialer** tab | Call history (All / Missed filters on top) shows above the dial pad |
| 2 | Tap **All** / **Missed** chips | List filters between all calls and missed-only calls |
| 3 | Swipe/scroll the call list **down** (toward the dial pad) | The dial pad **collapses away** and a **9-dot button** appears near the bottom-right |
| 4 | Tap the **9-dot button** | The dial pad **expands back** and the 9-dot button hides |
| 5 | Scroll the list back to the top | The dial pad returns (extra restore path) |
| 6 | Tap a call row | **Profile screen** opens for that contact (see Feature 6) |

> Tip: make sure the call list can actually scroll — dial a few test calls or use the browser demo where the list is populated with fake history.

### Feature 3 — Dial pad & T9 name search
| Step | Action | Expected result |
|------|--------|-----------------|
| 1 | In the Dialer tab, tap digits on the pad | Digits appear in the number display |
| 2 | Type `**2**` … letters map to digits (2=ABC, 3=DEF … 9=WXYZ) | After **2+ digits**, the hint under the number shows a **matching contact name + number** (green text) |
| 3 | Tap that hint | The full contact number is loaded into the dial pad |
| 4 | Tap **📞** | The phone call screen opens with that number (device only) |
| 5 | Tap a favourite in the Favourites row (if any) | The number is loaded / starred contact opens |
| 6 | No input → tap **📞** | Nothing happens (button is ignored when empty) |

### Feature 4 — Long-press delete clears the whole number
| Step | Action | Expected result |
|------|--------|-----------------|
| 1 | Dial `859562` | Display shows `859562` |
| 2 | **Tap** ❌ once | Only the last digit is removed → `85956` |
| 3 | Dial `859562` again, then **press and hold** ❌ for **~2 seconds** | The **entire number is cleared** and the device gives a small vibrate |
| 4 | Release **before** 2 s | Normal single-delete happens (one digit removed) |

### Feature 5 — Real-time Stats (real call-log data, by month)
Stats reads the **actual call log** and updates whenever you open the tab or return to the app.

| Step | Action | Expected result |
|------|--------|-----------------|
| 1 | Open the **Stats** tab | Month label shows the **current month**; cards show real totals |
| 2 | Make / receive / miss some calls, then return to Stats | Numbers have changed (**Total Calls, Missed, Spam Blocked, Avg. Duration**) |
| 3 | Check **Most Called** list | Top 5 contacts by call count appear with names, avatars and counts (not hardcoded rows) |
| 4 | Check **Breakdown** | Incoming / Outgoing / Missed bars reflect the real ratio for the month |
| 5 | Tap **◀** (previous month) | Label moves back one month and all data re-queries; **▶** cannot go past the current month (it stops at 0) |
| 6 | Leave the app and come back | Stats refresh automatically on return to foreground |

### Feature 6 — Contact profile (call, SMS, WhatsApp, reminder, block, note)
| Step | Action | Expected result |
|------|--------|-----------------|
| 1 | Open **Contacts**, tap any contact | **Profile screen** slides up: avatar initial, name, number |
| 2 | Tap **📞 Call** | The phone dialer opens for that number |
| 3 | Tap **💬 SMS** | A prompt asks for the message; sending it launches an SMS |
| 4 | Tap **📱 WhatsApp** | WhatsApp opens with that contact (device must have WhatsApp) |
| 5 | Tap **⏰ Remind** | Prompt asks "minutes?" → set e.g. `1` → "Reminder set"; **1 minute later** a **"Call Reminder"** notification appears with a **Dial** action |
| 6 | Tap **🚫 Block** | "Number blocked" toast; the number appears in Settings → Blocked list (see Feature 8) |
| 7 | Type in the **Note** box | Note is saved locally per contact (tap elsewhere to commit) |
| 8 | Tap **←** | Returns to the list |

### Feature 7 — Reminders survive a reboot
| Step | Action | Expected result |
|------|--------|-----------------|
| 1 | Set a reminder ~2–3 min out (Contacts → profile → Remind) | Notification fires on time |
| 2 | Set another future reminder, then **restart the phone** | After reboot, the reminder **still fires** at the right time (it is re-scheduled automatically) |

### Feature 8 — Spam list & blocking
The app blocks calls from a **bundled spam list** (prefixed like `140`, `1800`, `+92`, plus known KYC-scam exact numbers), **any number you add**, and an **optional online list**.

| Step | Action | Expected result |
|------|--------|-----------------|
| 1 | **Settings → Blocked / Spam Numbers** | Shows the user-added list (empty initially) |
| 2 | Type a number in "Enter number to block", tap **Block** | It appears in the list immediately |
| 3 | Tap **✕** next to it | It is removed |
| 4 | Tap **🔄 Refresh Spam List Online** | Toast "Spam list updated" (if a URL is configured) or "refresh failed" (if not — the offline list still works) |
| 5 | Have a blocked / spam number call you | The call is **rejected/ended automatically** (Android 9+, needs ANSWER_PHONE_CALLS) |
| 6 | Have a spam number call while you're away | The **Spam Blocked** count in Stats increases |

> **Note for you:** the online refresh uses a placeholder URL (`SPAM_LIST_URL` in `AndroidBridge.kt`, ~line 552). Point it at a hosted JSON list like `[{ "value": "140", "match": "prefix", "label": "TRAI" }]` to enable it. The offline bundled list works without any setup.

### Feature 9 — Custom auto-reply SMS on missed calls
When you miss a call, the app can **automatically text back** a message you define.

| Step | Action | Expected result |
|------|--------|-----------------|
| 1 | **Settings → Auto-Reply to Missed Calls** | Toggle defaults to **ON** with the default message |
| 2 | Edit the message, tap **Save Message** | Saved (persists across restarts) |
| 3 | Turn the toggle **OFF** | No auto-reply is sent (and saved) |
| 4 | Turn it back **ON**, then miss an incoming call from a **non-spam** number | ~3 seconds after the call ends, the caller receives **your custom message** by SMS |
| 5 | Miss a call from a **spam/blocked** number | **No** auto-reply is sent (spam is skipped) |

### Feature 10 — Smooth opening & animations
| Step | Action | Expected result |
|------|--------|-----------------|
| 1 | Cold-start the app | **No white flash** — the window opens straight to the dark background; a brief loading fade clears |
| 2 | Switch tabs | Smooth transition between screens (no jarring jumps) |
| 3 | Collapse/expand the dial pad | Smooth slide animation + 9-dot FAB pops in |
| 4 | Press dial-pad buttons | Each key has a press (active) feedback |

### Feature 11 — Wide device compatibility
| Step | Action | Expected result |
|------|--------|-----------------|
| 1 | Run on a **small phone** (~320 dp wide) | Dial pad, list, and nav fit without overlap |
| 2 | Run on a **large phone / landscape** | Layout stays usable (clamped sizes, safe-area padding on notched phones) |
| 3 | Check the dialer on a device with **gesture navigation / rounded corners** | Bottom nav and dial pad respect the safe area (no cut-off buttons) |

### Feature 12 — Launcher icon & theme
| Step | Action | Expected result |
|------|--------|-----------------|
| 1 | Go to the home screen after install | New icon: **green phone handset on a dark `#1A1A1A` background** (not the Android robot) |
| 2 | Long-press the icon → Edit (or check app info) | Icon scales/rounds correctly (adaptive icon) |
| 3 | Open the app | Whole app uses the dark + green palette, consistent across day/night |

---

## 3. Quick check-off sheet

- [ ] 4 tabs switch correctly
- [ ] Dialer shows history + dial pad; scroll collapses pad to 9-dot FAB
- [ ] All/Missed filter works
- [ ] T9 lookup finds a contact after 2+ digits
- [ ] Tap ❌ deletes one digit; hold 2 s clears all
- [ ] Call button dials; favourites load
- [ ] Contacts search + add; tapping opens profile
- [ ] Profile: Call / SMS / WhatsApp / Remind / Block / Note all work
- [ ] Stats show real per-month data; month arrows work; refreshes on return
- [ ] Blocked list add/remove works
- [ ] Blocked/spam call is auto-ended
- [ ] Auto-reply toggle + custom message saves; missed call texts back
- [ ] Reminder notification fires; survives reboot
- [ ] No white flash on start; animations smooth
- [ ] Fits small/large/notched screens
- [ ] New green-dialer icon on home screen

---

## 4. Gotchas (things that look like bugs but aren't)

- **In the browser preview** there is no real call/SMS/notification — those need a device.
- **Missed-call auto-reply and spam-ending** need `READ_PHONE_STATE` granted, and spam-ending additionally needs Android 9+.
- **Notifications** need the notification permission (Android 13+) — grant it at the first-run prompt or in Settings.
- **Stats refresh** only happens when you open the Stats tab or the app returns to foreground — it doesn't poll while the screen is open.
- **Online spam refresh** shows "failed" until you host a real JSON list (see Feature 8 note).
