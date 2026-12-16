package com.example.spesafacile.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.spesafacile.ui.viewmodel.ListsViewModel
import com.example.spesafacile.util.UpdateChecker

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListsScreen(onListClick: (Int) -> Unit, viewModel: ListsViewModel = viewModel(), bottomBar: @Composable () -> Unit = {}, initialImportText: String = "") {
    val lists by viewModel.allLists.collectAsStateWithLifecycle()
    var createDialog by rememberSaveable { mutableStateOf(false) }
    var renameId by rememberSaveable { mutableStateOf<Int?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<Int?>(null) }
    var importDialog by rememberSaveable(initialImportText) { mutableStateOf(initialImportText.isNotBlank()) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.errors.collect { snackbar.showSnackbar(it) } }
    ListsHome(
        lists = lists,
        onListClick = onListClick,
        onCreate = { createDialog = true },
        onRename = { renameId = it },
        onDuplicate = { viewModel.duplicateList(it.asList()) },
        onDelete = { deleteId = it },
        onImportText = { importDialog = true },
        snackbar = snackbar,
        bottomBar = bottomBar
    )
    if (createDialog) ListNameDialog("Nuova lista", "", "", { createDialog = false }) { name, store ->
        viewModel.addList(name, store); createDialog = false
    }
    if (importDialog) ImportTextDialog(initialImportText, { importDialog = false }) { name, store, items ->
        viewModel.importText(name, store, items); importDialog = false
    }
    lists?.firstOrNull { it.id == renameId }?.let { summary ->
        ListNameDialog("Modifica lista", summary.name, summary.store.orEmpty(), { renameId = null }) { name, store ->
            viewModel.renameList(summary.asList(), name, store); renameId = null
        }
    }
    lists?.firstOrNull { it.id == deleteId }?.let { summary ->
        AlertDialog(onDismissRequest = { deleteId = null }, title = { Text("Eliminare ${summary.name}?") },
            text = { Text("La lista e i suoi ${summary.totalCount} prodotti verranno eliminati definitivamente.") },
            confirmButton = { TextButton(onClick = { viewModel.deleteList(summary.asList()); deleteId = null }) { Text("Elimina") } },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Annulla") } })
    }

}

@Composable
private fun ListNameDialog(title: String, initial: String, initialStore: String, dismiss: () -> Unit, confirm: (String, String?) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    var store by rememberSaveable { mutableStateOf(initialStore) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) },
        text = { androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(name, onValueChange = { name = it.take(500) }, label = { Text("Nome della lista") }, singleLine = true)
            OutlinedTextField(store, onValueChange = { store = it.take(120) }, label = { Text("Supermercato (facoltativo)") }, singleLine = true)
        } },
        confirmButton = { TextButton(onClick = { confirm(name.trim(), store.trim().takeIf { it.isNotBlank() }) }, enabled = name.isNotBlank()) { Text("Salva") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Annulla") } })
}

@Composable
private fun ImportTextDialog(initial: String, dismiss: () -> Unit,
    confirm: (String, String?, List<com.example.spesafacile.data.model.ShoppingItem>) -> Unit) {
    var name by rememberSaveable { mutableStateOf("Lista da WhatsApp") }
    var text by rememberSaveable { mutableStateOf(initial) }
    val items = remember(text) { com.example.spesafacile.util.SharedListTools.parseText(text) }
    val store = remember(text) { com.example.spesafacile.util.SharedListTools.storeFromText(text) }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Importa da testo") },
        text = { androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(name, { name = it.take(500) }, label = { Text("Nome lista") }, singleLine = true)
            OutlinedTextField(text, { text = it.take(20000) }, label = { Text("Incolla il messaggio") }, minLines = 5)
            Text("${items.size} prodotti riconosciuti" + (store?.let { " · Supermercato: $it" } ?: ""))
        } },
        confirmButton = { TextButton(onClick = { confirm(name.trim(), store, items) }, enabled = name.isNotBlank() && items.isNotEmpty()) { Text("Crea lista") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Annulla") } })
}
