package com.nova.mikrotik

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Router
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** النص الظاهر في شاشة الافتتاح (كما في التصميم). غيّره هنا فقط. */
const val SPLASH_TITLE = "استغفرالله"

private val BarBg = Color(0xFF0B0C11)

class MainActivity : ComponentActivity() {
    private val app: AppState by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NovaTheme { NovaApp(app) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NovaApp(app: AppState) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var picker by remember { mutableStateOf(false) }
    var splash by rememberSaveable { mutableStateOf(true) }
    val active = app.active

    LaunchedEffect(Unit) {
        delay(1000)
        splash = false
    }
    LaunchedEffect(app.goTo) {
        app.goTo?.let { tab = it; app.goTo = null }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            Row(Modifier.clickable { picker = true }, verticalAlignment = Alignment.CenterVertically) {
                                GoldLogo(38.dp)
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        active?.name ?: "Nova",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 17.sp,
                                        maxLines = 1
                                    )
                                    if (active != null) {
                                        Text(
                                            active.url.removePrefix("http://"),
                                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                                            color = NovaMuted,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        },
                        actions = {
                            val shape = RoundedCornerShape(14.dp)
                            Box(
                                Modifier
                                    .padding(horizontal = 10.dp)
                                    .size(42.dp)
                                    .clip(shape)
                                    .background(CardBrush, shape)
                                    .border(1.dp, GoldBorderBrush, shape)
                                    .clickable { picker = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Router, "الراوترات", tint = Gold2)
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = NovaBg,
                            titleContentColor = NovaText,
                            actionIconContentColor = Gold2
                        )
                    )
                    HorizontalDivider(color = Gold2.copy(alpha = 0.18f))
                }
            },
            bottomBar = {
                if (NovaTabs.size > 1) {
                    Column {
                        HorizontalDivider(color = Gold2.copy(alpha = 0.18f))
                        NavigationBar(containerColor = BarBg) {
                            NovaTabs.forEachIndexed { i, t ->
                                NavigationBarItem(
                                    selected = tab == i,
                                    onClick = { tab = i },
                                    icon = { Icon(t.icon, null) },
                                    label = { Text(t.title) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = NovaInk,
                                        selectedTextColor = Gold1,
                                        indicatorColor = Gold2,
                                        unselectedIconColor = NovaMuted,
                                        unselectedTextColor = NovaMuted
                                    )
                                )
                            }
                        }
                    }
                }
            }
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                if (active == null) EmptyRouters { app.openEditor(null) }
                else NovaTabs[tab.coerceIn(0, NovaTabs.lastIndex)].content(app)
            }
        }

        AnimatedVisibility(
            visible = splash,
            enter = EnterTransition.None,
            exit = fadeOut(tween(450))
        ) { Splash() }
    }

    if (picker) RouterPicker(app) { picker = false }
    if (app.editorOpen) {
        RouterDialog(initial = app.editing,
            onSave = { app.saveRouter(it); app.closeEditor() },
            onDelete = { app.editing?.let { e -> app.deleteRouter(e.id) }; app.closeEditor() },
            onDismiss = { app.closeEditor() })
    }
}

@Composable
private fun Splash() {
    val inf = rememberInfiniteTransition(label = "splash")
    val pulse by inf.animateFloat(
        initialValue = 1f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(1000), RepeatMode.Reverse),
        label = "pulse"
    )
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val progress by animateFloatAsState(if (go) 1f else 0f, tween(900), label = "progress")

    Box(
        Modifier.fillMaxSize().background(NovaBg),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            GoldLogo(88.dp, Modifier.graphicsLayer { scaleX = pulse; scaleY = pulse })
            Text(SPLASH_TITLE, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = NovaText)
            Box(
                Modifier
                    .width(120.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.1f))
            ) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(GoldBrush))
            }
        }
    }
}
