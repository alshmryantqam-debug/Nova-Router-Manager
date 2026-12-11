package com.nova.mikrotik.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.mikrotik.MainViewModel
import com.nova.mikrotik.ui.theme.*

@Composable
fun DashboardScreen(vm: MainViewModel) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgLight)
            .verticalScroll(scrollState)
            .padding(16.dp)
    ) {
        // --- شبكة بينتو (الترتيب الدقيق) ---
        Row(
            modifier = Modifier.fillMaxWidth().height(320.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // العمود الأيمن
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // المعالج
                BentoCard(modifier = Modifier.weight(1.2f).fillMaxWidth(), gradient = CpuGrad) {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("المعالج", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("${vm.cpuLoad}%", color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Black)
                    }
                }
                // مدة التشغيل
                BentoCard(modifier = Modifier.weight(0.6f).fillMaxWidth(), gradient = UptimeGrad) {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("مدة التشغيل", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(vm.uptime, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                // الموديل
                BentoCard(modifier = Modifier.weight(0.6f).fillMaxWidth(), gradient = GreyGrad) {
                    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center) {
                        Text(vm.boardName, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text("ROS ${vm.version}", color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp)
                    }
                }
                // التخزين
                BentoCard(modifier = Modifier.weight(0.6f).fillMaxWidth(), gradient = GreyGrad) {
                    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center) {
                        Text("التخزين المستخدم", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(modifier = Modifier.fillMaxWidth().height(20.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.3f)).border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(10.dp))) {
                            Box(modifier = Modifier.fillMaxWidth(0.77f).fillMaxHeight().background(Brush.horizontalGradient(listOf(Color(0xFF60A5FA), Color(0xFF3B82F6)))).clip(RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                                Text("77%", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // العمود الأيسر
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // الفولت والحرارة
                Row(modifier = Modifier.weight(0.4f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BentoCard(modifier = Modifier.weight(1f).fillMaxHeight(), gradient = VoltGrad) {
                        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("الفولت", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text("غير", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Black)
                        }
                    }
                    BentoCard(modifier = Modifier.weight(1f).fillMaxHeight(), gradient = TempGrad) {
                        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("40", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
                            Text("مئوية", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                // السرعة
                BentoCard(modifier = Modifier.weight(1.2f).fillMaxWidth(), gradient = SpeedGrad) {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("سرعة النت", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(formatSpeed(vm.rxSpeed), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = null, tint = Color(0xFFFDE047), modifier = Modifier.size(16.dp))
                            Text(" ${formatSpeed(vm.txSpeed)}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                // الأزرار
                Row(modifier = Modifier.weight(0.4f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BentoCard(modifier = Modifier.weight(1f).fillMaxHeight(), gradient = SpeedGrad) {
                        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Settings, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                            Text("Bridge", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    BentoCard(modifier = Modifier.weight(1f).fillMaxHeight(), gradient = SpeedGrad) {
                        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Speed, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                            Text("قياس السرعة", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // شريط وقت الشبكة
        Box(modifier = Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(12.dp)).background(Brush.horizontalGradient(GreyGrad)), contentAlignment = Alignment.Center) {
            Text("وقت الشبكة: ${System.currentTimeMillis()}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(40.dp))

        // البحث عن المشاكل
        Box(modifier = Modifier.fillMaxWidth().height(150.dp), contentAlignment = Alignment.Center) {
            Box(modifier = Modifier.size(120.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF1E3A8A), Color(0xFF3B82F6)))).border(4.dp, Color.White, CircleShape))
            Text("البحث عن المشاكل", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
            Icon(Icons.Default.Search, contentDescription = null, tint = Color.Black, modifier = Modifier.size(48.dp).align(Alignment.Center).offset(x = 70.dp, y = 40.dp))
        }

        Spacer(modifier = Modifier.height(20.dp))

        // الشبكة السفلية
        Row(modifier = Modifier.fillMaxWidth().height(140.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(modifier = Modifier.weight(1f).fillMaxHeight(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFF3E8FF))) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(modifier = Modifier.size(50.dp).clip(CircleShape).background(Color(0xFF3B82F6)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("الأكتف", color = Color(0xFF1E293B), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text("24", color = Color(0xFF1E293B), fontSize = 16.sp, fontWeight = FontWeight.Black)
                }
            }
            Card(modifier = Modifier.weight(1f).fillMaxHeight(), shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(modifier = Modifier.size(50.dp).clip(CircleShape).background(Color(0xFF3B82F6)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Router, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("البرودباند", color = Color(0xFF1E293B), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text("190 من 294", color = Color(0xFF64748B), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(modifier = Modifier.height(100.dp))
    }
}

@Composable
fun BentoCard(modifier: Modifier, gradient: List<Color>, content: @Composable () -> Unit) {
    Box(modifier = modifier.clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(gradient))) {
        content()
    }
}

fun formatSpeed(bytes: Long): String {
    return when {
        bytes >= 1_000_000 -> String.format("%.1f Mbps", bytes / 1_000_000.0)
        bytes >= 1_000 -> String.format("%.0f Kbps", bytes / 1_000.0)
        else -> "$bytes bps"
    }
}
