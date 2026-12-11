package com.nova.mikrotik

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Router
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection

class MainActivity : ComponentActivity() {
    private val app: AppState by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NovaTheme { NovaApp(app) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NovaApp(app: AppState) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var picker by remember { mutableStateOf(false) }
    val active = app.active

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column(Modifier.clickable { picker = true }) {
                        Text(
                            active?.name ?: "Nova",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        if (active != null) {
                            Text(
                                active.url.removePrefix("http://"),
                                style = MaterialTheme.typography.labelSmall
                                    .copy(textDirection = TextDirection.Ltr),
                                color = Color.White.copy(alpha = 0.8f),
                                maxLines = 1
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { picker = true }) {
                        Icon(Icons.Default.Router, "الراوترات")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = NovaBlue,
                    titleContentColor = Color.White,
                    actionIconContentColor = Color.White
                )
            )
        },
        bottomBar = {
            // شريط التبويبات يظهر تلقائياً عند إضافة أكثر من شاشة في Tabs.kt
            if (NovaTabs.size > 1) {
                NavigationBar {
                    NovaTabs.forEachIndexed { i, t ->
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { tab = i },
                            icon = { Icon(t.icon, null) },
                            label = { Text(t.title) }
                        )
                    }
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (active == null) {
                EmptyRouters { app.openEditor(null) }
            } else {
                val t = NovaTabs[tab.coerceIn(0, NovaTabs.lastIndex)]
                t.content(app)
            }
        }
    }

    if (picker) {
        RouterPicker(app) { picker = false }
    }

    if (app.editorOpen) {
        RouterDialog(
            initial = app.editing,
            onSave = {
                app.saveRouter(it)
                app.closeEditor()
            },
            onDelete = {
                app.editing?.let { e -> app.deleteRouter(e.id) }
                app.closeEditor()
            },
            onDismiss = { app.closeEditor() }
        )
    }
}
