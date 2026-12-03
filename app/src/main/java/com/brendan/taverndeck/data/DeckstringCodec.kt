package com.brendan.taverndeck.data

import java.io.ByteArrayOutputStream
import java.util.Base64

data class DecodedDeckstring(
    val format: String,
    val heroDbfIds: List<Int>,
    val cards: List<Pair<Int, Int>> // (dbfId, count)
)

object DeckstringCodec {

    private val formatToName = mapOf(
        1 to "Wild",
        2 to "Standard",
        3 to "Classic",
        4 to "Twist"
    )

    private val nameToFormat = mapOf(
        "Wild" to 1,
        "Standard" to 2,
        "Classic" to 3,
        "Twist" to 4
    )

    fun extractCodeAndName(rawInput: String): Pair<String, String?> {
        val lines = rawInput.lines().map { it.trim() }.filter { it.isNotEmpty() }
        var name: String? = null
        var code = ""
        for (line in lines) {
            when {
                line.startsWith("###") -> name = line.removePrefix("###").trim()
                !line.startsWith("#") && line.length >= 16 -> code = line
            }
        }
        if (code.isEmpty() && lines.isNotEmpty()) code = lines.last()
        return code to name
    }

    fun decode(deckstring: String): DecodedDeckstring {
        val bytes = Base64.getDecoder().decode(deckstring.trim())
        var pos = 0

        fun readVarint(): Int {
            var shift = 0
            var result = 0
            while (pos < bytes.size) {
                val b = bytes[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F) shl shift)
                if ((b and 0x80) == 0) return result
                shift += 7
                require(shift <= 35) { "Varint overflow" }
            }
            throw IllegalArgumentException("Unexpected end of deckstring")
        }

        val reserved = readVarint()
        require(reserved == 0) { "Invalid deckstring header" }
        val version = readVarint()
        require(version == 1) { "Unsupported deckstring version: $version" }
        val formatId = readVarint()

        val heroCount = readVarint()
        val heroes = List(heroCount) { readVarint() }

        val cards = mutableListOf<Pair<Int, Int>>()
        for (count in listOf(1, 2)) {
            val n = readVarint()
            repeat(n) {
                cards.add(readVarint() to count)
            }
        }
        val nMulti = readVarint()
        repeat(nMulti) {
            val dbf = readVarint()
            val cnt = readVarint()
            cards.add(dbf to cnt)
        }

        return DecodedDeckstring(
            format = formatToName[formatId] ?: "Standard",
            heroDbfIds = heroes,
            cards = cards
        )
    }

    fun encode(format: String, classCode: String, cards: List<Pair<Int, Int>>): String {
        val out = ByteArrayOutputStream()

        fun writeVarint(value: Int) {
            var v = value
            while (v >= 0x80) {
                out.write((v and 0x7F) or 0x80)
                v = v ushr 7
            }
            out.write(v and 0x7F)
        }

        writeVarint(0) // reserved
        writeVarint(1) // version
        writeVarint(nameToFormat[format] ?: 2)

        val heroDbf = HsClass.fromCode(classCode).heroDbfId.takeIf { it > 0 } ?: HsClass.MA.heroDbfId
        writeVarint(1)
        writeVarint(heroDbf)

        val ones = cards.filter { it.second == 1 }.map { it.first }.sorted()
        val twos = cards.filter { it.second == 2 }.map { it.first }.sorted()
        val many = cards.filter { it.second > 2 }.sortedBy { it.first }

        writeVarint(ones.size)
        ones.forEach(::writeVarint)
        writeVarint(twos.size)
        twos.forEach(::writeVarint)
        writeVarint(many.size)
        many.forEach { (dbf, cnt) ->
            writeVarint(dbf)
            writeVarint(cnt)
        }

        return Base64.getEncoder().encodeToString(out.toByteArray())
    }

    fun hypergeometricDrawProb(copiesRemaining: Int, totalRemaining: Int, draws: Int): Double {
        if (totalRemaining <= 0 || copiesRemaining <= 0 || draws <= 0) return 0.0
        if (copiesRemaining >= totalRemaining || draws > totalRemaining - copiesRemaining) return 100.0
        var pMiss = 1.0
        for (i in 0 until draws) {
            pMiss *= (totalRemaining - copiesRemaining - i).toDouble() / (totalRemaining - i).toDouble()
        }
        return ((1.0 - pMiss) * 100.0).coerceIn(0.0, 100.0)
    }
}
