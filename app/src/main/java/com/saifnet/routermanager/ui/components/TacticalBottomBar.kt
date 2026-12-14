package com.saifnet.routermanager.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.saifnet.routermanager.ui.theme.TacticalColors

enum class MainNavTab(val title: String, val symbol: String) {
    DASHBOARD("الرئيسية", "⌂"),
    SUBSCRIBERS("المشتركون", "♙"),
    ALERTS("التنبيهات", "◉"),
    SETTINGS("الإعدادات", "⚙")
}

@Composable
fun TacticalFloatingBottomBar(
    selectedTab: MainNavTab,
    criticalAlertsCount: Int,
    onTabSelected: (MainNavTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        shape = RoundedCornerShape(22.dp),
        color = TacticalColors.Gunmetal,
        shadowElevation = 14.dp,
        tonalElevation = 4.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 7.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MainNavTab.values().forEach { tab ->
                val selected = selectedTab == tab
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(15.dp))
                        .clickable { onTabSelected(tab) }
                        .background(
                            if (selected) TacticalColors.CyanTelemetry.copy(alpha = 0.13f)
                            else Color.Transparent
                        )
                        .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box {
                        Text(
                            text = tab.symbol,
                            color = if (selected) TacticalColors.CyanTelemetry else TacticalColors.TextMuted,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (tab == MainNavTab.ALERTS && criticalAlertsCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(TacticalColors.CrimsonThreat)
                            )
                        }
                    }
                    Text(
                        text = tab.title,
                        color = if (selected) TacticalColors.TextHigh else TacticalColors.TextMuted,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(width = 15.dp, height = 2.dp)
                                .clip(CircleShape)
                                .background(TacticalColors.CyanTelemetry)
                        )
                    }
                }
            }
        }
    }
}
