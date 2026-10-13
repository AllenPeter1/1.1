package com.allenpeter.dailytracker.domain

import kotlin.random.Random

/** Encouragement shown above the task list (same tiers and lines as Daily Tracker V1). */
enum class MotivationTier { NONE, SOME, HALF, ALL }

object Motivation {

    fun tier(done: Int, total: Int): MotivationTier? = when {
        total <= 0 -> null
        done <= 0 -> MotivationTier.NONE
        done >= total -> MotivationTier.ALL
        done * 2 >= total -> MotivationTier.HALF
        else -> MotivationTier.SOME
    }

    private val messages = mapOf(
        MotivationTier.NONE to listOf("Let's knock these out.", "Ready when you are.", "One task at a time."),
        MotivationTier.SOME to listOf(
            "Nice, keep the momentum going.", "You're on a roll.", "Solid progress — keep at it.", "Look at you go.",
        ),
        MotivationTier.HALF to listOf("Halfway there — don't stop now.", "Right on track, keep pushing."),
        MotivationTier.ALL to listOf(
            "All done — brilliant work today.", "Every task cleared. Well done.", "Perfect run. Enjoy the win.",
        ),
    )

    fun message(tier: MotivationTier, random: Random = Random.Default): String = messages.getValue(tier).random(random)
}
