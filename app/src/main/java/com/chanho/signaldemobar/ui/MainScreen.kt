package com.chanho.signaldemobar.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.SignalCellular4Bar
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chanho.signaldemobar.engine.SystemReadyStatus
import com.chanho.signaldemobar.model.AutoRange
import com.chanho.signaldemobar.model.AutoSpeed
import com.chanho.signaldemobar.model.IconTint
import com.chanho.signaldemobar.model.NetworkType
import com.chanho.signaldemobar.model.SignalConfig
import com.chanho.signaldemobar.model.SignalMode
import com.chanho.signaldemobar.model.SignalPrefs
import com.chanho.signaldemobar.overlay.StatusBarOverlayService
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun MainScreen(
    systemStatus: SystemReadyStatus,
    onRefreshStatus: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var config by remember { mutableStateOf(SignalPrefs.load(context)) }
    var showAdjust by remember { mutableStateOf(false) }

    fun toast(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    fun update(newConfig: SignalConfig) {
        config = newConfig
        SignalPrefs.save(context, newConfig)
        StatusBarOverlayService.requestRefresh(context)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "신호바 설정",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "5G · LTE 상단바 신호 표시",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (config.isActive) Color(0xFF065F46) else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (config.isActive) "켜짐" else "꺼짐",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (config.isActive) Color(0xFF34D399) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Realistic Status Bar Preview
            PreviewCard(config = config)

            // Big Master Toggle
            if (config.isActive) {
                OutlinedButton(
                    onClick = {
                        update(config.copy(isActive = false))
                        toast("상단바 신호 표시를 껐습니다.")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("상단바 신호 끄기", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = {
                        if (!systemStatus.isAccessibilityEnabled) {
                            toast("접근성에서 '신호바 설정'을 먼저 켜주세요.")
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        } else {
                            update(config.copy(isActive = true))
                            toast("상단바 신호 표시를 켰습니다.")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Rounded.SignalCellular4Bar, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("상단바 신호 켜기", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Network Type: 5G / LTE only
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("네트워크", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        NetworkType.entries.forEach { type ->
                            val selected = config.networkType == type
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .border(
                                        width = if (selected) 1.5.dp else 0.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable { update(config.copy(networkType = type)) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = type.label,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Signal Strength: Fixed / Auto Fluctuation
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("신호 세기", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SignalMode.entries.forEach { mode ->
                            val selected = config.signalMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.secondaryContainer
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .border(
                                        width = if (selected) 1.5.dp else 0.dp,
                                        color = if (selected) MaterialTheme.colorScheme.secondary else Color.Transparent,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { update(config.copy(signalMode = mode)) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.label,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (config.signalMode == SignalMode.FIXED) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            (1..4).forEach { level ->
                                val selected = config.fixedLevel == level
                                FilterChip(
                                    selected = selected,
                                    onClick = { update(config.copy(fixedLevel = level)) },
                                    label = {
                                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                            Text("${level}칸", fontWeight = FontWeight.SemiBold)
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "변동 범위",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AutoRange.entries.forEach { range ->
                                    FilterChip(
                                        selected = config.autoRange == range,
                                        onClick = { update(config.copy(autoRange = range)) },
                                        label = {
                                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                Text(range.label, fontSize = 13.sp)
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            Text(
                                "변동 속도",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AutoSpeed.entries.forEach { speed ->
                                    FilterChip(
                                        selected = config.autoSpeed == speed,
                                        onClick = { update(config.copy(autoSpeed = speed)) },
                                        label = {
                                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                                Text(speed.label, fontSize = 13.sp)
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Collapsible Position & Tint Adjustment
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAdjust = !showAdjust },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Text("위치 · 색상 미세 조정", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        Icon(
                            if (showAdjust) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null
                        )
                    }

                    AnimatedVisibility(visible = showAdjust) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                IconTint.entries.forEach { tint ->
                                    FilterChip(
                                        selected = config.iconTint == tint,
                                        onClick = { update(config.copy(iconTint = tint)) },
                                        label = { Text(tint.label, fontSize = 12.sp) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            Column {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("가로 미세 조정 (와이파이/무음 자동 연동)", style = MaterialTheme.typography.bodySmall)
                                    Text("${config.offsetRightDp}dp", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                }
                                Slider(
                                    value = config.offsetRightDp.toFloat(),
                                    onValueChange = {
                                        val v = it.roundToInt()
                                        if (v != config.offsetRightDp) update(config.copy(offsetRightDp = v))
                                    },
                                    valueRange = -30f..40f
                                )
                            }

                            Column {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("세로 위치 미세 조정", style = MaterialTheme.typography.bodySmall)
                                    Text("${config.offsetTopPx}px", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                }
                                Slider(
                                    value = config.offsetTopPx.toFloat(),
                                    onValueChange = {
                                        val v = it.roundToInt()
                                        if (v != config.offsetTopPx) update(config.copy(offsetTopPx = v))
                                    },
                                    valueRange = -12f..20f
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text("원래 🚫 신호 아이콘 자동 숨김", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "켜지면 시스템의 유심없음 표시를 숨깁니다",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = config.hideOriginalMobileIcon,
                                    onCheckedChange = { update(config.copy(hideOriginalMobileIcon = it)) }
                                )
                            }
                        }
                    }
                }
            }

            // Compact System Persistence Status
            StatusFooterCard(
                status = systemStatus,
                onOpenAccessibility = {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                },
                onOpenBattery = {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    context.startActivity(intent)
                },
                onRefresh = onRefreshStatus
            )
        }
    }
}

@Composable
private fun PreviewCard(config: SignalConfig) {
    val isLight = config.iconTint == IconTint.DARK
    val barBg = if (isLight) Color(0xFFF1F5F9) else Color(0xFF0F172A)
    val fg = Color(config.iconTint.color)
    val dim = Color(config.iconTint.dimColor)
    val previewLevel = if (config.signalMode == SignalMode.FIXED) config.fixedLevel else config.autoRange.maxLevel

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("상단바 미리보기", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (config.signalMode == SignalMode.AUTO) "${config.networkType.label} · 자동 (${config.autoRange.label})"
                    else "${config.networkType.label} · ${config.fixedLevel}칸 고정",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(barBg)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("12:38", color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OneUiSignalPreviewIcon(
                        networkType = config.networkType,
                        level = previewLevel,
                        fg = fg,
                        dim = dim
                    )
                    Icon(Icons.Rounded.Wifi, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("85%", color = fg, fontSize = 12.sp)
                        Icon(Icons.Rounded.BatteryFull, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun OneUiSignalPreviewIcon(
    networkType: NetworkType,
    level: Int,
    fg: Color,
    dim: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = networkType.label,
                color = fg,
                fontSize = 8.sp,
                lineHeight = 8.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Canvas(modifier = Modifier.size(width = 11.dp, height = 5.dp)) {
                val upPath = Path().apply {
                    moveTo(size.width * 0.25f, 0f)
                    lineTo(0f, size.height)
                    lineTo(size.width * 0.5f, size.height)
                    close()
                }
                val downPath = Path().apply {
                    moveTo(size.width * 0.55f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width * 0.775f, size.height)
                    close()
                }
                drawPath(upPath, color = fg)
                drawPath(downPath, color = dim)
            }
        }
        Canvas(modifier = Modifier.size(width = 15.dp, height = 13.dp)) {
            val fractions = floatArrayOf(0.32f, 0.54f, 0.76f, 1.0f)
            val barW = size.width * 0.17f
            val gap = (size.width - barW * 4f) / 3f
            val radius = CornerRadius(barW * 0.5f, barW * 0.5f)
            for (i in 0 until 4) {
                val bh = size.height * fractions[i]
                val x = i * (barW + gap)
                drawRoundRect(
                    color = if (i < level) fg else dim,
                    topLeft = Offset(x, size.height - bh),
                    size = Size(barW, bh),
                    cornerRadius = radius
                )
            }
        }
    }
}

@Composable
private fun StatusFooterCard(
    status: SystemReadyStatus,
    onOpenAccessibility: () -> Unit,
    onOpenBattery: () -> Unit,
    onRefresh: () -> Unit
) {
    val allGood = status.isAccessibilityEnabled && status.hasWriteSecureSettings && status.isBatteryUnrestricted
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (allGood) Color(0xFF064E3B).copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        ),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onRefresh() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (allGood) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = if (allGood) Color(0xFF34D399) else Color(0xFFFBBF24),
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (allGood) "안 꺼지도록 모든 권한 준비 완료" else "일부 유지 권한 확인 필요",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = "접근성: ${if (status.isAccessibilityEnabled) "켜짐" else "꺼짐"} · " +
                    "🚫 숨김 권한: ${if (status.hasWriteSecureSettings) "허용" else "필요"} · " +
                    "배터리 제외: ${if (status.isBatteryUnrestricted) "적용" else "미적용"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!status.isAccessibilityEnabled || !status.isBatteryUnrestricted) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!status.isAccessibilityEnabled) {
                        OutlinedButton(onClick = onOpenAccessibility, shape = RoundedCornerShape(10.dp)) {
                            Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("접근성 켜기", fontSize = 12.sp)
                        }
                    }
                    if (!status.isBatteryUnrestricted) {
                        OutlinedButton(onClick = onOpenBattery, shape = RoundedCornerShape(10.dp)) {
                            Text("배터리 제한 해제", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
