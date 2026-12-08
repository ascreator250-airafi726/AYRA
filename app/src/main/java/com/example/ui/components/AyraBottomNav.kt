package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.NavPillBg
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.OutlineGlow
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

enum class AyraTab(val route: String, val labelBn: String, val icon: ImageVector, val tag: String) {
    MESSAGE("message", "মেসেজ", Icons.Rounded.Email, "nav_message"),
    VOICE("voice", "ভয়েস", Icons.Rounded.GraphicEq, "nav_voice"),
    SETTINGS("settings", "সেটিং", Icons.Rounded.Settings, "nav_settings")
}

/**
 * Strictly three navigation buttons matching the reference layout:
 * 1. মেসেজ (Message)
 * 2. ভয়েস (Voice)
 * 3. সেটিং (Settings)
 */
@Composable
fun AyraBottomNavigationBar(
    currentTab: AyraTab,
    onSelectTab: (AyraTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AyraTab.entries.forEach { tab ->
            val selected = tab == currentTab
            val borderBrush = if (selected) {
                Brush.horizontalGradient(listOf(NeonPurple, NeonCyan))
            } else {
                Brush.horizontalGradient(listOf(OutlineGlow, OutlineGlow))
            }
            val iconTint = when {
                tab == AyraTab.VOICE && selected -> NeonCyan
                selected -> TextPrimary
                else -> TextSecondary.copy(alpha = 0.85f)
            }

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(64.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .clickable { onSelectTab(tab) }
                    .testTag(tab.tag),
                shape = RoundedCornerShape(32.dp),
                color = if (selected) NavPillBg.copy(alpha = 0.96f) else NavPillBg.copy(alpha = 0.72f),
                border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderBrush),
                shadowElevation = if (selected) 8.dp else 0.dp
            ) {
                Column(
                    modifier = Modifier
                        .background(
                            if (selected) {
                                Brush.verticalGradient(
                                    listOf(
                                        NeonPurple.copy(alpha = 0.14f),
                                        NeonCyan.copy(alpha = 0.08f)
                                    )
                                )
                            } else {
                                Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                            }
                        )
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.labelBn,
                        tint = iconTint,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = tab.labelBn,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) TextPrimary else TextSecondary.copy(alpha = 0.88f)
                    )
                }
            }
        }
    }
}
