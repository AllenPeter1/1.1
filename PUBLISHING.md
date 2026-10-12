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
> ✅ TASKS THAT REMIND YOU
> • Add a task in seconds — for today, tomorrow or any date
> • Set a reminder time; tick it off or snooze right from the notification
> • Repeating tasks (daily, weekdays, weekly, monthly, yearly) move to the next date when done
> • Star what's important; see Today, Upcoming and Done
>
> 💰 DAYBOOK — INCOME & EXPENSE
> • Log spending with a fast number pad, 12 categories and "paid with" (cash, card, bank, UPI/wallet)
> • Rent, bills and salary can repeat and are added automatically
> • Monthly budget with what's left and a daily allowance
> • Smart insights: "You've spent 12% less than this time last month"
> • Balance, money in and out, and where your money went
>
> 📅 CALENDAR
> • A clean month view; tap any day to see its tasks and money together
>
> 🔔 DAILY CHECK-IN
> • An optional evening nudge to log what you spent
>
> 🏠 WIDGET & SHORTCUTS
> • "Today" home-screen widget with + Task and + Money
> • Long-press the app icon to add instantly
>
> 🔒 PRIVATE BY DESIGN
> • Optional app lock with fingerprint or screen lock
> • Everything stays on your phone. No sign-up, no internet permission, no ads, no tracking.
>
> 💾 YOUR DATA, YOUR FILES
> • Back up to a file and restore on a new phone; export to CSV for Excel or Google Sheets
>
> ✨ AND MORE
> • Light, dark and auto themes with 5 accent colours
> • Any currency: AED, ₹, $, €, £ and every other ISO currency
> • Search across tasks and entries
>
> Simple, fast and private.

**Permissions declaration (Play Console → App content):**
- *Exact alarms* — Play may ask why the app uses `SCHEDULE_EXACT_ALARM`. Answer: "User-set task reminders that must ring at the time the user picks." (The app works without it; reminders may just be a few minutes late.)
- *Notifications* — no form needed; Android asks the user.

**Graphics**
- [ ] App icon: `store/icon-512.png`
- [ ] Feature graphic: `store/feature-graphic-1024x500.png`
- [ ] Phone screenshots (2–8, at least 1080 px on the short side): take them from an emulator (Pixel 8) with some
      sample expenses, in this order: Home → Task with reminder → Daybook (with budget) → Calendar → Add entry → Widget. Dark-mode shots make a nice extra.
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
