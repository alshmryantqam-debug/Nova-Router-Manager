package com.nova.mikrotik.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nova.mikrotik.MainViewModel

// ألوان مخصصة مستخلصة من الصورة
val CpuGrad = listOf(Color(0xFF3B82F6), Color(0xFF06B6D4))
val SpeedGrad = listOf(Color(0xFF06B6D4), Color(0xFF14B8A6))
val UptimeGrad = listOf(Color(0xFFA78BFA), Color(0xFFC084FC))
val VoltGrad = listOf(Color(0xFF84CC16), Color(0xFFA3E635))
val TempGrad = listOf(Color(0xFFF59E0B), Color(0xFFFB923C))
val GreyGrad = listOf(Color(0xFF9CA3AF), Color(0xFF6B7280))
val BlueBtnGrad = listOf(Color(0xFF38BDF8), Color(0xFF0EA5E9))

@Composable
fun DashboardScreen(vm: MainViewModel) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF3F4F6)) // خلفية رمادية فاتحة جداً
            .verticalScroll(scrollState)
            .padding(16.dp)
    ) {
        // --- البطاقة العلوية (شبكة بينتو) ---
        Row(
            modifier = Modifier.fillMaxWidth().height(320.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // العمود الأيمن (المعالج، التشغيل، الموديل، التخزين)
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // المعالج
                BentoCard(
                    modifier = Modifier.weight(1.2f).fillMaxWidth(),
                    gradient = CpuGrad
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("المعالج", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("${vm.cpuLoad}%", color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Black)
                    }
                }

                // مدة التشغيل
                BentoCard(
                    modifier = Modifier.weight(0.6f).fillMaxWidth(),
                    gradient = UptimeGrad
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("مدة التشغيل", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text("4 يوم و 14 ساعة", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }

                // الموديل
                BentoCard(
                    modifier = Modifier.weight(0.6f).fillMaxWidth(),
                    gradient = GreyGrad
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(12.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("CCR2116-12G-4S+", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text("ROS 7.24.5", color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp)
                    }
                }

                // التخزين
                BentoCard(
                    modifier = Modifier.weight(0.6f).fillMaxWidth(),
                    gradient = GreyGrad
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(12.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("التخزين 99 من 128 م", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(6.dp))
                        // شريط التقدم
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(20.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = 0.3f))
                                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.77f)
                                    .fillMaxHeight()
                                    .background(Brush.horizontalGradient(listOf(Color(0xFF60A5FA), Color(0xFF3B82F6))))
                                    .clip(RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("77%", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // العمود الأيسر (الفولت، الحرارة، السرعة، الأزرار)
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // الفولت والحرارة (جانباً إلى جنب)
                Row(
                    modifier = Modifier.weight(0.4f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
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
                BentoCard(
                    modifier = Modifier.weight(1.2f).fillMaxWidth(),
                    gradient = SpeedGrad
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("سرعة النت", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("3.3", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black)
                            Text(" م/ثا", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = null, tint = Color(0xFFFDE047), modifier = Modifier.size(16.dp))
                            Text(" 59.3 م/ثا", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // الأزرار السفلية (Bridge وقياس السرعة)
                Row(
                    modifier = Modifier.weight(0.4f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BentoCard(modifier = Modifier.weight(1f).fillMaxHeight(), gradient = SpeedGrad, isButton = true) {
                        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Settings, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                            Text("Bridge", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    BentoCard(modifier = Modifier.weight(1f).fillMaxHeight(), gradient = SpeedGrad, isButton = true) {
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
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.horizontalGradient(GreyGrad)),
            contentAlignment = Alignment.Center
        ) {
            Text("وقت الشبكة: 04:41:28 11-12-2026", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(modifier = Modifier.height(40.dp))

        // قسم البحث عن المشاكل
        Box(
            modifier = Modifier.fillMaxWidth().height(150.dp),
            contentAlignment = Alignment.Center
        ) {
            // الدائرة الزرقاء (خلفية)
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(0xFF1E3A8A), Color(0xFF3B82F6))))
                    .border(4.dp, Color.White, CircleShape)
            )
            // النص العريض
            Text(
                "البحث عن المشاكل",
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.shadow(10.dp, CircleShape)
            )
            // أيقونة البحث الكبيرة
            Icon(
                Icons.Default.Search,
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(48.dp).align(Alignment.Center).offset(x = 70.dp, y = 40.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // الشبكة السفلية (الهوتسبوت والبرودباند)
        Row(
            modifier = Modifier.fillMaxWidth().height(140.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // الأكتف
            Card(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFF3E8FF))
            ) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(modifier = Modifier.size(50.dp).clip(CircleShape).background(Color(0xFF3B82F6)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("الأكتف", color = Color(0xFF1E293B), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text("24", color = Color(0xFF1E293B), fontSize = 16.sp, fontWeight = FontWeight.Black)
                }
            }
            // البرودباند
            Card(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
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
        
        Spacer(modifier = Modifier.height(100.dp)) // مسافة لشريط التنقل
    }
}

@Composable
fun BentoCard(
    modifier: Modifier,
    gradient: List<Color>,
    isButton: Boolean = false,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(gradient))
    ) {
        content()
    }
}
