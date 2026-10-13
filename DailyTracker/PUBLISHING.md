# Publishing Daily Tracker on Google Play — checklist

Budget about **3 weeks** for a first launch on a new *personal* developer account (14-day closed test + review).

## 1. Developer account (day 1)
- [ ] Create a Play Console account at play.google.com/console (one-time US$25 fee, ID verification).
- [ ] Personal accounts created after 13 Nov 2023 must run a **closed test with at least 12 testers opted in
      for 14 continuous days** before production. Line up 15–20 people now (friends, colleagues) so drop-outs
      don't reset the clock. Testers need a Gmail/Google account.

## 2. Prepare the build (README.md → "Build")
- [ ] Privacy policy hosted · `SUPPORT_EMAIL` set in `AppConfig.kt` · signing secrets added
- [ ] Actions → Build Play bundle → `daily-tracker-play-bundle` → `app-release.aab`
- [ ] Release build tested on a real phone (tasks add/edit/complete/delete + undo, calendar, daybook add/edit/delete, backup → restore, CSV export, dark mode)

## 3. Create the app in Play Console
- App name: **Daily Tracker – Tasks & Money** (≤30 characters)
- Default language: English · App (not game) · Free

## 4. App content (Policy section) — suggested answers
| Item | Answer |
|---|---|
| Privacy policy | Your hosted `privacy-policy.html` URL |
| Ads | **No**, the app contains no ads |
| App access | All functionality is available without special access (no login) |
| Content rating | Complete the questionnaire: category *Productivity*; answer **No** to violence, sexual content, gambling, user interaction, sharing location, etc. → expect "Everyone / 3+" |
| Target audience | 18+ (keeps you out of the Families program requirements). 13+ is also fine for a budgeting app |
| News app | No |
| Government app | No |
| Financial features | It's a personal to-do list and income/expense log; it offers **no** loans, banking, payments, trading or crypto. Pick the option that matches that description in the form |
| Health | No |
| **Data safety** | See below |

### Data safety form
- Does your app collect or share any of the required user data types? → **No**
  (Data processed only on the device and never sent off it is not "collected" under Play's definition.)
- Is all user data encrypted in transit? → Not applicable (no data leaves the device)
- Do you provide a way for users to request that their data be deleted? → Yes: Settings → Erase all data, or uninstall
- Result shown on your listing: **"No data collected · No data shared"**, which is a strong selling point for a money app.

## 5. Store listing
**Short description (≤80 chars):**
> Tasks, calendar and a daily income & expense book. Private, offline, no sign-up.

**Full description (≤4000 chars):**
> Daily Tracker keeps your day in one place: what you need to do, and where your money went. No account, no ads, nothing leaves your phone.
>
> ✅ TASKS
> • Add tasks with a due date in seconds
> • Tick them off and get a little encouragement as you go
> • See Today (including anything overdue), Upcoming or Completed
> • Edit anytime, swipe to delete, with Undo
>
> 📅 CALENDAR
> • A month view that shows tasks and money on every day
> • Green and red dots for days with income and expenses
> • Tap a day to see its tasks, its Daybook entries and the day's net
>
> 📒 DAYBOOK — INCOME & EXPENSE
> • Log income or expenses with a fast number pad
> • Current balance, plus income, expense and net for this month, the last 7 or 30 days, or all time
> • Income-vs-expense chart and a breakdown by category
> • History grouped by day, tap to edit, swipe to delete
>
> 🔒 PRIVATE BY DESIGN
> Everything stays on your phone. No sign-up, no internet permission, no ads, no tracking.
>
> 💾 YOUR DATA, YOUR FILES
> Export the Daybook to CSV for Excel or Google Sheets, and back up everything to a file you can restore on a new phone.
>
> ✨ AND MORE
> • Any currency: AED, ₹, $, €, £ and every other ISO currency
> • Light and dark themes
> • Live clock with a second Chennai clock
> • Long-press the app icon to add a task or an entry instantly
>
> Simple, fast and private. Created by Allen.

**Graphics**
- [ ] App icon: `store/icon-512.png`
- [ ] Feature graphic: `store/feature-graphic-1024x500.png`
- [ ] Phone screenshots (2–8, at least 1080 px on the short side): take them from an emulator (Pixel 8) with some
      sample expenses, in this order: Tasks → Calendar → Daybook → Add entry → Settings. Dark-mode shots make a nice extra.
- Category: **Finance** · Tags: budget, expense tracker, money manager
- Contact email: your support address

## 6. Closed test (days ~2–16)
- [ ] Testing → Closed testing → create track → upload `app-release.aab` → add release notes
- [ ] Add testers (email list or Google Group) → share the opt-in link
- [ ] Make sure **12+ testers stay opted in for 14 continuous days**; ask them to actually use it and send feedback
- [ ] Fix anything they find, bump `versionCode`, upload again to the same track (doesn't reset the clock)

## 7. Production
- [ ] Dashboard → **Apply for production** (answer the questions about your test honestly; mention the feedback you acted on)
- [ ] After approval: Production → create release → upload the latest `.aab` → roll out (start at 20% if you want a safety margin)
- [ ] Review usually takes a few days.

## After launch
- Watch **Android vitals** (crashes/ANRs) and reviews in Play Console weekly.
- Each update: `versionCode + 1`, test the release build, upload, roll out.
- Google raises the required target API level every year (around August); bump `compileSdk`/`targetSdk` when Studio prompts.
