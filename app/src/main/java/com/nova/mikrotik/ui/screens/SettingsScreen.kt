package com.nova.mikrotik.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.mikrotik.MainViewModel
import com.nova.mikrotik.RouterCfg
import com.nova.mikrotik.Store
import com.nova.mikrotik.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel, store: Store) {
    var routers by remember { mutableStateOf(store.loadRouters()) }
    var showAddSheet by remember { mutableStateOf(false) }
    val activeId = vm.activeRouter?.id

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgLight)
            .padding(16.dp)
    ) {
        Text("إدارة الراوترات", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(16.dp))

        if (routers.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("لا توجد راوترات مضافة. اضغط + للإضافة.", color = TextMuted)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(routers, key = { it.id }) { router ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = if (router.id == activeId) PrimaryLight else SurfaceWhite
                        ),
                        border = if (router.id == activeId) androidx.compose.foundation.BorderStroke(2.dp, PrimaryTeal) else null
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Router, contentDescription = null, tint = if (router.id == activeId) PrimaryTeal else TextMuted)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(router.name, fontWeight = FontWeight.Bold, fontSize = 16.sp) // إصلاح الخطأ هنا
                                Text(router.url, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                            }
                            if (router.id != activeId) {
                                TextButton(onClick = { vm.connectToRouter(router) }) {
                                    Text("اتصال", color = PrimaryTeal, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Icon(Icons.Default.CheckCircle, contentDescription = "متصل", tint = SuccessGreen)
                            }
                            IconButton(onClick = {
                                val newList = routers.filter { it.id != router.id }
                                store.saveRouters(newList)
                                routers = newList
                                if (router.id == activeId) {
                                    store.saveActiveRouterId(0)
                                }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "حذف", tint = DangerRed)
                            }
                        }
                    }
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
        FloatingActionButton(
            onClick = { showAddSheet = true },
            containerColor = PrimaryTeal,
            contentColor = Color.White,
            modifier = Modifier.padding(24.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = "إضافة راوتر")
        }
    }

    if (showAddSheet) {
        AddRouterSheet(
            onDismiss = { showAddSheet = false },
            onAdd = { name, url, user, pass ->
                val newRouter = RouterCfg(
                    id = System.currentTimeMillis(),
                    name = name,
                    url = if (url.startsWith("http")) url else "http://$url",
                    user = user,
                    pass = pass
                )
                val newList = routers + newRouter
                store.saveRouters(newList)
                routers = newList
                showAddSheet = false
                vm.connectToRouter(newRouter)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddRouterSheet(onDismiss: () -> Unit, onAdd: (String, String, String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("192.168.88.1") }
    var user by remember { mutableStateOf("admin") }
    var pass by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(24.dp).fillMaxWidth()) {
            Text("إضافة راوتر جديد", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(16.dp))
            
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("اسم الراوتر") }, modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("عنوان IP") }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(value = user, onValueChange = { user = it }, label = { Text("اسم المستخدم") }, modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = pass, onValueChange = { pass = it }, label = { Text("كلمة المرور") },
                modifier = Modifier.fillMaxWidth(), visualTransformation = PasswordVisualTransformation()
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = { if (name.isNotBlank() && url.isNotBlank()) onAdd(name, url, user, pass) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryTeal)
            ) {
                Text("حفظ واتصال", color = Color.White, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
