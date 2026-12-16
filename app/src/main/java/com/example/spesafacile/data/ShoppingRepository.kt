package com.example.spesafacile.data

import androidx.room.withTransaction
import com.example.spesafacile.data.model.*
import java.util.Locale
import com.example.spesafacile.util.TransferDocument
import kotlinx.coroutines.flow.first
import java.util.UUID
import com.example.spesafacile.util.SharedListTools

class ShoppingRepository(
    private val db: AppDatabase,
    private val onChanged: suspend () -> Unit = {}
) {
    private val listDao = db.shoppingListDao()
    private val itemDao = db.shoppingItemDao()
    fun getAllLists() = listDao.getAllLists()
    fun getListSummaries() = listDao.getListSummaries()
    fun getListById(id: Int) = listDao.getListById(id)
    fun getItemsByList(id: Int) = itemDao.getItemsByList(id)
    fun getSuggestions() = itemDao.getSuggestions()

    private fun cleanList(list: ShoppingList): ShoppingList {
        require(list.name.isNotBlank() && list.name.trim().length <= 500)
        require((list.store?.trim()?.length ?: 0) <= 120)
        return list.copy(name = list.name.trim(), store = list.store?.trim()?.takeIf { it.isNotBlank() })
    }
    suspend fun insertList(list: ShoppingList): Long = listDao.insert(cleanList(list)).also { onChanged() }
    suspend fun updateList(list: ShoppingList) { listDao.update(cleanList(list)); onChanged() }
    suspend fun prepareShare(list: ShoppingList, store: String?): ShoppingList {
        val prepared = cleanList(list.copy(store = store, shareKey = list.shareKey ?: UUID.randomUUID().toString()))
        listDao.update(prepared); onChanged(); return prepared
    }
    suspend fun deleteList(list: ShoppingList) { listDao.delete(list); onChanged() }
    suspend fun saveItem(item: ShoppingItem) {
        require(item.name.isNotBlank() && item.name.trim().length <= 500 && item.unit.length <= 20)
        require(item.quantity.isFinite() && item.quantity > 0 && item.quantity <= 1_000_000)
        require(item.priceCents == null || item.priceCents in 0..100_000_000L)
        require(Category.entries.any { it.name == item.category })
        val clean = item.copy(name = item.name.trim(), unit = item.unit.trim())
        db.withTransaction {
            if (clean.id == 0) itemDao.insert(clean) else check(itemDao.updateDetails(
                clean.id, clean.listId, clean.name, clean.category, clean.quantity, clean.unit, clean.priceCents
            ) == 1) { "Prodotto non più disponibile" }
            val key = clean.name.lowercase(Locale.ROOT)
            val favorite = itemDao.getSuggestion(key)?.isFavorite ?: false
            itemDao.saveSuggestion(ProductSuggestion(key, clean.name, clean.category, clean.unit, isFavorite = favorite))
        }
        onChanged()
    }
    suspend fun setChecked(id: Int, checked: Boolean) { itemDao.setChecked(id, checked); onChanged() }
    suspend fun setQuantity(id: Int, quantity: Double) {
        require(quantity.isFinite() && quantity > 0 && quantity <= 1_000_000)
        itemDao.setQuantity(id, quantity)
        onChanged()
    }
    suspend fun deleteItem(item: ShoppingItem) { itemDao.delete(item); onChanged() }
    suspend fun restoreItem(item: ShoppingItem) { itemDao.restore(item); onChanged() }
    suspend fun deleteCheckedItems(id: Int) { itemDao.deleteCheckedItems(id); onChanged() }
    suspend fun duplicateList(source: ShoppingList): Long {
        val id = db.withTransaction {
            val copyName = source.name.take(492) + " (copia)"
            val newId = listDao.insert(ShoppingList(name = copyName, budgetCents = source.budgetCents, store = source.store)).toInt()
            itemDao.snapshot(source.id).forEach { item ->
                itemDao.insert(item.copy(id = 0, listId = newId, isChecked = false, createdAt = System.currentTimeMillis() + item.id))
            }
            newId.toLong()
        }
        onChanged()
        return id
    }

    suspend fun saveProduct(name: String, category: String, unit: String, favorite: Boolean = true) {
        require(name.isNotBlank() && name.length <= 200)
        require(Category.entries.any { it.name == category })
        val clean = name.trim()
        itemDao.saveSuggestion(ProductSuggestion(clean.lowercase(Locale.ROOT), clean, category, unit, isFavorite = favorite))
    }
    suspend fun setFavorite(key: String, favorite: Boolean) = itemDao.setFavorite(key, favorite)
    suspend fun setBudget(id: Int, cents: Long?) {
        require(cents == null || cents in 0..100_000_000L)
        listDao.setBudget(id, cents)
    }
    suspend fun exportBackup(): TransferDocument = db.withTransaction {
        TransferDocument(listDao.snapshot().map { list ->
            com.example.spesafacile.util.TransferList(list.name, list.budgetCents, itemDao.snapshot(list.id), store = list.store)
        }, itemDao.getSuggestions().first())
    }
    suspend fun importDocument(document: TransferDocument, digest: String? = null): List<Int> =
        listOf(importShared(document, digest, SharedImportMode.NEW_COPY).listId)

    suspend fun sharedCandidate(document: TransferDocument, digest: String): SharedCandidate {
        val incoming = document.lists.single()
        listDao.sharedImport(digest)?.let { return SharedCandidate(it.listId, alreadyImported = true, importedAt = it.importedAt) }
        val byKey = incoming.shareKey?.let { listDao.findByShareKey(it) }
        val candidate = byKey ?: listDao.findByName(incoming.name)
        return SharedCandidate(candidate?.id, candidate = candidate,
            diff = candidate?.let { SharedListTools.diff(itemDao.snapshot(it.id), incoming.items) })
    }

    suspend fun importShared(document: TransferDocument, digest: String?, mode: SharedImportMode): SharedImportResult {
        val result = db.withTransaction {
            if (digest != null) listDao.sharedImport(digest)?.let {
                return@withTransaction SharedImportResult(it.listId, alreadyImported = true)
            }
            val incoming = document.lists.singleOrNull()
            // Backup con più liste: comportamento storico, nuove copie.
            if (incoming == null || digest == null && document.lists.size != 1) {
                val names = listDao.snapshot().map { it.name }.toMutableSet()
                val ids = document.lists.map { list ->
                    var suffix = 1; var name = list.name
                    while (name in names) { val tail = " (importata $suffix)"; name = list.name.take(500 - tail.length) + tail; suffix++ }
                    names.add(name)
                    val id = listDao.insert(ShoppingList(name = name, budgetCents = list.budgetCents, store = list.store)).toInt()
                    list.items.forEachIndexed { index, item -> itemDao.insert(item.copy(id = 0, listId = id, createdAt = index.toLong())) }
                    id
                }
                saveProducts(document)
                return@withTransaction SharedImportResult(ids.first(), importedIds = ids)
            }
            val existing = incoming.shareKey?.let { listDao.findByShareKey(it) }
                ?: if (mode == SharedImportMode.UPDATE_EXISTING) listDao.findByName(incoming.name) else null
            val id: Int
            var updated = false
            if (mode == SharedImportMode.UPDATE_EXISTING && existing != null) {
                updated = true; id = existing.id
                val checked = itemDao.snapshot(id).filter { it.isChecked }.map { SharedListTools.key(it.name) }.toSet()
                listDao.update(existing.copy(name = incoming.name, budgetCents = incoming.budgetCents,
                    store = incoming.store, shareKey = incoming.shareKey ?: existing.shareKey))
                itemDao.deleteAll(id)
                incoming.items.forEachIndexed { index, item ->
                    itemDao.insert(item.copy(id = 0, listId = id, isChecked = item.isChecked || SharedListTools.key(item.name) in checked,
                        createdAt = index.toLong()))
                }
            } else {
                val names = listDao.snapshot().map { it.name }.toMutableSet()
                var suffix = 1; var name = incoming.name
                while (name in names) { val tail = " (importata $suffix)"; name = incoming.name.take(500 - tail.length) + tail; suffix++ }
                id = listDao.insert(ShoppingList(name = name, budgetCents = incoming.budgetCents,
                    store = incoming.store, shareKey = incoming.shareKey)).toInt()
                incoming.items.forEachIndexed { index, item -> itemDao.insert(item.copy(id = 0, listId = id, createdAt = index.toLong())) }
            }
            saveProducts(document)
            if (digest != null) listDao.saveSharedImport(SharedImport(digest, id, sourceKey = incoming.shareKey))
            SharedImportResult(id, updated = updated)
        }
        onChanged(); return result
    }

    private suspend fun saveProducts(document: TransferDocument) {
        document.products.forEach { product ->
            val existing = itemDao.getSuggestion(product.normalizedName)
            itemDao.saveSuggestion(product.copy(isFavorite = product.isFavorite || existing?.isFavorite == true))
        }
    }
}

enum class SharedImportMode { UPDATE_EXISTING, NEW_COPY }
data class SharedImportResult(val listId: Int, val alreadyImported: Boolean = false, val updated: Boolean = false, val importedIds: List<Int> = listOf(listId))
data class SharedCandidate(val listId: Int?, val alreadyImported: Boolean = false, val importedAt: Long = 0,
    val candidate: ShoppingList? = null, val diff: com.example.spesafacile.util.SharedListDiff? = null)
