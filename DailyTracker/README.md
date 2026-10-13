# Daily Tracker — Android app

Native Android version of **Daily Tracker V1** (by Allen): Tasks, Calendar and Daybook in one app.
Kotlin + Jetpack Compose + Material 3 + Room. Everything is stored on the phone; no account, no internet permission.
App ID: `com.allenpeter.dailytracker` · targets Android 16 (API 36) · runs on Android 8.0+.

## What's inside

| Tab | Features |
|---|---|
| **Header** (every tab) | Greeting by time of day (Still up? / Good morning / afternoon / evening / night), live clock with date, second **Chennai** clock (hidden when the phone is already on IST) |
| **Tasks** | Add with a due date, tick to complete (green ✓ + pulse), motivation banner with V1's messages, progress "X of Y done", filters All / Today (incl. overdue) / Upcoming / Completed, **tap to edit**, swipe to delete with **Undo**, Clear completed with Undo |
| **Calendar** | Month grid (swipe or ‹ › / Today), task-count badge + green income dot + red expense dot per day, selected day: tasks due (tick/edit/delete/add), day summary (tasks done + Daybook net + progress), Daybook activity with "Add entry" for that day |
| **Daybook** | Period filter (This month / Last 7 days / Last 30 days / All time), current balance (all time), income & expense tiles, income-vs-expense donut with net, spending/income by category bars, transaction history grouped by day with day net, **tap to edit**, swipe to delete with Undo |
| **Add / edit entry** | + Income / − Expense toggle, number pad, built-in categories (Expense: Food & Dining, Transport, Rent & Housing, Utilities, Shopping, Health, Entertainment, Other · Income: Salary, Freelance, Investment, Gift, Other), date (no future dates), note (80 chars), "Expense added — AED 25.00" confirmation |
| **Settings** | Currency (any ISO currency), theme (system / light / dark), export Daybook to CSV, back up / restore everything to a file, erase all, privacy policy, rate, feedback, version |

Also: home-screen long-press shortcuts (**Add entry**, **Add task**), adaptive + themed icon, splash, edge-to-edge,
predictive back, TalkBack labels, Android auto-backup of the database.

Fixes compared with the HTML version: entries and tasks can be **edited**, deletes have **Undo**, **backup/restore + CSV**,
**dark mode**, money stored as exact whole cents with an ISO currency code, "Last 7 days" really is 7 days,
the Tasks list can be filtered by day.

## Project layout

```
app/src/main/java/com/allenpeter/dailytracker/
├── DailyTrackerApp.kt · MainActivity.kt · AppConfig.kt (privacy URL, support email, second clock)
├── domain/   Money, AmountInput, Csv, Dates, Daybook (types, categories, periods, totals), Motivation  ← unit tested
├── data/     Room database (tasks, transactions), DataStore settings, repository, backup/CSV
└── ui/       theme (purple V1 palette), components (header, charts, number pad…), tasks, calendar, daybook, entry, settings
```

## Build

- **No install needed:** push to GitHub; the **Build APK** workflow (Actions tab) runs the tests and produces `daily-tracker-apk`.
- **Play upload file:** Actions → **Build Play bundle** → Run workflow → `daily-tracker-play-bundle` (`.aab`).
  Needs the 4 repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (same upload key as before).
- **Android Studio:** File → Open this folder → Run ▶.

Before publishing: set `SUPPORT_EMAIL` in `AppConfig.kt`, host `docs/privacy-policy.html`
(public repo `daily-tracker-privacy` → Settings → Pages), then follow **PUBLISHING.md**.
