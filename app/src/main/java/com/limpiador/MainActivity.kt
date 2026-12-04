package com.limpiador

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var hasAccess by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        hasAccess = Environment.isExternalStorageManager()
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) { LimpiadorScreen(hasAccess) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hasAccess = Environment.isExternalStorageManager()
    }
}

@Composable
fun LimpiadorScreen(hasAccess: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var items by remember { mutableStateOf<List<Item>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var scanning by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(false) }
    var storage by remember { mutableStateOf(Cleaner.storage()) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }

    fun size(b: Long) = Formatter.formatFileSize(ctx, b)
    val (total, free) = storage
    val used = total - free
    val selectedItems = items.filter { it.path in selected }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 16.dp)) {
                Text("Limpiador", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("Usado: ${size(used)} de ${size(total)}  ·  Libre: ${size(free)}")
                LinearProgressIndicator(progress = { used.toFloat() / total.coerceAtLeast(1L) }, modifier = Modifier.fillMaxWidth())
                message?.let { Text(it, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium) }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!hasAccess) {
                    Text("Para buscar archivos basura necesito el permiso «Acceso a todos los archivos».")
                    Button(onClick = {
                        ctx.startActivity(
                            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                        )
                    }, modifier = Modifier.fillMaxWidth()) { Text("Conceder permiso") }
                } else {
                    Button(
                        enabled = !scanning,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                scanning = true; message = null
                                items = withContext(Dispatchers.IO) { Cleaner.scan() }
                                selected = items.filter { it.category.preseleccionada }.map { it.path }.toSet()
                                scanning = false; scanned = true
                            }
                        }
                    ) { Text(if (scanning) "Analizando…" else "Analizar almacenamiento") }
                    if (scanning) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        scope.launch {
                            val freed = withContext(Dispatchers.IO) { Cleaner.clearOwnCache(ctx) }
                            storage = Cleaner.storage()
                            message = "Caché propia borrada: ${size(freed)}"
                        }
                    }
                ) { Text("Borrar caché de Limpiador") }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { ctx.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) }
                ) { Text("Caché de otras apps (Ajustes del sistema)") }
                if (scanned && items.isEmpty()) Text("No encontré archivos para limpiar. ¡Todo en orden!")
            }
        }

        Category.values().forEach { cat ->
            val list = items.filter { it.category == cat }
            if (list.isNotEmpty()) {
                item(key = cat.name) {
                    Text(
                        "${cat.titulo} — ${size(list.sumOf { it.size })}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
                items(list, key = { it.path }) { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = item.path in selected,
                            onCheckedChange = { on -> selected = if (on) selected + item.path else selected - item.path }
                        )
                        Column(Modifier.weight(1f)) {
                            Text(item.file.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                item.file.parent.orEmpty().removePrefix("/storage/emulated/0"),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(size(item.size), modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }

        if (selectedItems.isNotEmpty()) {
            item {
                Button(
                    onClick = { confirm = true },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)
                ) { Text("Borrar ${selectedItems.size} archivos (${size(selectedItems.sumOf { it.size })})") }
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("¿Borrar archivos?") },
            text = { Text("Se eliminarán ${selectedItems.size} archivos de forma permanente. No se pueden recuperar.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    val toDelete = selectedItems
                    scope.launch {
                        val freed = withContext(Dispatchers.IO) { Cleaner.delete(toDelete) }
                        val gone = toDelete.map { it.path }.toSet()
                        items = items.filter { it.path !in gone || it.file.exists() }
                        selected = selected - gone
                        storage = Cleaner.storage()
                        message = "Liberaste ${size(freed)}"
                    }
                }) { Text("Borrar") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } }
        )
    }
}
