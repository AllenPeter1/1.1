package com.allenpeter.dailytracker.domain

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * What the assistant knows besides your own tasks and money: how Daysum works (help topics),
 * small talk, and what it can't do. Runs offline on the phone.
 *
 * Instead of storing questions word for word, each help topic is described by the *ideas* it
 * needs ("add" + "expense"), and each idea knows its many words, spellings and common typos.
 * So "how do I log what I spent", "where can I enter an expence?" and "adding spending — how?"
 * all reach the same answer — many thousands of wordings from a few hundred lines.
 */
object Knowledge {

    sealed interface Result {
        val answer: String
        val spoken: String get() = answer.replace("→", ", then").replace(" · ", ", ").replace("•", "")

        /** A help topic about Daysum. */
        data class Help(val topic: String, override val answer: String) : Result
        data class SmallTalk(val kind: String, override val answer: String) : Result
        /** Time, date, a quick sum. */
        data class Direct(override val answer: String) : Result
        /** A question about something outside Daysum. */
        data class OffTopic(val kind: String, override val answer: String) : Result
        /** "when is my dentist appointment?" — look through the tasks for it. */
        data class FindTask(val query: String) : Result { override val answer: String get() = "" }
        /** Random letters or nonsense. */
        data class Gibberish(override val answer: String) : Result
    }

    private const val CAN_DO = "I can add tasks and reminders (\"call mom tomorrow 6pm\"), log money (\"coffee 15\", \"salary 12000\"), " +
        "and answer questions like \"how much did I spend this week?\" or \"weekly report\"."

    /**
     * [parsed] is what the normal parser made of the same words, so real data questions
     * ("how much did I spend?") and commands ("coffee 15") are left alone.
     */
    fun understand(input: String, parsed: SmartResult, today: LocalDate = LocalDate.now(), now: LocalTime = LocalTime.now()): Result? {
        val raw = input.trim()
        if (raw.isEmpty()) return null
        val text = normalize(raw)
        if (text.isEmpty()) return Result.Gibberish("Hmm, I didn't catch any words there. $CAN_DO")
        val plain = text.removePrefix("pls ").removePrefix("please ").removePrefix("plz ").removePrefix("hey daysum ").removePrefix("hi daysum ").removePrefix("ok daysum ").removePrefix("daysum ")
            .removeSuffix(" please").trim()

        if (isGibberish(plain)) return Result.Gibberish("Sorry, that didn't look like words I know. $CAN_DO")
        smallTalk(plain, now)?.let { return it }
        direct(plain, today, now)?.let { return it }

        val dataQuestion = parsed is SmartResult.Ask && parsed.question != Question.Help
        val isCommand = (parsed is SmartResult.AddMoney) ||
            (parsed is SmartResult.AddTask && (parsed.day != null || parsed.time != null || parsed.list != null || parsed.repeat != Repeat.NONE))
        val strong = HOW_TO.containsMatchIn(plain) || HOW_TO_ANYWHERE.containsMatchIn(plain) || PROBLEM.containsMatchIn(plain) || REQUEST.containsMatchIn(plain)
        val asks = strong || raw.endsWith("?") || QUESTION_START.containsMatchIn(plain)

        val topic = bestTopic(plain)
        // "what are my tasks tomorrow", "tell me tomorrow's meetings": the user wants their own
        // agenda, not the help page about the Upcoming tab — unless they ask how something works.
        val agenda = parsed is SmartResult.Ask && parsed.question is Question.Tasks &&
            !(HOW_TO.containsMatchIn(plain) && !Regex("^what (is|are) ").containsMatchIn(plain)) &&
            // "what is the calendar for", "what are overdue tasks": about the app, when no day is named.
            !(Regex("^what (is|are) (?!my )").containsMatchIn(plain) && !Regex("\\b(today|tonight|tomorrow|week|monday|tuesday|wednesday|thursday|friday|saturday|sunday|upcoming|next)\\b").containsMatchIn(plain)) &&
            !Regex("\\b(add|edit|delete|remove|complete|mark|reschedule|move|search|create|make|repeat|change|rename)\\b").containsMatchIn(plain) &&
            !Regex("\\b(how to|how do i|how can i|how should i|how does|where (do|can|is|are)|why|explain|not (working|showing|syncing)|tab|tabs|screen|page|button|feature|option|setting|settings)\\b").containsMatchIn(plain)
        if (agenda) return null
        if (topic != null && (strong || (asks && !dataQuestion && !isCommand))) return Result.Help(topic.id, topic.answer)
        if (dataQuestion) return null

        findTask(plain)?.let { return it }
        if (asks || ASKS_ANYWHERE.containsMatchIn(plain) || (REQUEST.containsMatchIn(plain) && !isCommand)) offTopic(plain)?.let { return it }
        if (isCommand) return null
        // A question we can't answer: say so instead of saving it as a task.
        if (asks && (parsed is SmartResult.AddTask || parsed is SmartResult.Ask)) {
            return Result.OffTopic(
                "unknown",
                "I'm not sure about that one. I'm Daysum's assistant, so I know your tasks, reminders and money, and how the app works. $CAN_DO",
            )
        }
        return null
    }

    // ---- Words → ideas ----

    /** Lower case, contractions opened up ("can't" → "cannot"), punctuation removed. */
    fun normalize(s: String): String {
        var t = s.lowercase(Locale.ROOT).replace('’', '\'').replace('‘', '\'')
        t = t.replace(Regex("\\bcan'?t\\b"), "cannot").replace(Regex("\\bwon'?t\\b"), "will not")
            .replace(Regex("n't\\b"), " not").replace(Regex("'m\\b"), " am").replace(Regex("'re\\b"), " are")
            .replace(Regex("'ll\\b"), " will").replace(Regex("'ve\\b"), " have").replace(Regex("'d\\b"), " would")
            .replace(Regex("\\b(what|where|how|who|it|that|there|when|here)'s\\b"), "$1 is")
            .replace(Regex("'s\\b"), "").replace(Regex("\\b(whats|wats|wat is)\\b"), "what is").replace(Regex("\\bhw\\b"), "how")
        t = t.replace(Regex("[^\\p{L}\\p{N}%+*/.\\- ]"), " ").replace(Regex("(?<!\\d)[.\\-]|[.\\-](?!\\d)"), " ")
        return t.replace(Regex("\\s+"), " ").trim()
    }

    internal fun stem(w: String): String {
        var s = w
        if (s.length > 4 && s.endsWith("ies")) s = s.dropLast(3) + "y"
        else if (s.length > 5 && s.endsWith("ing")) s = s.dropLast(3)
        else if (s.length > 4 && s.endsWith("ed")) s = s.dropLast(2)
        else if (s.length > 4 && (s.endsWith("ches") || s.endsWith("shes") || s.endsWith("xes") || s.endsWith("sses"))) s = s.dropLast(2)
        else if (s.length > 3 && s.endsWith("s") && !s.endsWith("ss") && !s.endsWith("us") && !s.endsWith("is")) s = s.dropLast(1)
        if (s.length >= 5 && s.endsWith("e")) s = s.dropLast(1)
        return s
    }

    private fun stems(text: String): List<String> = text.split(' ').filter { it.isNotEmpty() }.map(::stem)

    /** Idea → the words, phrases and usual misspellings that mean it. */
    private val CONCEPTS: Map<String, List<String>> = mapOf(
        "app" to "daysum, day sum, days um, this app, the app, app, application",
        "task" to "task, tasks, todo, to do, to-do, todos, chore, chores, job list, things to do",
        "reminder" to "reminder, reminders, remainder, remainders, remind, reminding, alarm, alarms, reminer, reminde",
        "notification" to "notification, notifications, notify, notfication, notificaton, alert, alerts, ring, ringing, rings",
        "expense" to "rent, bills, fees, expense, expenses, expence, expences, spend, spending, spent, purchase, purchases, bought, outgoing, payment made, bill paid",
        "income" to "income, incomes, received, receive, salary, earning, earnings, earn, earned, received money, receive money, credit, credited, money in, inflow",
        "entry" to "entry, entries, transaction, transactions, line, item",
        "money" to "money, finance, finances, financial, cash flow, amount, amounts",
        "daybook" to "daybook, day book, ledger, money tab, wallet tab, money page, accounts page",
        "add" to "add, adding, added, save, create, creating, make, new, enter, entering, log, logging, record, put, insert, write, input, capture, track, tracking, save it, note down, set",
        "edit" to "edit, editing, change, changing, modify, update, rename, correct, fix, alter, adjust",
        "delete" to "delete, deleting, deleted, remove, removing, erase, get rid, discard, trash, dismiss",
        "done" to "done, complete, completed, completing, finish, finished, tick, ticked, check off, mark, mark as done, cross off, strike",
        "undo" to "undo, revert, take back, mistake, mistakenly, accident, accidentally, by mistake, wrongly, recover, get back, bring back, retrieve, restore deleted",
        "repeat" to "repeat, repeating, recurring, recurrence, recur, every day, daily, weekly, monthly, yearly, every week, every month, routine, regular, regularly",
        "snooze" to "snooze, remind later, remind me later, postpone, later",
        "important" to "important, star, starred, priority, prioritise, prioritize, urgent, flag, pin",
        "list" to "list, lists, tag, tags, label, labels, project, projects, hashtag, folder",
        "checklist" to "checklist, check list, subtask, subtasks, sub task, sub tasks, steps, step",
        "note" to "note, notes, description, details, comment, comments, memo",
        "overdue" to "overdue, missed, past due, pending, old task, old tasks, yesterday task",
        "upcoming" to "upcoming, future, planned, next days",
        "history" to "history, done tab, completed task, completed tasks, finished task, finished tasks, past task",
        "reschedule" to "move, reschedule, shift, change date, change the date, another day, different day, push",
        "search" to "search, searching, find, look for, look up, locate, old expenses, old expense, old entries, old tasks, past expenses, previous expenses, older entries, see old, view old",
        "bell" to "bell, bell icon, notification icon, island, dynamic island, black pill, pill, popup at top, red number, badge",
        "calendar" to "calendar, calender, calander, month view, date view",
        "category" to "category, categories, catagory, categery, catogory, type of expense, kind of expense",
        "custom" to "make category, make a category, make categories, make own category, create a category, create categories, add a category, add categories, custom category, custom categories, own category, own categories, my own category, new category, new categories, create category, add category, personal category, category of my own, own type",
        "payment" to "payment method, payment mode, paid by, pay by, card, cash, bank transfer, upi, wallet, gpay, google pay, apple pay, phonepe, paytm, credit card, debit card",
        "budget" to "budget, budjet, budgets, spending limit, limit, cap, allowance, monthly limit",
        "balance" to "balance, net, remaining, left over, total money",
        "chart" to "chart, charts, graph, graphs, trend, trends, analytics, statistics, stats, insights, visual, line chart",
        "currency" to "currency, currencies, dirham, dirhams, aed, rupee, rupees, inr, dollar, dollars, usd, euro, euros, eur, pound, pounds, gbp, riyal, sar, dinar, dinars, symbol",
        "multiple" to "multiple, two, different, more than one, several, both, mixed",
        "export" to "export, exporting, excel, csv, spreadsheet, sheet, download my data, pdf, print, tally",
        "period" to "period, this month, last 30 days, 30 days, 7 days, all time, filter, range, date range",
        "past" to "yesterday, past date, old date, previous day, earlier date, backdate, last week, earlier day",
        "split" to "split, split bill, share bill, divide, splitwise, group expense, friends owe",
        "saving" to "savings, goal, goals, target, save money, saving goal",
        "loan" to "loan, loans, debt, debts, lend, lent, borrow, borrowed, owe, owes, emi",
        "receipt" to "receipt, receipts, photo, photos, picture, image, attach, attachment, scan, bill photo",
        "bankLink" to "link bank, link my bank, connect bank, connect my bank, bank sync, net banking, open banking, bank account link",
        "sms" to "sms, message, messages, text message, text messages, bank message, bank messages, bank sms, inbox, sms reading, read sms, read my sms",
        "permission" to "permission, permissions, allow, access, grant",
        "safe" to "upload, uploaded, uploading, uploads, sent anywhere, send anywhere, shared with anyone, anywhere, server, servers, safe, safety, secure, security, privacy, private, trust, risk, risky, dangerous, spy, steal, hack, hacked, leak, sell my data, sell data",
        "share" to "share, sharing, paste, copy, forward",
        "duplicate" to "duplicate, duplicates, twice, double, two times, repeated entry",
        "disable" to "off, disable, turn off, switch off, deactivate, stop",
        "enable" to "enable, turn on, switch on, activate",
        "voice" to "voice, voices, speak, speaking, speech, talk, talking, mic, microphone, say, spoken, audio",
        "talkback" to "talk back, talkback, read aloud, read out, speak back, voice reply, answer out loud, aloud, reply in voice",
        "speed" to "speed, fast, faster, slow, slower, quick, quicker, pace",
        "delay" to "too long, takes long, so long, very long, delay, delayed, lag, lagging, wait, waiting, takes time, taking time, long time, late, slow response",
        "sound" to "sound, volume, hear, hearing, silent, mute, muted, no voice, no sound, quiet",
        "accent" to "accent, voice type, male voice, female voice, man voice, lady voice, girl voice, boy voice, change voice, change the voice, other voice, indian accent, british, american",
        "assistant" to "assistant, ai, chatbot, chat bot, bot, daysum assistant",
        "example" to "example, examples, sample, samples, command, commands, phrase, phrases, what to say, what can i say",
        "atOnce" to "multiple tasks, several tasks, two tasks, many tasks, at once, one sentence, same time, two reminders, two times",
        "wrong" to "wrong, incorrect, misunderstood, misunderstand, understood wrong, bad answer",
        "backup" to "copy my data, copy data, copy everything, save everything, save all, backup, backups, back up, bakup, backp, google drive, drive, cloud, save my data, save data, copy of my data",
        "auto" to "how often, when does, what time, auto, automatic, automatically, by itself, on its own, scheduled, every night, daily backup, regularly",
        "restore" to "load my backup, load the backup, load a backup, open my backup, restore, restoring, recover data, bring back data, import, load backup, get my data back, get data back",
        "phone" to "changed my phone, changed phone, change my phone, changing my phone, bought a new phone, new device, change device, changed mobile, new phone, change phone, changing phone, another phone, switch phone, old phone, transfer, move data, migrate, new mobile, change mobile",
        "fail" to "not coming, not come, is not coming, fail, failed, failing, failure, error, not working, did not work, does not work, problem, issue",
        "location" to "location, folder, stored, saved, kept, where is it saved, where is it stored",
        "theme" to "theme, themes, dark mode, dark, light mode, night mode, black theme, appearance, look",
        "color" to "color, colour, colors, colours, accent color, accent colour, purple, blue, green, orange, pink, rose, violet",
        "lock" to "lock, app lock, fingerprint, face unlock, pin, password, passcode, biometric, protect",
        "widget" to "widget, widgets, widjet, home screen, homescreen",
        "vibration" to "vibration, vibrate, vibrating, haptic, haptics, buzz",
        "checkin" to "check in, check-in, checkin, daily check in, evening nudge, nudge, evening reminder",
        "weeklySummary" to "weekly summary, sunday summary, week summary, weekly notification",
        "battery" to "battery, battery saver, power saving, optimization, optimisation, optimize, killed, background, doze",
        "exact" to "exact alarm, exact alarms, alarms and reminders, on time, exact time, precise",
        "erase" to "erase everything, erase all, wipe, reset, start fresh, start over, delete everything, delete all, clear all, clear everything",
        "uninstall" to "uninstall, reinstall, remove the app, delete the app, delete app",
        "shortcut" to "shortcut, shortcuts, long press, long-press, app icon, quick action",
        "preview" to "preview, text below, below the box, quick add, input box, typing box",
        "free" to "free, price, premium, pro version, subscription, paid version, charge, charges, fee, fees, pay for the app, cost of the app",
        "ads" to "ad, ads, advert, adverts, advertisement, advertisements, advertising, commercial",
        "account" to "account, accounts, login, log in, sign in, sign up, signup, register, username, user id",
        "offline" to "offline, internet, wifi, wi-fi, online, mobile data, network, connection",
        "language" to "language, languages, langauge, hindi, arabic, tamil, malayalam, telugu, urdu, french, spanish, multilingual",
        "contact" to "contact, support, feedback, help desk, developer, email you, reach you, complaint, suggestion, feature request, request a feature",
        "rate" to "rate, rating, review, stars, play store review",
        "device" to "iphone, ios, ipad, web, website, computer, pc, laptop, mac, windows, tablet, desktop, browser, smartwatch, watch",
        "sync" to "sync, synchronize, synchronise, two devices, two phones, family, partner, wife, husband, spouse, share with, shared, together, collaborate",
        "appUpdate" to "update the app, update app, new version, latest version, app update",
        "data" to "data, information, info, details",
        "crash" to "crash, crashed, crashes, crashing, force close, force closed, keeps stopping, closes by itself, closed by itself, app closed, closes suddenly, hangs, hanging, freezes, frozen, not opening, does not open",
        "timeline" to "timeline, time line, timeline view, day view, schedule view, hour view, my day view",
        "greeting" to "greeting, good morning text, sun icon, sky icon",
        "askai" to "ask ai, ask ai button, purple button, floating button",
    ).mapValues { (_, v) -> v.split(',').map { it.trim() }.filter { it.isNotEmpty() } }

    /** Each idea's phrases, as stemmed word lists. */
    private val PHRASES: List<Pair<String, List<String>>> = CONCEPTS.flatMap { (c, words) ->
        words.map { c to stems(normalize(it)) }
    }.filter { it.second.isNotEmpty() }

    /** Single words, for catching small typos ("notifcation", "calandar"). */
    private val SINGLE: List<Pair<String, String>> = PHRASES.filter { it.second.size == 1 && it.second[0].length >= 6 }.map { it.first to it.second[0] }

    /** Longest phrases first, so "spending limit" means budget, not "spending" + "limit". */
    private val PHRASES_LONGEST = PHRASES.sortedByDescending { it.second.size }

    internal fun concepts(text: String): Set<String> {
        val words = stems(text)
        val used = BooleanArray(words.size)
        val found = HashSet<String>()
        for ((c, phrase) in PHRASES_LONGEST) {
            var i = 0
            while (i + phrase.size <= words.size) {
                if ((phrase.indices).all { !used[i + it] && words[i + it] == phrase[it] }) {
                    found += c
                    for (k in phrase.indices) used[i + k] = true
                    i += phrase.size
                } else {
                    i++
                }
            }
        }
        // Plain words count too, so topics can also ask for "how", "what", "help" …
        words.forEachIndexed { i, w -> if (!used[i]) found += w }
        // Small typos in longer words: "notifcation", "calandar".
        words.forEachIndexed { i, w ->
            if (used[i] || w.length < 6) return@forEachIndexed
            for ((c, s) in SINGLE) {
                if (c !in found && kotlin.math.abs(s.length - w.length) <= 1 && editDistance(w, s) <= (if (w.length >= 8) 2 else 1)) found += c
            }
        }
        return found
    }

    private fun containsRun(words: List<String>, run: List<String>): Boolean {
        if (run.size > words.size) return false
        for (i in 0..words.size - run.size) {
            if ((run.indices).all { words[i + it] == run[it] }) return true
        }
        return false
    }

    private fun editDistance(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]
            d[0] = i
            for (j in 1..b.length) {
                val tmp = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return d[b.length]
    }

    // ---- Help topics ----

    class Topic(val id: String, val needs: List<Set<String>>, val answer: String, val not: Set<String> = emptySet(), val boost: Set<String> = emptySet())

    /** "add & expense|income" = needs an "add" idea and an "expense" or "income" idea. */
    private fun t(id: String, needs: String, answer: String, not: String = "", boost: String = "") = Topic(
        id,
        needs.split('&').map { g -> g.split('|').map { it.trim() }.filter { it.isNotEmpty() }.map { if (it in CONCEPTS) it else stem(it) }.toSet() },
        answer,
        not.split('|').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
        boost.split('|').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
    )

    /** More specific topics first: on a tie, the earlier one wins. */
    val TOPICS: List<Topic> = listOf(
        // Voice & assistant
        t("voice_delay", "voice|talkback|assistant|sound & delay|speed",
            "Daysum's voice now starts in about a second. It loads a moment after you open the app and stays ready. If it's ever still loading, your phone's own voice answers instead so you never wait. Answers are spoken at a brisk 1.2× pace."),
        t("voice_silent", "voice|talkback|assistant & sound|fail",
            "Can't hear the answers? Turn up the MEDIA volume (press volume up while Daysum is open), and check \"Talk back: Yes\" at the top of the assistant chat or in Settings → Smart features."),
        t("voice_accent", "accent",
            "Daysum uses one clear, easy-to-follow English voice that works offline and sounds the same on every phone. Choosing other voices was removed to keep things simple."),
        t("talkback", "talkback|voice & disable|enable|edit|done", "Use the \"Talk back: Yes / No\" switch at the top of the assistant chat, or Settings → Smart features → Talk back. With No, answers are only shown on screen."),
        t("many_at_once", "atOnce", "Yes! Say several things in one go: \"meeting tomorrow at 2 pm and 4 pm\" makes two tasks, and \"coffee 15 and taxi 30\" logs two expenses. One Undo removes them all."),
        t("assistant_wrong", "assistant|voice & wrong|undo",
            "If the assistant got something wrong, tap Undo under its answer, or Edit to fix it. You can also say it again more simply, e.g. \"lunch 32 yesterday\" or \"call bank Monday 10am\"."),
        t("examples", "example", "Try: \"coffee 15\", \"lunch 32 card yesterday\", \"salary 12000\", \"call mom tomorrow 6pm\", \"gym every weekday 7am\", \"how much did I spend this week?\", \"where did my money go?\", \"weekly report\", \"compare with last month\"."),
        t("assistant_questions", "assistant|voice & question|ask", "Ask about your money and plans: \"how much did I spend today / this week / this month?\", \"what did I spend on food?\", \"what's my balance?\", \"budget left?\", \"what are my tasks tomorrow?\", \"weekly report\", \"where did my money go?\" — and follow up with \"what about last month?\"."),
        t("askai", "askai", "The ✨ Ask AI button opens the Daysum assistant. Type or tap the mic to add tasks, log money, or ask about your spending."),
        t("voice_use", "voice|assistant & add|ask|use|work|how",
            "Tap the mic (on Home, or in the assistant chat) and just talk: \"coffee 15\", \"call mom tomorrow 6pm\", or \"how much did I spend this week?\". You see your words as you speak, and on most newer phones it works offline."),

        // Backup
        t("backup_phone", "phone", "Moving to a new phone: on the old phone, Settings → Backup → Backup location → choose Google Drive, and tap back up. On the new phone install Daysum, then Settings → Restore a backup and pick that file. Everything comes back.", boost = "backup|restore|data|task|expense|entry"),
        t("backup_fail", "backup & fail", "If a backup failed, open Settings → Backup and choose the backup location again (Google Drive or a folder) — Android sometimes drops the permission. Check you're signed in to Drive and have space, then tap back up."),
        t("backup_where", "backup & location", "Backups are saved where you chose in Settings → Backup → Backup location — a Google Drive folder or a folder on this phone. The file name starts with \"daysum-backup\"."),
        t("backup_auto", "backup & auto|repeat|time", "Settings → Backup → Back up automatically: Daily, Weekly or Monthly. It runs around 2 AM, like WhatsApp, to the location you chose. You can also back up any time from the same screen."),
        t("restore", "restore|undo & backup|restore", "Settings → Restore a backup, then pick your Daysum backup file (from Google Drive or a folder). Your tasks, entries and settings come back."),
        t("backup", "backup", "Settings → Backup → Backup location → choose Google Drive (or a folder), then turn on Back up automatically. Daysum then saves a copy daily, weekly or monthly. Turn on \"Protect with a password\" so only you can open your backups."),

        // SMS
        t("sms_safe", "sms & safe|permission|data", "Daysum never reads your SMS inbox. With \"Spot bank payments\" on, it glances at new notifications only to find bank payment alerts — chats, OTPs, offers and everything else are ignored and never stored. Nothing is added until you tap Add, and nothing leaves your phone: Daysum has no internet access."),
        t("sms_missing", "sms & fail|missing|not|work", "If a bank payment wasn't spotted: open Daybook and tap Check notifications — Daysum pulls payments from the bank app, wallet and SMS notifications already on your phone. Also check Settings → Smart features says \"Spotting bank payments\", that Daysum is switched on in Android's Notification access, and that your Messages app shows notifications. Some phones stop apps in the background to save battery — allow Daysum to run in the background (phone Settings → Apps → Daysum → Battery → Unrestricted). You can always share the SMS to Daysum (Share → Add to Daysum) or type it, like \"lulu 45\"."),
        t("sms_duplicate", "sms|entry|expense|income & duplicate", "Daysum remembers each bank SMS it has added, so the same message isn't added twice. If you see a double, swipe one entry away to delete it."),
        t("sms_off", "sms & disable", "To stop spotting bank payments: Settings → Smart features → Spotting bank payments → Turn off. You can also remove Daysum from Notification access in Android settings."),
        t("sms_share", "sms & share", "You can share or copy any bank SMS into Daysum: long-press the SMS → Share → Add to Daysum, or copy it and paste it into the assistant (Ask AI). Daysum reads the amount and shop."),
        t("sms", "sms", "Turn on Settings → Smart features → Spot bank payments automatically. When your bank texts you or its app sends an alert, Daysum spots the payment and offers it — one tap to add, or collected in Daybook to review. No bank login, no SMS permission, and nothing is uploaded.", boost = "add|expense|income|auto|entry|money"),

        // Money
        t("custom_category", "custom", "Daysum has a fixed set of categories (Food, Groceries, Transport, Rent, Bills, Shopping, Health, Fun, Subscriptions, Education, Travel, Other; and Salary, Freelance, Business, Investment, Gift, Refund for income). Pick the closest one and add a note — notes are searchable."),
        t("category", "category", "Daysum picks the category from your words (\"taxi\" → Transport). If you change it once, Daysum remembers — next time the same word goes to your category. Expenses: Food, Groceries, Transport, Rent, Bills, Shopping, Health, Fun, Subscriptions, Education, Travel, Other."),
        t("budget_alert", "budget & notification|alert", "Daysum doesn't use budgets or budget alerts. You still get a weekly summary every Sunday, and you can ask me \"how much did I spend this week?\" any time."),
        t("budget", "budget", "Daysum keeps money simple without budgets. Ask me \"how much did I spend this month?\", see the trend chart in Daybook, or set a savings goal in Daybook → Savings goals."),
        t("balance_meaning", "balance", "Balance is everything you received minus everything you spent, for the period selected in Daybook (this month, 7 days, 30 days or all time). Ask me \"what's my balance?\" for the total."),
        t("chart", "chart", "Daybook's trend chart shows six months: the solid line is spending, the dotted line is income, and the dashed line is your average. Tap a month to see what you saved or overspent."),
        t("multi_currency", "currency & multiple", "Daysum uses one currency at a time. For a payment in another currency, log the amount in your main currency and add the original in the note (e.g. \"USD 20\")."),
        t("currency", "currency", "Your main currency is in Settings → Currency. Paid or received money in another currency? Turn on Settings → Use other currencies, then add it (for example INR next to AED). When adding an entry, tap that currency and type the amount as it was — Daysum converts it to your main currency at the exchange rate (tap the rate to change it) and keeps the original amount in the note, so everything stays in one book."),
        t("export", "export", "Settings → Your data → Export to Excel (CSV) saves all your entries as a file you can open in Excel or Google Sheets."),
        t("period", "period & edit|tab|daybook|switch|see|show|view|filter|choose|pick|change", "In Daybook, use the tabs at the top to switch between This month, 7 days, Last 30 days and All time."),
        t("past_entry", "add|edit & past", "Just say the day: \"lunch 30 yesterday\" or \"taxi 25 on 12 Oct\". Or tap + → Expense and change the date before saving."),
        t("recurring_money", "repeat & expense|income|entry|money", "Say it with a repeat: \"rent 4500 every month\" or \"netflix 39 monthly\". Or tap + → Expense, then choose Repeat. Daysum adds it again each time it's due."),
        t("payment_method", "payment", "Say how you paid — \"lunch 32 card\", \"taxi 20 cash\", \"groceries 150 upi\" — or pick Cash, Card, Bank transfer or Wallet / UPI when adding an entry."),
        t("split", "split", "Splitting bills with friends isn't built in yet. Log your own share as the expense, and add who owes what in the note."),
        t("saving", "saving", "Daybook → Savings goals → New: give it a name and a target (e.g. New phone, 3,000). Tap \"Add money\" whenever you put some aside and watch it fill up. It only tracks the goal — it isn't counted as spending."),
        t("loan", "loan", "Loans and money lent aren't tracked separately. Log what you pay (\"EMI 1500 every month\") as an expense and money returned as income, with a note."),
        t("receipt", "receipt", "Photos of receipts aren't supported yet — Daysum keeps everything small and private on your phone. Add the details in the entry's note instead."),
        t("bank_link", "bankLink", "Daysum never asks for bank logins. Instead, turn on \"Spot bank payments\" in Settings and it offers each bank payment alert as an entry — or share a bank SMS to Daysum."),
        t("delete_entry", "delete & expense|income|entry|money", "Swipe an entry left or right in Daybook to delete it (Undo appears right away). Or tap it and use the delete icon at the top."),
        t("edit_entry", "edit & expense|income|entry|money", "Tap the entry in Daybook to open it, change the amount, category, date, payment or note, then save."),
        t("add_income", "add & income", "Say or type it: \"salary 12000\", \"received 500 from dad\", \"freelance 3000\". Or tap + → Income."),
        t("add_expense", "add & expense|money|entry", "Type or say it on Home: \"coffee 15\", \"lunch 32 card\", \"taxi 25 yesterday\". Or tap + → Expense. Daysum picks the category for you."),
        t("daybook", "daybook", "Daybook is your money diary: every expense and income, your balance, budget, spending by category and the six-month trend chart."),

        // Tasks
        t("reminder_problem", "reminder|notification & fail|delay|not|missing|late",
            "If reminders don't ring: 1) allow notifications for Daysum, 2) in phone Settings → Apps → Daysum allow \"Alarms & reminders\", 3) set Daysum's battery to Unrestricted, and on Xiaomi, Oppo, Realme or Vivo phones allow Auto-start."),
        t("battery", "battery", "Some phones put apps to sleep to save battery, which delays reminders and stops payment spotting. In phone Settings → Apps → Daysum → Battery choose Unrestricted (or Allow background activity), and allow Auto-start if your phone has it."),
        t("exact_alarm", "exact", "\"Alarms & reminders\" lets Daysum ring exactly on time. Settings → Reminders → Ring reminders on time → allow it."),
        t("snooze", "snooze", "When a reminder rings, tap \"Snooze 15 min\" on the notification. Or open the task and pick a new time."),
        t("repeat_task", "repeat", "Say it with a repeat: \"gym every weekday 7am\", \"pay rent every month on the 1st\", \"water plants every Sunday\". Or open a task → Repeat. When you tick it, the next one appears."),
        t("reminder", "reminder", "Add a time to any task — \"call mom tomorrow 6pm\" — and Daysum reminds you then. Or open a task → Reminder. The notification has Mark done and Snooze buttons."),
        t("bell", "bell", "The bell on Home shows how many tasks are overdue or have a reminder coming up this week. It keeps ringing gently until you deal with them, and buzzes when a new reminder is set. Tap it to open the island at the top: tick tasks done or tap one to open it."),
        t("overdue", "overdue", "Overdue tasks are ones from earlier days you haven't ticked. They stay at the top of Today until you finish, move or delete them. The bell shows how many there are."),
        t("reschedule", "reschedule", "Open the task (tap it) and change its date or reminder. Or just say it again with the new day, and delete the old one."),
        t("checklist", "checklist", "Open a task → Checklist to add steps. Tick them off one by one — the task shows your progress (e.g. 2/5)."),
        t("task_notes", "note", "Open a task (tap it) and type in Notes — for addresses, numbers or details."),
        t("lists", "list", "Group tasks in lists like Work or Home: open a task → List, or type a hashtag — \"send report Friday #work\". Filter by list with the chips above your tasks."),
        t("important", "important", "Mark a task important by opening it → Important, or add \"!\" or \"urgent\" when you type it. Important tasks show a star and stay on top."),
        t("timeline", "timeline", "Home → Today shows your day in order: missed tasks first, then a red \"Now\" line, what's still to come with \"in 14 min\", tasks without a time under \"Anytime today\", and finished ones folded under \"Done today\"."),
        t("backup_password", "backup & lock|safe", "Settings → Backup → Protect with a password. Your backups are then locked: only someone with the password can restore them. Write it down — if it's forgotten, the backup can't be opened."),
        t("goal_add", "saving & money|take|withdraw", "Daybook → Savings goals → tap \"Add money\" on the goal. Took some out? Use \"Take out\" in the same box. Tap the goal itself to rename it, change the target or delete it."),
        t("upcoming", "upcoming", "The Upcoming tab lists tasks with a future date, grouped by day — Tomorrow, then the days after."),
        t("history", "history", "Finished tasks go to the Done tab, newest first. Tap one to reopen it."),
        t("undo", "undo", "Right after you tick, delete or add something, tap Undo on the message at the bottom (or in the assistant chat). Deleted items can't be brought back later, so keep backups on."),
        t("complete_task", "done & task", "Tap the circle next to a task to tick it done. Ticked by mistake? Tap Undo. Repeating tasks move to their next date."),
        t("delete_task", "delete & task|reminder", "Swipe a task left or right to delete it (tap Undo if it was a mistake). Or open it and tap Delete."),
        t("edit_task", "edit & task|reminder", "Tap any task to open it: change the text, date, reminder, repeat, list, checklist or notes, then save."),
        t("add_task", "add & task", "Type it on Home and press +: \"call bank tomorrow 10am\". Or tap + → Task, or use the mic. Add a time to get a reminder, and \"every Monday\" to repeat it."),
        t("calendar", "calendar", "The Calendar tab shows your month: dots mark days with tasks, spending or calendar events. Tap Allow on the calendar card to see meetings and birthdays from your phone's calendar (Google, Outlook …). Then you can ask me \"when is Darthi's birthday?\" or \"what's on tomorrow?\"."),
        t("search", "search", "Tap the magnifier on Home to search all tasks and Daybook entries by words, notes or amounts."),
        t("preview", "preview", "As you type in the Home box, the line below shows what Daysum understood (\"Expense · AED 15 · Food\" or \"Task · Tomorrow · 10 AM\") before you add it."),

        t("crash", "crash", "Sorry about that! If Daysum closes unexpectedly, it offers to send a short technical report the next time you open it — no personal data, and you choose how to send it. Updating from the Play Store usually fixes it too."),

        // Settings & app
        t("erase", "erase", "Settings → Your data → Erase all data deletes every task and entry from this phone. It can't be undone, so make a backup first."),
        t("uninstall", "uninstall", "Uninstalling deletes Daysum's data from the phone. Make a backup first (Settings → Backup), then use Restore a backup after installing again."),
        t("theme", "theme", "Settings → Appearance: choose Light, Dark or follow the phone (System)."),
        t("color", "color & edit|app|theme|use|pick|choose|enable|change|set", "Settings → Appearance → pick an accent colour: Blue, Green, Orange, Rose or Violet."),
        t("lock", "lock", "Settings → Privacy & extras → App lock asks for your fingerprint or screen lock each time Daysum opens."),
        t("widget", "widget", "Long-press your home screen → Widgets → Daysum, and drag it out. It shows today's tasks and spending."),
        t("vibration", "vibration", "Daysum gives a short buzz when you add, save, tick or delete. It follows your phone's own vibration setting — turn off touch vibration in the phone's Sound & vibration settings to stop it."),
        t("checkin", "checkin", "The daily check-in is an evening nudge to log what you spent. Turn it on and pick the time in Settings → Reminders → Daily check-in."),
        t("weekly", "weeklySummary", "Every Sunday evening Daysum sends a short summary of your week: what you spent, how it compares, and tasks done."),
        t("notifications", "notification & enable|disable|permission|fail", "Daysum needs notification permission for reminders. If Settings shows \"Notifications are off\", tap it to allow, or go to phone Settings → Apps → Daysum → Notifications."),
        t("shortcut", "shortcut", "Long-press the Daysum icon for shortcuts: Add task, Add expense and Voice."),
        t("greeting", "greeting", "The sky icon follows the time of day — sunrise, sun, sunset and moon — with a matching greeting."),
        t("privacy", "safe", "Your data stays on your phone. Daysum has no account, no ads and no tracking, and it doesn't use the internet. You decide where backups go, and you can lock them with a password.", boost = "data|app|task|expense|money|backup|sms"),
        t("offline", "offline", "Daysum works fully offline — tasks, money, reminders and the assistant all run on your phone. Only your backup to Google Drive uses the internet, through Android."),
        t("free", "free", "Daysum is free to use, with no ads."),
        t("ads", "ads", "No ads — ever. Daysum doesn't show ads or track you."),
        t("account", "account", "No account needed. Daysum works straight away; your data stays on this phone (and in your own backup)."),
        t("language", "language", "Daysum speaks English for now. Amounts in words like \"two thousand\", \"1.5 lakh\" or \"5k\" work too."),
        t("device", "device", "Daysum is an Android app for phones. Your backup lets you move to another Android phone any time."),
        t("sync", "sync", "Daysum keeps data on one phone and doesn't sync live between devices. Use Backup and Restore to move your data to another phone."),
        t("contact", "contact", "We'd love to hear from you — use the email on Daysum's Play Store page for help, ideas or bug reports."),
        t("rate", "rate & app", "Thank you! Search \"Daysum\" in the Play Store and tap the stars — it really helps."),
        t("update", "appUpdate", "Daysum updates through the Play Store. Your data stays when you update."),
        t("what_is", "app & help|data|what|about|purpose", "Daysum is your day in one place: tasks and reminders, a calendar, and a money diary (Daybook), with an assistant you can type or talk to."),
    )

    private val GENERIC = setOf(
        "add", "edit", "delete", "done", "task", "entry", "money", "app", "data", "location", "fail", "disable", "enable",
        "multiple", "voice", "assistant", "help", "what", "how", "use", "work", "not", "ask", "question", "about", "purpose",
        "pick", "choose", "change", "permission", "share",
    )

    fun bestTopic(text: String): Topic? {
        val found = concepts(text)
        if (found.isEmpty()) return null
        var best: Topic? = null
        var bestScore = 0
        for (topic in TOPICS) {
            if (topic.not.any { it in found }) continue
            if (!topic.needs.all { g -> g.any { it in found } }) continue
            // Specific ideas ("budget", "checklist") count more than general ones ("add", "task").
            var score = 0
            for (g in topic.needs) {
                score += if (g.any { it in found && it !in GENERIC }) 12 else 5
                score += g.count { it in found }
            }
            score += topic.boost.count { it in found } * 4
            if (score > bestScore) {
                best = topic
                bestScore = score
            }
        }
        return best
    }

    // ---- Kinds of sentences ----

    private val HOW_TO = Regex(
        "^(how (do|can|should|would|could|will) (i|we|you)|how to|how does|how is .* (work|calculated)|can i|could i|may i|is it possible|" +
            "is there (a|any|an)|are there|where (do|can|is|are|does|should)|why (is|does|did|do|am|are|was|is not|does not|did not|cannot|will not)|" +
            "what (does|do) .* mean|what happens|what is (daysum|a |an |the meaning)|explain|help( me)? (with|about|to)|tell me (about|how)|" +
            "i (cannot|could not|do not know how|am not able|am unable)|does (daysum|the app|it|this app)|do you (support|have|work|keep|store|save|sell|share|read)|" +
            "is (daysum|the app|this app|my data|my money data|it) |are my |will (i|my|daysum|it) |does daysum |" +
            "what (is|are) (?!my |i |me |left|the time|the date|today|it |that |\\d))",
    )
    /** "my salary how to add", "budget alert how it works" — the question part can come last. */
    private val HOW_TO_ANYWHERE = Regex("\\b(how to|how it works?|how does (it|this) work|how do i|how can i|how should i|is it possible|are there|is there|where (i|can i|do i) (can )?(see|find|get|add|change|set))\\b")
    private val PROBLEM = Regex(
        "\\b(not (working|ringing|coming|showing|detected|added|saving|saved|loading|opening|playing|speaking|responding|syncing|updating|correct|right)|" +
            "did not (work|ring|come|save|add|play)|stopped working|no sound|cannot hear|problem|issue|bug|error|crash|crashes|crashing|missing|disappeared|" +
            "showing double|showing twice|showing wrong|crashed|delay|delayed|lag|lagging|too slow|very slow|so slow|is slow|is late|are late|too long|takes long|failed|fails|failing|wrong|wrongly|kills|killed|stuck|freezes|frozen)\\b",
    )
    private val REQUEST = Regex("^(help|guide me|teach me|i need help|i want to know|show me how|info (on|about)|information (on|about)|tell me|play|sing|write|compose|draft|translate|define|google|search google|recommend|suggest)\\b")
    private val ASKS_ANYWHERE = Regex("\\b(what should i|what do i|should i|what is|what are|why|how|best|which is better)\\b")
    private val QUESTION_START = Regex("^(who|why|when|where|which|whose|what|how|is|are|was|were|does|do|did|should|would|could|will|can|shall|have|has)\\b")

    // ---- Small talk ----

    private fun smallTalk(t: String, now: LocalTime): Result? {
        fun r(kind: String, answer: String) = Result.SmallTalk(kind, answer)
        val partOfDay = when (now.hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Hi"
        }
        return when {
            Regex("^(hi+|hello+|hey+|hai|helo|yo|hola|namaste|namaskar|vanakkam|salam|assalamu alaikum|salaam|marhaba|ahlan|hey there|hi there|good (morning|afternoon|evening|day))( daysum| there| buddy| friend| assistant)?$").matches(t) ->
                r("greet", "$partOfDay! What can I do for you? You can add a task, log money, or ask about your spending.")
            Regex("^(how are you( doing)?( today)?|how r u|how are u|how is it going|how do you do|what is up|sup|wassup|whats up)$").matches(t) ->
                r("how_are_you", "I'm doing great, thanks for asking! Ready to help — want to add something or check your spending?")
            Regex("^((ok |okay )?(thanks|thank you|thank u|thankyou|thx|ty|thanks a lot|many thanks|cheers)( so much| a lot| daysum)?|nice|awesome|great|cool|perfect|super|good job|well done|you are (great|awesome|amazing|the best|smart|helpful|good))$").matches(t) ->
                r("thanks", "You're welcome! Anything else?")
            Regex("^(bye|goodbye|good bye|see you|see ya|good night|talk later|ok bye|okay bye|exit|quit|that is all|nothing|no thanks|no thank you)$").matches(t) ->
                r("bye", if (now.hour >= 20 || now.hour < 4) "Good night! Your tasks and money are safe with me." else "Bye for now! I'm here whenever you need me.")
            Regex("^(who are you|what are you|what is your name|your name|who is this|are you (a )?(robot|bot|human|ai|real|person|chatgpt|siri|alexa|google|gemini)|who (made|created|built|developed) (you|this app|the app|daysum|it))$").matches(t) ->
                r("who", "I'm the Daysum assistant — I live in this app and work offline. $CAN_DO")
            Regex("^(what can you do|what do you do|help|help me|what are your features|how can you help( me)?|what should i (say|ask)|what can i ask( you)?|what can i say|commands|show (me )?examples|examples|features)$").matches(t) ->
                r("help", CAN_DO + " You can also say several things at once: \"coffee 15 and taxi 30\".")
            Regex("^(i love you|love you|marry me|will you marry me|you are cute|i like you)$").matches(t) ->
                r("love", "That's sweet! I'm just an app, but I'll happily look after your tasks and money.")
            Regex("^(you are (stupid|dumb|useless|bad|annoying|wrong|slow)|you suck|idiot|stupid|useless|worst app)$").matches(t) ->
                r("insult", "Sorry I got that wrong. Tell me what you wanted in a few words — like \"coffee 15\" or \"call mom tomorrow 6pm\" — and I'll do it.")
            Regex("^(ok|okay|k|kk|yes|yeah|yep|yup|no|nope|fine|alright|sure|hmm+|hm+|oh|ah|test|testing|hello test)$").matches(t) ->
                r("ack", "Okay! Tell me a task, an expense, or a question whenever you're ready.")
            Regex("^(sorry|my bad|oops|sorry daysum)$").matches(t) -> r("sorry", "No problem at all!")
            Regex("^i am (coming|here|back|fine|good|ok|okay|tired|bored|busy|home|done|ready|on my way|free|awake|going)( now)?$").matches(t) ->
                r("status", "Got it! If you want me to remember something, say it with a time — like \u201cleave for office 8:30am\u201d.")
            Regex("^(add|create|new|make|log|set)( a| an| new)? (task|reminder|todo|to do|expense|income|entry)$").matches(t) ->
                r("incomplete", "Sure — what is it? Say it in one go, like \"call bank tomorrow 10am\" or \"lunch 32\".")
            Regex("^(tell me a joke|tell (me )?something funny|joke|make me laugh|say something funny)$").matches(t) ->
                r("joke", JOKES[(now.toSecondOfDay() / 7) % JOKES.size])
            else -> null
        }
    }

    private val JOKES = listOf(
        "Why did the wallet go to therapy? It had too many issues with spending.",
        "I told my budget a joke. It didn't laugh — it was too tight.",
        "My to-do list and I have an understanding: I add, it waits.",
        "Money talks. Mine just says goodbye.",
    )

    // ---- Things answered directly ----

    private fun direct(t: String, today: LocalDate, now: LocalTime): Result? {
        if (Regex("^(what is the time|what time is it( now)?|time now|current time|tell me the time|the time)$").matches(t)) {
            return Result.Direct("It's " + now.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)) + ".")
        }
        if (Regex("^(what is the date( today)?|what is today|what day is (it|today)( today)?|today date|today is date|what is today date|which day is today|date today|what date is it( today)?)$").matches(t)) {
            return Result.Direct("Today is " + today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)) + ".")
        }
        calc(t)?.let { return Result.Direct(it) }
        return null
    }

    /** "what is 25 times 4", "15% of 2400", "1200 / 3". */
    internal fun calc(t: String): String? {
        val q = t.removePrefix("what is ").removePrefix("calculate ").removePrefix("calc ").removePrefix("compute ").removePrefix("how much is ").trim()
        Regex("^(\\d+(?:\\.\\d+)?)\\s*(?:%|percent|per cent) of (\\d+(?:\\.\\d+)?)$").matchEntire(q)?.let { m ->
            val v = m.groupValues[1].toBigDecimal() * m.groupValues[2].toBigDecimal() / java.math.BigDecimal(100)
            return "${m.groupValues[1]}% of ${m.groupValues[2]} is ${fmt(v)}."
        }
        val m = Regex("^(-?\\d+(?:\\.\\d+)?)\\s*(\\+|plus|-|minus|\\*|x|times|into|multiplied by|/|divided by|by)\\s*(-?\\d+(?:\\.\\d+)?)$").matchEntire(q) ?: return null
        val a = m.groupValues[1].toBigDecimal()
        val b = m.groupValues[3].toBigDecimal()
        val v = when (m.groupValues[2]) {
            "+", "plus" -> a + b
            "-", "minus" -> a - b
            "*", "x", "times", "into", "multiplied by" -> a * b
            else -> if (b.signum() == 0) return "Dividing by zero isn't possible." else a.divide(b, 4, java.math.RoundingMode.HALF_UP)
        }
        return "That's ${fmt(v)}."
    }

    private fun fmt(v: java.math.BigDecimal): String {
        val s = v.setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros()
        return if (s.scale() <= 0) "%,d".format(Locale.ENGLISH, s.toBigInteger()) else s.toPlainString()
    }

    // ---- Looking for a task ----

    private fun findTask(t: String): Result? {
        val m = Regex(
            "^(when is|when was|when does|when do i have|what time is|at what time is|what date is|which date is|which day is|what day is|on which day is|" +
                "tell me when is|is there|do i have|have i got|did i add|did i set)( a| an| any| my| the)? (.+?)( today| tomorrow| this week| on \\w+)?$",
        ).matchEntire(t)
        val what = (m?.groupValues?.get(3) ?: birthdayQuery(t))?.trim() ?: return null
        if (what.isEmpty() || what in setOf("anything", "something", "time", "money", "budget", "balance", "it", "today", "tomorrow")) return null
        if (Regex("\\b(spend|spent|money|budget|balance|income|expense|expenses|task|tasks|plan|plans|todo)\\b").containsMatchIn(what)) return null
        return Result.FindTask(what.removePrefix("the ").removeSuffix(" coming").trim())
    }

    /** "darthi fresa birthday", "birthday of darthi", "darthi's anniversary date" → the name and occasion. */
    private fun birthdayQuery(t: String): String? {
        if (!Regex("\\b(birthday|bday|anniversary|wedding)\\b").containsMatchIn(t)) return null
        // "buy cake for mom's birthday tomorrow" is a task, not a question.
        if (Regex("\\d|\\b(today|tomorrow|tonight|next|this|buy|get|call|send|wish|book|order|plan|prepare|celebrate|gift|cake|party|remind|add|set|make)\\b").containsMatchIn(t)) return null
        return t.replace(Regex("\\b(when|what|which|is|was|the|date|day|of|tell|me|please|on|do|you|know|remind|find)\\b"), " ")
            .replace(Regex("\\s+"), " ").trim().ifEmpty { null }
    }

    // ---- Outside Daysum ----

    private class Off(val kind: String, val words: Regex, val answer: String)

    private val OFF = listOf(
        Off("weather", Regex("\\b(weather|temperature|forecast|rain|raining|humid|humidity|sunny|snow|hot today|cold today|climate)\\b"),
            "I can't check the weather — I work offline on your phone. Want a reminder instead? Say \"carry umbrella tomorrow 8am\"."),
        Off("news", Regex("\\b(news|headline|headlines|president|prime minister|election|elections|minister|politics|political|government|war|parliament)\\b"),
            "I don't follow the news — I'm here for your tasks and money. Try \"what are my tasks today?\"."),
        Off("sports", Regex("\\b(score|scores|match|matches|cricket|football|soccer|ipl|fifa|world cup|nba|tennis|who won)\\b"),
            "I can't check scores. But I can remind you about the match: \"watch match Sunday 7pm\"."),
        Off("health", Regex("\\b(symptom|symptoms|fever|headache|medicine dose|cure|disease|pregnant|diet plan|calories|blood pressure|diabetes|covid|pain)\\b"),
            "I can't give health advice — please check with a doctor or pharmacist. I can remind you to take medicine: \"medicine every day 9pm\"."),
        Off("finance_advice", Regex("\\b(invest|investing|investment advice|stock|stocks|share price|bitcoin|crypto|gold rate|gold price|exchange rate|mutual fund|should i buy|interest rate)\\b"),
            "I can't give investment advice or live prices. I can track what you spend and earn — try \"where did my money go this month?\"."),
        Off("media", Regex("\\b(play (a |some )?(music|song|songs|video|movie)|sing|movie|movies|netflix|youtube|spotify|song|songs)\\b"),
            "I can't play music or videos. I'm here for your tasks, reminders and money."),
        Off("maps", Regex("\\b(directions|direction to|how to go|how do i get to|nearest|near me|nearby|map|route|distance to|traffic)\\b"),
            "I can't give directions — try a maps app. I can remind you to leave on time: \"leave for airport 6pm\"."),
        Off("writing", Regex("\\b(write|compose|draft|generate) (a |an |me a |me an )?(poem|essay|story|letter|email|song|speech|code|program|caption)\\b|\\b(python|javascript|java code|sql query|html)\\b"),
            "Writing and coding aren't my thing — I'm Daysum's assistant for tasks and money. Want a reminder to do it? Say \"write the letter tomorrow 10am\"."),
        Off("knowledge", Regex("^(who (is|was|are|were|invented|discovered|wrote)|what is the (capital|population|meaning|definition)|define |meaning of |translate |how (tall|far|old|big|many people)|when (was|did) |which (country|city|is the (biggest|largest|tallest)))"),
            "That's a general-knowledge question, and I only know about Daysum and your own tasks and money (I work offline, without the internet). $CAN_DO"),
    )

    private fun offTopic(t: String): Result? = OFF.firstOrNull { it.words.containsMatchIn(t) }?.let { Result.OffTopic(it.kind, it.answer) }

    // ---- Nonsense ----

    private val KEYBOARD = Regex("asdf|sdfg|dfgh|fghj|ghjk|hjkl|qwer|wert|erty|rtyu|tyui|yuio|uiop|zxcv|xcvb|cvbn|vbnm|qwas|jkjk|lkjh")

    internal fun isGibberish(t: String): Boolean {
        if (t.any(Char::isDigit)) return false
        val words = t.split(' ').filter { it.length >= 3 && it.all(Char::isLetter) }
        if (words.isEmpty() || t.split(' ').size > words.size + 1) return false
        if (!words.all { it.all { c -> c in 'a'..'z' } }) return false // other scripts: don't judge
        val junk = words.count { w ->
            KEYBOARD.containsMatchIn(w) ||
                Regex("(.)\\1{3,}").containsMatchIn(w) ||
                (w.length >= 4 && w.none { it in "aeiouy" }) ||
                Regex("[bcdfghjklmnpqrstvwxz]{5,}").containsMatchIn(w)
        }
        return junk * 2 >= words.size + 1 || (words.size == 1 && junk == 1)
    }
}
