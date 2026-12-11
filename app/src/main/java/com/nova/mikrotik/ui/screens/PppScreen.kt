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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.mikrotik.PppUser
import com.nova.mikrotik.PppViewModel
import com.nova.mikrotik.ui.theme.*

@Composable
fun PppScreen(vm: PppViewModel) {
    val users by vm.users.collectAsState()
    var searchQuery by remember { mutableStateOf("") }

    val filteredUsers = users.filter { 
        it.name.contains(searchQuery, ignoreCase = true) || it.comment.contains(searchQuery, ignoreCase = true) 
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgLight)
            .padding(20.dp)
    ) {
        Text("البرودباند", style = MaterialTheme.typography.headlineMedium, color = TextDark, fontWeight = FontWeight.Black)
        Spacer(modifier = Modifier.height(16.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("ابحث عن مشترك...", color = TextMuted) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextMuted) },
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = PrimaryTeal,
                unfocusedBorderColor = Color.Transparent,
                focusedContainerColor = SurfaceWhite,
                unfocusedContainerColor = SurfaceWhite,
                focusedTextColor = TextDark,
                unfocusedTextColor = TextDark
            )
        )

        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(filteredUsers, key = { it.id }) { user ->
                PppUserCard(user, vm)
            }
        }
    }
}

@Composable
fun PppUserCard(user: PppUser, vm: PppViewModel) {
    val isOnline = user.isOnline
    val statusColor = if (isOnline) SuccessGreen else DangerRed
    
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceWhite)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(6.dp)
                .height(40.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(statusColor)
        )
        Spacer(modifier = Modifier.width(16.dp))
        
        Column(modifier = Modifier.weight(1f)) {
            Text(user.name, color = TextDark, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(user.comment.ifBlank { "لا يوجد وصف" }, color = TextMuted, fontSize = 14.sp)
        }
        
        Column(horizontalAlignment = Alignment.End) {
            Text(user.profile, color = PrimaryTeal, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(if (isOnline) "متصل" else "غير متصل", color = statusColor, fontSize = 12.sp)
        }
        
        IconButton(onClick = { vm.toggleStatus(user) }) {
            Icon(
                if (user.isDisabled) Icons.Default.PlayArrow else Icons.Default.Pause,
                contentDescription = null,
                tint = TextMuted
            )
        }
    }
}
