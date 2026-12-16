package com.example.spesafacile.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.spesafacile.data.AppContainer
import com.example.spesafacile.data.SharedCandidate
import com.example.spesafacile.data.SharedImportMode
import com.example.spesafacile.util.*
import kotlinx.coroutines.*
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedListScreen(token: String, onOpen: (Int) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { AppContainer.repository(context) }
    var document by remember(token) { mutableStateOf<TransferDocument?>(null) }
    var candidate by remember(token) { mutableStateOf<SharedCandidate?>(null) }
    var error by remember(token) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(token) {
        try {
            val parsed = withContext(Dispatchers.Default) { TransferCodec.parseShare(token) }
            document = parsed
            candidate = repository.sharedCandidate(parsed, TransferCodec.digest(token))
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "Il link non è valido o contiene una lista troppo grande." }
    }
    fun save(mode: SharedImportMode) {
        val parsed = document ?: return
        scope.launch {
            busy = true
            try { onOpen(repository.importShared(parsed, TransferCodec.digest(token), mode).listId) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Impossibile salvare la lista. Riprova." }
            finally { busy = false }
        }
    }
    Scaffold(topBar = { TopAppBar(title = { Text("Una lista per te") }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { Text("Da un blocco all’altro.", style = MaterialTheme.typography.headlineMedium) }
            error?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
            document?.lists?.singleOrNull()?.let { list ->
                item { NotebookSheet { Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(list.name, style = MaterialTheme.typography.titleLarge)
                    if (!list.store.isNullOrBlank()) Text("🛒 Supermercato: ${list.store}", style = MaterialTheme.typography.titleMedium)
                    Text("${list.items.size} prodotti · quantità e spunte incluse")
                    list.items.take(12).forEach { item -> Text("${if (item.isChecked) "✓" else "○"} ${item.name} · ${ShoppingValues.quantity(item.quantity)} ${item.unit}") }
                    if (list.items.size > 12) Text("E altri ${list.items.size - 12} prodotti")
                } } }
                candidate?.let { found ->
                    if (found.alreadyImported) {
                        item { Text("Questa lista è già stata importata" +
                            if (found.importedAt > 0) " il ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(found.importedAt))}" else "" +
                            ". Nessuna modifica verrà fatta.") }
                        item { Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { found.listId?.let(onOpen) }) {
                            Text("Apri la lista già salvata")
                        } }
                    } else if (found.candidate != null) {
                        val diff = found.diff
                        item { Text("Hai già una lista collegata: «${found.candidate.name}»." +
                            if (diff != null) " Nuovo link: ${diff.added.size} aggiunti, ${diff.removed.size} tolti, ${diff.changed.size} modificati." else "") }
                        if (diff != null && (diff.added.isNotEmpty() || diff.removed.isNotEmpty())) item {
                            Text((diff.added.map { "+ $it" } + diff.removed.map { "− $it" }).joinToString("\n"))
                        }
                        item { Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { save(SharedImportMode.UPDATE_EXISTING) }) {
                            Text(if (busy) "Aggiornamento…" else "Aggiorna la lista esistente")
                        } }
                        item { OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { save(SharedImportMode.NEW_COPY) }) {
                            Text("Salva come nuova copia")
                        } }
                    } else {
                        item { Text("Salverai una copia sul tuo telefono. Se arriva un link aggiornato potrai aggiornare questa stessa lista.") }
                        item { Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { save(SharedImportMode.NEW_COPY) }) {
                            Text(if (busy) "Apertura…" else "Salva e apri la lista")
                        } }
                    }
                }
            }
            if (document == null && error == null) item { CircularProgressIndicator() }
            item { TextButton(onClick = onCancel, enabled = !busy) { Text("Torna alle mie liste") } }
        }
    }
}
