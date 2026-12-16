package com.example.spesafacile.util

import com.example.spesafacile.data.model.ShoppingItem
import java.text.Normalizer
import java.util.Locale

data class SharedListDiff(val added: List<String>, val removed: List<String>, val changed: List<String>)

object SharedListTools {
    fun key(name: String): String = Normalizer.normalize(name.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").replace(Regex("\\s+"), " ")

    fun diff(old: List<ShoppingItem>, incoming: List<ShoppingItem>): SharedListDiff {
        val oldBy = old.groupBy { key(it.name) }
        val newBy = incoming.groupBy { key(it.name) }
        val added = incoming.filter { key(it.name) !in oldBy }.map { it.name }
        val removed = old.filter { key(it.name) !in newBy }.map { it.name }
        val changed = incoming.filter { item ->
            val previous = oldBy[key(item.name)]?.firstOrNull()
            previous != null && (previous.quantity != item.quantity || previous.unit != item.unit || previous.category != item.category)
        }.map { it.name }
        return SharedListDiff(added, removed, changed)
    }

    /** Testo libero tipo WhatsApp: una riga o virgole, quantità iniziale/finale facoltativa. */
    fun parseText(text: String): List<ShoppingItem> {
        val clean = text.replace(Regex("https?://\\S+"), " ")
        val parts = clean.lines().flatMap { line ->
            val value = line.trim().trimStart('-', '•', '*', '☐', '□', '✓').trim()
            if (value.contains(',') && !value.contains(Regex("\\d,\\d"))) value.split(',') else listOf(value)
        }
        return parts.mapNotNull { raw ->
            var value = raw.trim().trimEnd('.', ';').trim()
            if (value.isBlank() || value.length > 500) return@mapNotNull null
            if (value.lowercase(Locale.ROOT).startsWith("supermercato:")) return@mapNotNull null
            var quantity = 1.0
            var unit = ""
            val end = Regex("^(.*?)\\s+(\\d+(?:[.,]\\d+)?)\\s*(kg|g|l|ml|pz|pezzi|confezioni?)?$", RegexOption.IGNORE_CASE).find(value)
            val start = Regex("^(\\d+(?:[.,]\\d+)?)\\s*(kg|g|l|ml|pz|pezzi|confezioni?)?\\s+(.+)$", RegexOption.IGNORE_CASE).find(value)
            when {
                end != null && end.groupValues[1].isNotBlank() -> {
                    value = end.groupValues[1].trim(); quantity = end.groupValues[2].replace(',', '.').toDouble(); unit = end.groupValues[3].lowercase(Locale.ROOT)
                }
                start != null -> {
                    quantity = start.groupValues[1].replace(',', '.').toDouble(); unit = start.groupValues[2].lowercase(Locale.ROOT); value = start.groupValues[3].trim()
                }
            }
            if (value.isBlank() || quantity <= 0 || quantity > 1_000_000) null
            else ShoppingItem(listId = 0, name = value.replaceFirstChar { it.titlecase(Locale.ROOT) }, quantity = quantity, unit = unit)
        }.take(1000)
    }

    fun storeFromText(text: String): String? = text.lines().firstNotNullOfOrNull { line ->
        val value = line.trim()
        if (value.lowercase(Locale.ROOT).startsWith("supermercato:")) value.substringAfter(':').trim().take(120).takeIf { it.isNotBlank() } else null
    }
}
