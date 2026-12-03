package com.brendan.taverndeck.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class CardRepository(private val context: Context) {

    val allCards: List<CardInfo>
    val cardsByDbfId: Map<Int, CardInfo>
    val ocrMatcher: CardOcrMatcher

    private val _collection = MutableStateFlow<List<CollectionEntry>>(emptyList())
    val collection: StateFlow<List<CollectionEntry>> = _collection.asStateFlow()

    private val _dust = MutableStateFlow(680)
    val dust: StateFlow<Int> = _dust.asStateFlow()

    private val _decks = MutableStateFlow<List<SavedDeck>>(emptyList())
    val decks: StateFlow<List<SavedDeck>> = _decks.asStateFlow()

    private val _activeDeckId = MutableStateFlow("")
    val activeDeckId: StateFlow<String> = _activeDeckId.asStateFlow()

    private val _liveTrackerCards = MutableStateFlow<List<DeckCardState>>(emptyList())
    val liveTrackerCards: StateFlow<List<DeckCardState>> = _liveTrackerCards.asStateFlow()

    private val _recentOcrScans = MutableStateFlow<List<OcrDetectedCard>>(emptyList())
    val recentOcrScans: StateFlow<List<OcrDetectedCard>> = _recentOcrScans.asStateFlow()

    private val undoStack = ArrayDeque<Pair<Int, Int>>() // (dbfId, delta)

    private val collectionFile = File(context.filesDir, "collection_state.json")
    private val decksFile = File(context.filesDir, "decks_state.json")

    init {
        allCards = loadCardsDbFromAssets()
        cardsByDbfId = allCards.associateBy { it.dbfId }
        ocrMatcher = CardOcrMatcher(allCards)
        loadCollection()
        loadDecks()
        selectActiveDeck(_decks.value.firstOrNull()?.id.orEmpty())
    }

    private fun loadCardsDbFromAssets(): List<CardInfo> {
        val raw = context.assets.open("cards_db.json").bufferedReader().use { it.readText() }
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            CardInfo(
                dbfId = o.getInt("dbfId"),
                name = o.getString("name"),
                cost = o.getInt("cost"),
                rarity = o.getInt("rarity"),
                cls = o.getString("cls"),
                isHero = o.optBoolean("hero", false)
            )
        }
    }

    private fun loadCollection() {
        val raw = if (collectionFile.exists()) {
            collectionFile.readText()
        } else {
            context.assets.open("initial_collection.json").bufferedReader().use { it.readText() }
        }
        val obj = JSONObject(raw)
        _dust.value = obj.optInt("dust", 680)
        val arr = obj.getJSONArray("cards")
        val list = mutableListOf<CollectionEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val verName = o.optString("version", "NORMAL")
            val ver = CardVersion.entries.firstOrNull { it.name == verName } ?: CardVersion.NORMAL
            list.add(
                CollectionEntry(
                    id = o.optString("id").ifEmpty { "c_$i" },
                    cls = o.getString("cls"),
                    cost = o.getInt("cost"),
                    name = o.getString("name"),
                    copies = o.getInt("copies"),
                    version = ver,
                    isNew = o.optBoolean("isNew", false),
                    rarity = o.optInt("rarity", 1),
                    dbfId = o.optInt("dbfId", 0)
                )
            )
        }
        _collection.value = list
    }

    private fun saveCollection() {
        val arr = JSONArray()
        for (c in _collection.value) {
            arr.put(JSONObject().apply {
                put("id", c.id)
                put("cls", c.cls)
                put("cost", c.cost)
                put("name", c.name)
                put("copies", c.copies)
                put("version", c.version.name)
                put("isNew", c.isNew)
                put("rarity", c.rarity)
                put("dbfId", c.dbfId)
            })
        }
        val root = JSONObject().apply {
            put("dust", _dust.value)
            put("cards", arr)
        }
        collectionFile.writeText(root.toString())
    }

    private fun loadDecks() {
        val raw = if (decksFile.exists()) {
            decksFile.readText()
        } else {
            context.assets.open("initial_decks.json").bufferedReader().use { it.readText() }
        }
        val arr = JSONArray(raw)
        val list = mutableListOf<SavedDeck>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                SavedDeck(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    cls = o.getString("cls"),
                    format = o.getString("format"),
                    code = o.getString("code")
                )
            )
        }
        _decks.value = list
    }

    private fun saveDecks() {
        val arr = JSONArray()
        for (d in _decks.value) {
            arr.put(JSONObject().apply {
                put("id", d.id)
                put("name", d.name)
                put("cls", d.cls)
                put("format", d.format)
                put("code", d.code)
            })
        }
        decksFile.writeText(arr.toString())
    }

    fun selectActiveDeck(deckId: String) {
        val deck = _decks.value.firstOrNull { it.id == deckId } ?: _decks.value.firstOrNull() ?: return
        _activeDeckId.value = deck.id
        undoStack.clear()
        val decoded = runCatching { DeckstringCodec.decode(deck.code) }.getOrNull()
        _liveTrackerCards.value = decoded?.cards?.map { (dbf, cnt) ->
            val info = cardsByDbfId[dbf]
            DeckCardState(
                dbfId = dbf,
                name = info?.name ?: "Card #$dbf",
                cost = info?.cost ?: 0,
                rarity = info?.rarity ?: 1,
                cls = info?.cls ?: "NE",
                total = cnt,
                remaining = cnt
            )
        }?.sortedWith(compareBy<DeckCardState> { it.cost }.thenBy { it.name }) ?: emptyList()
    }

    fun markCardDrawn(dbfId: Int) {
        val current = _liveTrackerCards.value.toMutableList()
        val idx = current.indexOfFirst { it.dbfId == dbfId && it.remaining > 0 }
        if (idx >= 0) {
            val c = current[idx]
            current[idx] = c.copy(remaining = c.remaining - 1)
            undoStack.addLast(dbfId to -1)
            _liveTrackerCards.value = current
        }
    }

    fun putCardBack(dbfId: Int) {
        val current = _liveTrackerCards.value.toMutableList()
        val idx = current.indexOfFirst { it.dbfId == dbfId && it.remaining < it.total }
        if (idx >= 0) {
            val c = current[idx]
            current[idx] = c.copy(remaining = c.remaining + 1)
            undoStack.addLast(dbfId to 1)
            _liveTrackerCards.value = current
        }
    }

    fun undoLastDraw() {
        val (dbfId, delta) = undoStack.removeLastOrNull() ?: return
        val current = _liveTrackerCards.value.toMutableList()
        val idx = current.indexOfFirst { it.dbfId == dbfId }
        if (idx >= 0) {
            val c = current[idx]
            val restored = (c.remaining - delta).coerceIn(0, c.total)
            current[idx] = c.copy(remaining = restored)
            _liveTrackerCards.value = current
        }
    }

    fun resetActiveDeck() = selectActiveDeck(_activeDeckId.value)

    /**
     * Merges newly OCR-detected cards from Hearthstone's Collection screen into the user's collection.
     * Adds missing cards or bumps copy counts (e.g. 1 -> 2 when x2 is seen) without ever deleting existing cards.
     */
    fun applyOcrDetections(detected: List<OcrDetectedCard>): Int {
        if (detected.isEmpty()) return 0
        val current = _collection.value.toMutableList()
        var changedCount = 0

        for (det in detected) {
            val idx = current.indexOfFirst {
                it.name.equals(det.name, ignoreCase = true) && it.version == CardVersion.NORMAL
            }
            if (idx >= 0) {
                val existing = current[idx]
                if (det.detectedCopies > existing.copies) {
                    current[idx] = existing.copy(copies = det.detectedCopies, isNew = true)
                    changedCount++
                }
            } else {
                current.add(
                    0,
                    CollectionEntry(
                        id = "ocr_${UUID.randomUUID()}",
                        cls = det.cls,
                        cost = det.cost,
                        name = det.name,
                        copies = det.detectedCopies,
                        version = CardVersion.NORMAL,
                        isNew = true,
                        rarity = det.rarity,
                        dbfId = det.dbfId
                    )
                )
                changedCount++
            }
        }

        val mergedRecent = (detected + _recentOcrScans.value)
            .distinctBy { it.dbfId }
            .take(40)
        _recentOcrScans.value = mergedRecent

        if (changedCount > 0) {
            _collection.value = current
            saveCollection()
        }
        return changedCount
    }

    fun updateCollectionCopies(entryId: String, delta: Int) {
        val updated = _collection.value.map { e ->
            if (e.id == entryId) {
                val cap = if (e.rarity == 4) 1 else 2
                e.copy(copies = (e.copies + delta).coerceIn(0, cap))
            } else e
        }
        _collection.value = updated
        saveCollection()
    }

    fun addOrIncrementCard(card: CardInfo, version: CardVersion = CardVersion.NORMAL) {
        val current = _collection.value.toMutableList()
        val idx = current.indexOfFirst {
            it.name.equals(card.name, ignoreCase = true) && it.version == version
        }
        if (idx >= 0) {
            val e = current[idx]
            current[idx] = e.copy(copies = (e.copies + 1).coerceAtMost(card.maxDeckCopies), isNew = true)
        } else {
            current.add(
                0,
                CollectionEntry(
                    id = "add_${UUID.randomUUID()}",
                    cls = card.cls,
                    cost = card.cost,
                    name = card.name,
                    copies = 1,
                    version = version,
                    isNew = true,
                    rarity = card.rarity,
                    dbfId = card.dbfId
                )
            )
        }
        _collection.value = current
        saveCollection()
    }

    fun ownedCopiesByName(): Map<String, Int> {
        val map = HashMap<String, Int>()
        for (e in _collection.value) {
            if (e.copies > 0) {
                val key = e.name.lowercase()
                map[key] = (map[key] ?: 0) + e.copies
            }
        }
        return map
    }

    fun checkDeckOwnership(code: String): Triple<Int, Int, Int> {
        val owned = ownedCopiesByName()
        var total = 0
        var haveTotal = 0
        var dustNeeded = 0
        val decoded = runCatching { DeckstringCodec.decode(code) }.getOrNull() ?: return Triple(0, 0, 0)
        for ((dbf, cnt) in decoded.cards) {
            total += cnt
            val info = cardsByDbfId[dbf]
            val have = owned[info?.name?.lowercase().orEmpty()] ?: 0
            val used = minOf(cnt, have)
            haveTotal += used
            if (used < cnt) {
                dustNeeded += (cnt - used) * (info?.craftDust ?: 40)
            }
        }
        return Triple(haveTotal, total, dustNeeded)
    }

    fun saveOrUpdateDeck(deckId: String?, name: String, cls: String, format: String, cards: List<Pair<Int, Int>>): SavedDeck {
        val code = DeckstringCodec.encode(format, cls, cards)
        val current = _decks.value.toMutableList()
        val saved = if (deckId != null) {
            val idx = current.indexOfFirst { it.id == deckId }
            val updated = SavedDeck(deckId, name, cls, format, code)
            if (idx >= 0) current[idx] = updated else current.add(0, updated)
            updated
        } else {
            val created = SavedDeck("deck_${System.currentTimeMillis()}", name, cls, format, code)
            current.add(0, created)
            created
        }
        _decks.value = current
        saveDecks()
        selectActiveDeck(saved.id)
        return saved
    }

    fun importDeckCode(rawInput: String, customName: String? = null): Result<SavedDeck> = runCatching {
        val (code, detectedName) = DeckstringCodec.extractCodeAndName(rawInput)
        val decoded = DeckstringCodec.decode(code)
        require(decoded.cards.isNotEmpty()) { "No cards found in deck code" }
        val heroCls = decoded.heroDbfIds.firstOrNull()?.let { cardsByDbfId[it]?.cls }
            ?: decoded.cards.firstNotNullOfOrNull { cardsByDbfId[it.first]?.cls?.takeIf { c -> c != "NE" } }
            ?: "MA"
        val deckName = customName?.takeIf { it.isNotBlank() }
            ?: detectedName
            ?: "${HsClass.fromCode(heroCls).displayName} (${decoded.format})"
        val created = SavedDeck("deck_${System.currentTimeMillis()}", deckName, heroCls, decoded.format, code)
        _decks.value = listOf(created) + _decks.value
        saveDecks()
        selectActiveDeck(created.id)
        created
    }

    fun exportCollectionCsv(): String {
        val sb = StringBuilder("Class,Cost,Card,Copies,Version,New\n")
        for (e in _collection.value) {
            if (e.copies <= 0) continue
            val clsName = HsClass.fromCode(e.cls).displayName
            val ver = if (e.version == CardVersion.NORMAL) "" else e.version.label
            val newFlag = if (e.isNew) "New" else ""
            val safeName = if (e.name.any { it in ",\"\r\n" }) {
                "\"${e.name.replace("\"", "\"\"")}\""
            } else {
                e.name
            }
            sb.appendLine("$clsName,${e.cost},$safeName,${e.copies},$ver,$newFlag")
        }
        return sb.toString()
    }
}
