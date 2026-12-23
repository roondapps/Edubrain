package com.edubrain.mobile.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.edubrain.mobile.database.ProjectEntity
import com.edubrain.mobile.database.DispatcherTaskEntity
import com.edubrain.mobile.ui.viewmodel.ProjectsViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun formatTime(millis: Long): String =
    SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.forLanguageTag("id-ID")).format(Date(millis))

@Composable
fun ProjectsScreen(viewModel: ProjectsViewModel = viewModel()) {
    val projects by viewModel.projects.collectAsState()
    val taskHistory by viewModel.taskHistory.collectAsState()
    val errorMessage by viewModel.error.collectAsState()
    var pendingDelete by remember { mutableStateOf<ProjectEntity?>(null) }
    val list = projects

    when {
        list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Memuat...")
        }
        else -> Column(Modifier.fillMaxSize()) {
            errorMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item { Text("Riwayat Dispatcher", style = MaterialTheme.typography.titleLarge) }
                if (taskHistory.isEmpty()) {
                    item { Text("Belum ada pekerjaan Dispatcher.") }
                }
                items(taskHistory, key = { "task-${it.id}" }) { task ->
                    DispatcherHistoryCard(task)
                }
                item { Text("Projects", style = MaterialTheme.typography.titleLarge) }
                if (list.isEmpty()) {
                    item { Text("Belum ada proyek. Simpan ide pertama Anda dari menu Create.") }
                }
                items(list, key = { "project-${it.id}" }) { p ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.title, style = MaterialTheme.typography.titleMedium)
                                Text(p.description, style = MaterialTheme.typography.bodyMedium, maxLines = 4)
                                Text(
                                    formatTime(p.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            IconButton(onClick = { pendingDelete = p }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Hapus proyek")
                            }
                        }

                    }
                }
            }
        }

    }

    pendingDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Hapus proyek?") },
            text = { Text("\"${p.title}\" akan dihapus permanen.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(p.id)
                    pendingDelete = null
                }) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Batal") }
            },
        )
    }
}

@Composable
private fun DispatcherHistoryCard(task: DispatcherTaskEntity) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(task.title, style = MaterialTheme.typography.titleSmall)
            Text(
                "${task.status} · ${task.category} · ${task.priority}",
                style = MaterialTheme.typography.labelSmall,
            )
            task.output?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 4) }
            task.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (task.warnings.isNotBlank()) {
                Text(task.warnings, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
