package com.grmanager.ui.components

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.grmanager.diagnostics.LogLevel
import com.grmanager.diagnostics.SessionLogBuffer
import com.grmanager.ui.theme.GrAmber
import com.grmanager.ui.theme.GrBackground
import com.grmanager.ui.theme.GrSurface

@Composable
fun LogViewerDialog(onDismiss: () -> Unit) {
    val logs by SessionLogBuffer.logs.collectAsState()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            color = GrBackground,
            shape = MaterialTheme.shapes.large
        ) {
            Column(modifier = Modifier.fillMaxHeight()) {
                Text(
                    text = "Log diagnostico (${logs.size})",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(16.dp)
                )
                HorizontalDivider(color = GrSurface)

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(GrBackground)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (logs.isEmpty()) {
                        item {
                            Text(
                                text = "Nessun log registrato nella sessione corrente.",
                                color = Color(0xFF9CA3AF),
                                fontSize = 12.sp
                            )
                        }
                    } else {
                        items(logs) { entry ->
                            val color = when (entry.level) {
                                LogLevel.ERROR -> Color(0xFFF87171)
                                LogLevel.WARN -> GrAmber
                                LogLevel.INFO -> Color(0xFFD1D5DB)
                            }
                            Text(
                                text = "[${entry.timestamp}] [${entry.level.name}] [${entry.tag}] ${entry.message}",
                                color = color,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 14.sp
                            )
                        }
                    }
                }

                HorizontalDivider(color = GrSurface)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GrSurface)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            clipboard.setText(AnnotatedString(SessionLogBuffer.exportForAntigravity()))
                            Toast.makeText(context, "Log copiato per Antigravity", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Copia log")
                    }
                    OutlinedButton(onClick = { SessionLogBuffer.clear() }) {
                        Text("Svuota")
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Chiudi")
                    }
                }
            }
        }
    }
}
