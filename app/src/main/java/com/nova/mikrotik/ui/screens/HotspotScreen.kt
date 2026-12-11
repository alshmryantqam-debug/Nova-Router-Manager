package com.nova.mikrotik.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.mikrotik.HotspotUser
import com.nova.mikrotik.HotspotViewModel
import com.nova.mikrotik.PrintHelper
import com.nova.mikrotik.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HotspotScreen(vm: HotspotViewModel, routerName: String) {
    val context = LocalContext.current
    val users by vm.users.collectAsState()
    val isLoading by vm.isLoading.collectAsState()
    val profiles by vm.profiles.collectAsState()
    
    var showAddSheet by remember { mutableStateOf(false) }
    var generatedCards by remember { mutableStateOf<List<HotspotUser>>(emptyList()) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgLight)
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("بطاقات الهوتسبوت (${users.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (generatedCards.isNotEmpty()) {
                    Button(onClick = { PrintHelper.printCards(context, routerName, generatedCards) }, colors = ButtonDefaults.buttonColors(containerColor = PrimaryTeal)) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("طباعة")
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = PrimaryTeal) }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 80.dp)) {
                    items(users, key = { it.id }) { user ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.ConfirmationNumber, contentDescription = null, tint = if (user.isUsed) WarningOrange else PrimaryTeal)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(user.name, fontWeight = FontWeight.Bold, fontSize = 18.sp) // إصلاح الخطأ هنا
                                    Text("الباقة: ${user.profile} • كلمة المرور: ${user.password}", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                }
                                Badge(containerColor = if (user.isUsed) WarningOrange.copy(alpha = 0.2f) else SuccessGreen.copy(alpha = 0.2f)) {
                                    Text(if (user.isUsed) "مستخدمة" else "جديدة", color = if (user.isUsed) WarningOrange else SuccessGreen, modifier = Modifier.padding(4.dp))
                                }
                                IconButton(onClick = { vm.deleteUser(user) }) { Icon(Icons.Default.Delete, contentDescription = null, tint = DangerRed) }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddSheet = true },
            modifier = Modifier.align(Alignment.BottomStart).padding(24.dp),
            containerColor = PrimaryTeal, contentColor = Color.White
        ) { Icon(Icons.Default.Add, contentDescription = "توليد بطاقات") }
    }

    if (showAddSheet) {
        GenerateCardsSheet(
            profiles = profiles,
            onDismiss = { showAddSheet = false },
            onGenerate = { count, length, profile ->
                vm.generateCards(count, length, profile) { cards ->
                    generatedCards = cards
                    showAddSheet = false
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenerateCardsSheet(profiles: List<String>, onDismiss: () -> Unit, onGenerate: (Int, Int, String) -> Unit) {
    var count by remember { mutableStateOf("10") }
    var length by remember { mutableStateOf("5") }
    var profile by remember { mutableStateOf(profiles.firstOrNull() ?: "default") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(24.dp).fillMaxWidth()) {
            Text("توليد بطاقات جديدة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = count, onValueChange = { count = it }, label = { Text("العدد") }, modifier = Modifier.weight(1f))
                OutlinedTextField(value = length, onValueChange = { length = it }, label = { Text("طول الرمز") }, modifier = Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text("الباقة (Profile):", fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                profiles.take(3).forEach { p -> FilterChip(selected = profile == p, onClick = { profile = p }, label = { Text(p) }) }
            }
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = { 
                    val c = count.toIntOrNull() ?: 10
                    val l = length.toIntOrNull() ?: 5
                    if (c in 1..100) onGenerate(c, l, profile) 
                },
                modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = PrimaryTeal)
            ) { Text("توليد", color = Color.White, fontWeight = FontWeight.Bold) }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
