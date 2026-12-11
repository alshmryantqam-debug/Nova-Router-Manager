package com.nova.mikrotik

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

class NovaTab(
    val title: String,
    val icon: ImageVector,
    val content: @Composable (AppState) -> Unit
)

// كل دفعة جديدة تضيف شاشتها هنا
val NovaTabs = listOf(
    NovaTab("لوحة التحكم", Icons.Default.Dashboard) { DashboardScreen(it) },
    NovaTab("البرودباند", Icons.Default.People) { BroadbandScreen(it) },
    NovaTab("الهوتسبوت", Icons.Default.Wifi) { HotspotScreen(it) }
)
