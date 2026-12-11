package com.nova.mikrotik

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nova.mikrotik.ui.screens.*
import com.nova.mikrotik.ui.theme.NovaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store(applicationContext)
        
        val mainVm: MainViewModel = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return MainViewModel(store) as T
            }
        })[MainViewModel::class.java]

        mainVm.initApp()

        setContent {
            NovaTheme {
                MainApp(mainVm, store)
            }
        }
    }
}

@Composable
fun MainApp(vm: MainViewModel, store: Store) {
    var currentScreen by remember { mutableStateOf("home") }
    val api = vm.api
    val pppVm: PppViewModel? = api?.let { viewModel(key = "ppp_${vm.activeRouter?.id}") { PppViewModel(it) } }
    val hotspotVm: HotspotViewModel? = api?.let { viewModel(key = "hot_${vm.activeRouter?.id}") { HotspotViewModel(it) } }

    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavItem("home", "الرئيسية", Icons.Default.Home, currentScreen) { currentScreen = it }
                NavItem("ppp", "برودباند", Icons.Default.People, currentScreen) { currentScreen = it }
                NavItem("hotspot", "هوتسبوت", Icons.Default.Wifi, currentScreen) { currentScreen = it }
                NavItem("settings", "إعدادات", Icons.Default.Settings, currentScreen) { currentScreen = it }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            if (api == null && currentScreen != "settings") {
                EmptyRouterScreen { currentScreen = "settings" }
            } else {
                when (currentScreen) {
                    "home" -> DashboardScreen(vm)
                    "ppp" -> pppVm?.let { PppScreen(it) }
                    "hotspot" -> hotspotVm?.let { HotspotScreen(it, vm.activeRouter?.name ?: "WiFi") }
                    "settings" -> SettingsScreen(vm, store)
                }
            }
        }
    }
}

@Composable
fun NavItem(route: String, label: String, icon: ImageVector, currentRoute: String, onClick: (String) -> Unit) {
    NavigationBarItem(
        selected = currentRoute == route,
        onClick = { onClick(route) },
        icon = { Icon(icon, contentDescription = label) },
        label = { Text(label) }
    )
}

@Composable
fun EmptyRouterScreen(onGoToSettings: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.Router, contentDescription = null, modifier = Modifier.size(80.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.height(16.dp))
        Text("لا يوجد راوتر متصل", style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onGoToSettings) {
            Text("إضافة راوتر")
        }
    }
}
