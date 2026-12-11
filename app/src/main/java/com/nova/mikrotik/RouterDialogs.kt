package com.nova.mikrotik

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun RouterPicker(app: AppState, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("اختيار الراوتر") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (app.routers.isEmpty()) {
                    Text("لا توجد راوترات محفوظة.")
                } else {
                    app.routers.forEach { router ->
                        TextButton(
                            onClick = {
                                app.select(router.id)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (app.active?.id == router.id) "✓  ${router.name}" else router.name
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                app.openEditor(null)
                onDismiss()
            }) {
                Text("إضافة راوتر")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق") }
        }
    )
}

@Composable
fun RouterDialog(
    initial: RouterCfg?,
    onSave: (RouterCfg) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember(initial) { mutableStateOf(initial?.url.orEmpty()) }
    var user by remember(initial) { mutableStateOf(initial?.user ?: "admin") }
    var pass by remember(initial) { mutableStateOf(initial?.pass.orEmpty()) }
    var error by remember(initial) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "إضافة راوتر" else "تعديل الراوتر") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم الراوتر") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("العنوان، مثال http://192.168.88.1") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = user,
                    onValueChange = { user = it },
                    label = { Text("اسم المستخدم") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text("كلمة المرور") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let { Text(it) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val cleanName = name.trim()
                val cleanUrl = url.trim().trimEnd('/')
                val cleanUser = user.trim()
                if (cleanName.isEmpty() || cleanUrl.isEmpty() || cleanUser.isEmpty()) {
                    error = "أكمل اسم الراوتر والعنوان واسم المستخدم."
                } else {
                    val normalizedUrl = if (
                        cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")
                    ) cleanUrl else "http://$cleanUrl"
                    onSave(
                        RouterCfg(
                            id = initial?.id ?: System.currentTimeMillis(),
                            name = cleanName,
                            url = normalizedUrl,
                            user = cleanUser,
                            pass = pass
                        )
                    )
                }
            }) {
                Text("حفظ")
            }
        },
        dismissButton = {
            androidx.compose.foundation.layout.Row {
                if (initial != null) {
                    TextButton(onClick = onDelete) { Text("حذف") }
                }
                TextButton(onClick = onDismiss) { Text("إلغاء") }
            }
        }
    )
}
