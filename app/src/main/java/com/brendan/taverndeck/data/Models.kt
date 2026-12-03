package com.brendan.taverndeck.data

enum class CardVersion(val label: String) {
    NORMAL("Normal"),
    GOLDEN("Golden"),
    SIGNATURE("Signature"),
    DIAMOND("Diamond")
}

enum class HsClass(val code: String, val displayName: String, val heroDbfId: Int) {
    DK("DK", "Death Knight", 78065),
    DH("DH", "Demon Hunter", 56550),
    DR("DR", "Druid", 274),
    HU("HU", "Hunter", 31),
    MA("MA", "Mage", 637),
    PA("PA", "Paladin", 671),
    PR("PR", "Priest", 813),
    RO("RO", "Rogue", 930),
    SH("SH", "Shaman", 1066),
    WL("WL", "Warlock", 893),
    WR("WR", "Warrior", 7),
    NE("NE", "Neutral", 0);

    companion object {
        fun fromCode(code: String): HsClass = entries.firstOrNull { it.code == code } ?: NE
        val playable: List<HsClass> = entries.filter { it != NE }
    }
}

data class CardInfo(
    val dbfId: Int,
    val name: String,
    val cost: Int,
    val rarity: Int, // 0=Free, 1=Common, 2=Rare, 3=Epic, 4=Legendary
    val cls: String,
    val isHero: Boolean
) {
    val maxDeckCopies: Int get() = if (rarity == 4) 1 else 2
    val craftDust: Int get() = when (rarity) {
        1 -> 40
        2 -> 100
        3 -> 400
        4 -> 1600
        else -> 0
    }
}

data class CollectionEntry(
    val id: String,
    val cls: String,
    val cost: Int,
    val name: String,
    val copies: Int,
    val version: CardVersion = CardVersion.NORMAL,
    val isNew: Boolean = false,
    val rarity: Int = 1,
    val dbfId: Int = 0
)

data class SavedDeck(
    val id: String,
    val name: String,
    val cls: String,
    val format: String,
    val code: String
)

data class DeckCardState(
    val dbfId: Int,
    val name: String,
    val cost: Int,
    val rarity: Int,
    val cls: String,
    val total: Int,
    val remaining: Int
)

data class OcrDetectedCard(
    val dbfId: Int,
    val name: String,
    val cost: Int,
    val rarity: Int,
    val cls: String,
    val detectedCopies: Int,
    val confidence: Float,
    val timestampMs: Long = System.currentTimeMillis()
)
