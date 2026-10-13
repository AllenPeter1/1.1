# Daily Tracker — Android app

Native Android version of **Daily Tracker V1** (by Allen): Tasks, Calendar and Daybook in one app.
Kotlin + Jetpack Compose + Material 3 + Room. Everything is stored on the phone; no account, no internet permission.
App ID: `com.allenpeter.dailytracker` · targets Android 16 (API 36) · runs on Android 8.0+.

## What's inside (version 1.1)

| Screen | Features |
|---|---|
| **Opening** | Logo pops in and every letter of "Daily Tracker" drops into place; first launch adds a 3-step setup (currency, optional monthly budget, allow reminders). Respects "remove animations". |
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
