package com.example.edmotor.online

internal val OnlineRatingItem.ratingPromptKey: String get() = "$productId:$deliveredAtMillis"

internal fun pendingRatingPrompts(items: List<OnlineRatingItem>, postponed: List<String>): List<OnlineRatingItem> =
    items.filter { it.myRating == null && it.ratingPromptKey !in postponed }

internal fun List<OnlineRatingItem>.activeRatingPrompt(currentKey: String?, busy: Boolean): OnlineRatingItem? =
    firstOrNull { it.ratingPromptKey == currentKey } ?: firstOrNull().takeUnless { busy }
