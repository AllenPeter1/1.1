# Publishing Daysum on Google Play — checklist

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
- App name: **Daysum: Tasks & Expense Tracker** (30 characters — the keywords help people find it)
- Default language: English · App (not game) · Free

## 4. App content (Policy section) — suggested answers
| Item | Answer |
|---|---|
| Privacy policy | Your hosted `privacy-policy.html` URL |
| Ads | **No**, the app contains no ads |
| App access | All functionality is available without special access (no login) |
| Content rating | Complete the questionnaire: category *Productivity*; answer **No** to violence, sexual content, gambling, user interaction, sharing location, etc. → expect "Everyone / 3+" |
| Target audience | 18+ (keeps you out of the Families program requirements) |
| News app | No |
| Government app | No |
| Financial features | It's a personal to-do list and income/expense log; it offers **no** loans, banking, payments, trading or crypto. Pick the option that matches that description in the form |
| Health | No |
| **Data safety** | See below |
| **SMS permissions** | **None in this release** — the app doesn't request READ_SMS / RECEIVE_SMS, so no SMS declaration is needed |

### Data safety form
- Does your app collect or share any of the required user data types? → **No**
  (Data processed only on the device and never sent off it is not "collected" under Play's definition.
  This includes bank payment alerts read by "Spot bank payments" and SMS the user shares or pastes in —
  all processed and stored only on the phone.)
- **Notification access ("Spot bank payments")**: Play asks for a clear in-app explanation before the user is sent to
  Android's Notification access screen. Daysum shows one (Settings → Smart features → Spot bank payments → dialog
  explaining what is read, what is ignored, and that nothing leaves the phone) — keep it if you change the flow. In the
  store listing and privacy policy it is described as optional and off by default. Testing a sideloaded APK on Android
  13+: Android may show "Restricted setting" — open App info → ⋮ → Allow restricted settings (Play installs don't need this).
- Is all user data encrypted in transit? → Not applicable (no data leaves the device)
- Do you provide a way for users to request that their data be deleted? → Yes: Settings → Erase all data, or uninstall
- Result shown on your listing: **"No data collected · No data shared"**.
- Microphone (voice input) and Calendar (read-only meetings) are used on the device only and never stored or sent, so they
  are also **not "collected"**. Problem reports are only sent if the user taps "Send report" and picks an app themselves.
- Before publishing, set your support email in `data/CrashLog.kt` (`SUPPORT_EMAIL`) so "Send report" goes straight to you.

### SMS declaration (only for a LATER release with automatic SMS)
The first release ships **without** SMS permissions (`Features.AUTO_SMS = false`); bank SMS are added with
pasting them into the assistant or Share → Add to Daysum. To add automatic logging in an update: set
`Features.AUTO_SMS = true` in `data/Features.kt`, put back in `AndroidManifest.xml` the two permissions
`<uses-permission android:name="android.permission.RECEIVE_SMS" />` and
`<uses-permission android:name="android.permission.READ_SMS" />` and the receiver
`<receiver android:name=".data.SmsReceiver" android:exported="true" android:permission="android.permission.BROADCAST_SMS"><intent-filter><action android:name="android.provider.Telephony.SMS_RECEIVED" /></intent-filter></receiver>`,
then submit this declaration. Daysum would declare `READ_SMS` and `RECEIVE_SMS` for the optional "Add bank SMS automatically" feature.
Google allows this only under the **"SMS-based money management"** exception, after review.
- Core functionality: *"Daysum is a personal day planner and expense tracker. With the user's opt-in it reads bank, card and UPI transaction SMS on the device to log expenses and income automatically. There is no other way to get this information without the user typing every payment by hand."*
- Explain that the feature is **off by default**, explained in a dialog before the permission is asked, processed entirely on the device, and that OTPs, promotions and personal messages are ignored and never stored.
- Provide a short screen recording: Settings → Smart features → Add bank SMS automatically → dialog → permission → a test bank SMS becoming an entry.

If that declaration is rejected, simply switch back to the release setup above — everything else keeps working.

## 5. Store listing
**Short description (≤80 chars):**
> Your day and your money in one private app. Tasks, calendar, expenses — by voice.

**Full description (≤4000 chars):**
> Daysum adds up your day: what you need to do, and where your money went. Type it, say it, or let your bank SMS log it — no account, no ads, nothing leaves your phone.
>
> ⚡ JUST TYPE OR SAY IT
> • "coffee 15" → expense, Food · "salary 12000" → income · "call bank tomorrow 10am" → task with a reminder
> • Voice assistant: "How much did I spend this week?" "What are my tasks today?" — it answers out loud
>
> 💬 BANK SMS → ENTRIES (optional)
> • Card, bank and UPI messages from UAE and Indian banks become entries automatically, with Undo
> • Or copy a bank SMS and tap "Paste SMS", or share it to Daysum
> • OTPs, offers and personal messages are ignored. Everything is processed on your phone.
>
> ✅ TASKS THAT GET DONE
> • Reminders that ring on time; mark done or snooze from the notification
> • Repeats (daily, weekdays, weekly, monthly, yearly), checklists, notes and lists like Work or Home
> • Today, Upcoming by day, and Done — with Undo if you tick by mistake
>
> 💰 DAYBOOK & SAVINGS GOALS
> • 12 categories, cash / card / bank / UPI, recurring rent, bills and salary
> • Spots bank payment alerts and offers them as entries — one tap to add, or review them later (optional)
> • Savings goals with a piggy bank that fills up
> • Pie chart of money in vs out, and a 6-month trend
>
> 🎙️ ASSISTANT THAT WORKS OFFLINE
> • "Call mom tomorrow 6pm", "coffee 15", "what meetings do I have tomorrow?" — typed or spoken
> • Reminders bell with a Dynamic Island-style alert for overdue tasks
>
> 🏠 WIDGET, CALENDAR & SHORTCUTS
> • Home-screen widget: tick tasks, see today's spending, add in one tap
> • Month calendar with tasks, money and your Google Calendar events together
>
> 🔒 PRIVATE BY DESIGN
> • No sign-up, no internet permission, no ads, no tracking · optional fingerprint lock
> • WhatsApp-style backup to your own Google Drive, plus CSV export
>
> Any currency · Light & dark · 5 accent colours

**App size:** the built-in voice adds roughly 60–75 MB per phone (Play delivers only the phone's own CPU type).
The voice libraries are 16 KB page-aligned, as Google Play requires for Android 15+.

**Open-source notices:** the built-in voice uses sherpa-onnx (Apache 2.0) and Piper voices trained on the
jenny_dioco and L2-ARCTIC datasets. The credit is shown in Settings → About.
- **Jenny (Dioco):** commercial use allowed; the voice must be credited as "Jenny (Dioco)" (done in the app).
- **Indian voices (L2-ARCTIC):** removed in 2.0 because their licence (CC BY-NC 4.0) does not allow commercial use.

**Permissions declaration (Play Console → App content):**
- *SMS* — see "SMS declaration" above.
- *Exact alarms* — Play may ask why the app uses `SCHEDULE_EXACT_ALARM`. Answer: "User-set task reminders that must ring at the time the user picks." (The app works without it; reminders may just be a few minutes late.)
- *Notifications* — no form needed; Android asks the user.

**Graphics**
- [ ] App icon: `store/icon-512.png`
- [ ] Feature graphic: `store/feature-graphic-1024x500.png`
- [ ] Phone screenshots (2–8, at least 1080 px on the short side): take them from an emulator (Pixel 8) with some
      sample expenses, in this order: Home → Task with reminder → Daybook (with savings goal) → Assistant → Calendar → Add entry → Widget. Dark-mode shots make a nice extra.
- Category: **Finance** · Tags: expense tracker, money manager, to-do list, planner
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
