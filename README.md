# Daysum — Android app

*Your day, summed up.* Tasks, calendar and money in one private, offline app.
(Formerly "Daily Tracker".)

Native Android version of **Daily Tracker V1** (by Allen): Tasks, Calendar and Daybook in one app.
Kotlin + Jetpack Compose + Material 3 + Room. Everything is stored on the phone; no account, no internet permission.
App ID: `com.allenpeter.daysum` (code package `com.allenpeter.dailytracker`) · targets Android 16 (API 36) · runs on Android 8.0+.

## New in 1.3

| Area | What changed |
|---|---|
| **Smart quick add** | One box for everything: "coffee 15" → expense (Food), "salary 12000" → income, "call bank tomorrow 10am" → task with reminder, "gym every weekday 6pm #health !" → important repeating task in a list. A live preview shows what Daysum understood before you add. Undo on every add. |
| **Voice assistant** | Mic on Home, in the + menu, in Settings and as a long-press shortcut ("Speak"). Adds tasks/money and answers: "how much did I spend this week / on food this month", "what's my balance", "how much budget is left", "what are my tasks tomorrow". Reads answers aloud (can be turned off). Uses the phone's speech service; no microphone permission. |
| **Bank SMS** | Optional, off by default: card / bank / UPI SMS from UAE and Indian banks become entries automatically, with an Undo/Edit notification. Import the last 30 days. "Paste SMS" in the + menu and "Share → Add to Daysum" work without any permission. OTPs, offers, declined and failed payments are ignored. |
| **Tasks** | Notes, checklists (2/5 progress chip), lists (Personal, Work, Home, Shopping + your own) with filter chips, Undo after ticking, Upcoming grouped by day. |
| **Staying on track** | Streak badge on Home, Sunday 7 PM weekly summary, budget alerts at 80% and 100%. |
| **Daybook** | 6-month in/out trend chart with "you usually spend…" line; SMS entries are tagged. |
| **Name** | Daily Tracker → **Daysum** (*your day, summed up*). |

**Built-in voice (1.3):** answers are spoken by Daysum's own offline neural voice (sherpa-onnx + Piper):
*Jenny* (clear British English woman, default) and four Indian English voices (*Priya*, *Ananya*, *Arjun*, *Rohan*),
with Slow / Normal / Brisk / Fast speed in Settings → Voice & speed. The engine and voices (~75 MB) are **not in git**:
`scripts/fetch-voice.sh` downloads them, and both GitHub workflows run it automatically. Building on your own computer?
Run `bash scripts/fetch-voice.sh` once first.

**Assistant conversation:** "summary", "weekly report", "where did my money go?", "compare with last month" are answered
(never added as tasks). The assistant is a chat: follow-ups such as "what about last week?", "and food?", "and income?"
keep the topic, with suggested next questions.

Database version 3 (`MIGRATION_2_3` adds task notes/checklist/list and entry source). Backups from 1.0–1.2 still restore.
All parsing (quick add, voice, SMS) is in `domain/SmartInput.kt`, `domain/BankSms.kt` and `domain/CategoryGuess.kt` and is unit tested.

## What's inside (version 1.1)

| Screen | Features |
|---|---|
| **Opening** | Logo pops in and every letter of "Daysum" drops into place; first launch adds a 3-step setup (currency, optional monthly budget, allow reminders). Respects "remove animations". |
| **Home** | Greeting + date, search, blue summary card (today's tasks done with progress ring, spent today, budget left and daily allowance), quick-add field, Today / Upcoming / Done tabs, task cards with Overdue/Today, reminder, repeat and ⭐ chips. Swipe to delete with Undo. |
| **Tasks** | Bottom sheet with Today / Tomorrow / pick a date / no date, **reminder time**, **repeat** (daily, weekdays, weekly, monthly, yearly — ticking a repeating task moves it to the next date), **important** flag. |
| **Reminders** | Notifications with **Mark done** and **Snooze 15 min**, exact timing when allowed, survive restarts and time-zone changes, optional **daily check-in** ("How did today go? Spent AED 187.50…"). |
| **Centre +** | Asks **Task, Expense or Income?** On the Calendar it adds to the selected day. |
| **Calendar** | Clean month grid (swipe to change month), one dot on busy days, selected day's tasks and money in one list. |
| **Daybook** | 7 days / This month / All time, balance card with money in/out, **monthly budget** with warnings, **insight** ("You've spent 12% less than this time last month"), daily average, where your money went (category bars), history by day. |
| **Add entry** | Expense/Income switch, big amount, number pad, 12 expense / 7 income categories, date, **paid with** (cash, card, bank, wallet/UPI), **repeats** (weekly/monthly/yearly — rent and salary are added automatically), note. |
| **Search** | Finds tasks, notes and categories. |
| **Settings** | Light/Dark/Auto, 5 accent colours, currency, budget, reminders, **app lock** (fingerprint / screen lock), add home-screen widget, **WhatsApp-style backup** (pick a Google Drive file once → Back up now + automatic daily/weekly/monthly), restore, CSV export, erase, privacy policy. |
| **Widget** | "Today" widget: tasks done, spent today, + Task and + Money buttons. |

Also: long-press app-icon shortcuts (Add task / Add money), adaptive + themed icon, edge-to-edge, predictive back,
TalkBack labels, Plus Jakarta Sans font (OFL, see `docs/font-license-OFL.txt`).

Database version 2 (adds reminders, repeats, payment method). Upgrading from 1.0 keeps all data (`MIGRATION_1_2`).
Backups from 1.0 still restore.

## Project layout

```
app/src/main/java/com/allenpeter/dailytracker/
├── DailyTrackerApp.kt · MainActivity.kt (intro, app lock) · AppConfig.kt (privacy URL)
├── domain/     Money, AmountInput, Csv, Dates, Daybook, Repeat, Budget/Insights, Reminders  ← unit tested
├── data/       Room database v2, DataStore settings, repository, backup/CSV
├── reminders/  AlarmManager scheduler, notifications, receivers (alarm, actions, boot)
├── security/   App lock (BiometricPrompt)
├── widget/     Today home-screen widget
└── ui/         theme, components, intro, tasks (Home), calendar, daybook, entry, search, settings
```

## Build

- **No install needed:** push to GitHub; the **Build APK** workflow (Actions tab) runs the tests and produces `daily-tracker-apk` containing **DailyTracker-1.1.0.apk**.
- **Play upload file:** Actions → **Build Play bundle** → Run workflow → `daily-tracker-play-bundle` (`.aab`).
  Needs the 4 repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (same upload key as before).
- **Android Studio:** File → Open this folder → Run ▶.

Before publishing: set `SUPPORT_EMAIL` in `AppConfig.kt`, host `docs/privacy-policy.html`
(public repo `daily-tracker-privacy` → Settings → Pages), then follow **PUBLISHING.md**.
