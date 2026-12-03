package com.brendan.taverndeck.data

import android.graphics.Rect
import com.google.mlkit.vision.text.Text
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class CardOcrMatcher(allCards: List<CardInfo>) {

    private val nonHeroCards: List<CardInfo> = allCards
        .filter { !it.isHero && it.name.length >= 3 }
        .distinctBy { normalize(it.name) }

    private val exactLookup: Map<String, CardInfo> =
        nonHeroCards.associateBy { normalize(it.name) }

    private val normalizedPairs: List<Pair<String, CardInfo>> =
        nonHeroCards.map { normalize(it.name) to it }

    /**
     * Parses ML Kit Text recognition output from a Hearthstone Collection screenshot.
     * Matches card title banners while ignoring UI chrome and card rules text,
     * and checks for a nearby "x2" badge below each card to infer copy count.
     */
    fun matchCollectionScreen(visionText: Text): List<OcrDetectedCard> {
        val lines = visionText.textBlocks.flatMap { it.lines }
        val twoCopyBoxes = lines
            .filter { isTwoCopyBadge(it.text) }
            .mapNotNull { it.boundingBox }

        val detected = LinkedHashMap<Int, OcrDetectedCard>()

        for (block in visionText.textBlocks) {
            // Try both individual lines and merged 2-line card titles (long Hearthstone names wrap)
            val candidates = mutableListOf<Pair<String, Rect?>>()
            for (line in block.lines) {
                candidates.add(line.text to line.boundingBox)
            }
            if (block.lines.size in 2..3) {
                val merged = block.lines.joinToString(" ") { it.text }
                candidates.add(merged to block.boundingBox)
            }

            for ((rawText, box) in candidates) {
                val norm = normalize(rawText)
                if (norm.length < 4 || norm.length > 36) continue
                if (isIgnoredUiPhrase(norm)) continue

                val match = findBestCard(norm) ?: continue
                val (card, confidence) = match
                if (confidence < 0.84f) continue

                val copies = if (card.rarity == 4) {
                    1
                } else if (hasNearbyTwoCopyBadge(box, twoCopyBoxes)) {
                    2
                } else {
                    1
                }

                val existing = detected[card.dbfId]
                if (existing == null || confidence > existing.confidence) {
                    detected[card.dbfId] = OcrDetectedCard(
                        dbfId = card.dbfId,
                        name = card.name,
                        cost = card.cost,
                        rarity = card.rarity,
                        cls = card.cls,
                        detectedCopies = copies,
                        confidence = confidence
                    )
                }
            }
        }
        return detected.values.toList()
    }

    private fun findBestCard(norm: String): Pair<CardInfo, Float>? {
        exactLookup[norm]?.let { return it to 1.0f }

        // Fuzzy match only within close length band for speed on mobile
        val maxDist = if (norm.length >= 10) 2 else 1
        var bestCard: CardInfo? = null
        var bestScore = 0f

        for ((targetNorm, card) in normalizedPairs) {
            if (abs(targetNorm.length - norm.length) > maxDist) continue
            val dist = levenshtein(norm, targetNorm, maxDist)
            if (dist <= maxDist) {
                val score = 1f - (dist.toFloat() / max(norm.length, targetNorm.length).toFloat())
                if (score > bestScore) {
                    bestScore = score
                    bestCard = card
                }
            }
        }
        return bestCard?.let { it to bestScore }
    }

    private fun hasNearbyTwoCopyBadge(cardBox: Rect?, twoBoxes: List<Rect>): Boolean {
        if (cardBox == null || twoBoxes.isEmpty()) return false
        val cx = cardBox.centerX()
        val cy = cardBox.bottom
        val maxHorizontal = max(120, cardBox.width())
        val maxVertical = max(240, cardBox.height() * 6)
        return twoBoxes.any { badge ->
            abs(badge.centerX() - cx) <= maxHorizontal &&
                badge.top >= cy &&
                (badge.top - cy) <= maxVertical
        }
    }

    private fun isTwoCopyBadge(text: String): Boolean {
        val clean = text.trim().lowercase().replace(" ", "")
        return clean == "x2" || clean == "×2" || clean == "x2+" || clean == "2x"
    }

    private fun isIgnoredUiPhrase(norm: String): Boolean = norm in setOf(
        "my collection", "crafting", "new deck", "standard cards", "wild cards",
        "all cards", "mana", "search", "done", "back", "filters", "page"
    )

    private fun normalize(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9 ]"), "").replace(Regex("\\s+"), " ").trim()

    private fun levenshtein(a: String, b: String, limit: Int): Int {
        val m = a.length
        val n = b.length
        if (abs(m - n) > limit) return limit + 1
        var prev = IntArray(n + 1) { it }
        var curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            var rowMin = curr[0]
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
                if (curr[j] < rowMin) rowMin = curr[j]
            }
            if (rowMin > limit) return limit + 1
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[n]
    }
}
