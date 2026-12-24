package com.rushikesh.eva.ui

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rushikesh.eva.phone.EvaAccessibilityService
import com.rushikesh.eva.phone.EvaKillSwitchOverlay
import com.rushikesh.eva.phone.EvaNotificationListener
import com.rushikesh.eva.phone.PhoneRelayService

@Composable
fun PhoneControlDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val relayState by PhoneRelayService.state.collectAsState()
    val accRunning by EvaAccessibilityService.isRunning.collectAsState()
    var bridgeEnabled by remember { mutableStateOf(PhoneRelayService.isBridgeEnabled(ctx)) }
    var refreshTick by remember { mutableIntStateOf(0) }

    val notifGranted = remember(refreshTick) { EvaNotificationListener.isEnabled(ctx) }
    val overlayGranted = remember(refreshTick) { EvaKillSwitchOverlay.canDraw(ctx) }
    val dndGranted = remember(refreshTick) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.isNotificationPolicyAccessGranted
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(EvaColors.EvaBg)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.PhoneAndroid, null, tint = EvaColors.EvaPrimary)
                    Text("Phone Control & Safety", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                Row {
                    IconButton(onClick = { refreshTick++ }) { Icon(Icons.Rounded.Refresh, "Refresh", tint = EvaColors.TextSecondary) }
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close", tint = EvaColors.TextPrimary) }
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(start = 14.dp, top = 8.dp, end = 14.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = EvaColors.EvaSurface,
                        modifier = Modifier.fillMaxWidth().border(1.dp, EvaColors.BorderSubtle, RoundedCornerShape(16.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    val dot = when {
                                        !relayState.running -> EvaColors.TextMuted
                                        relayState.connected -> EvaColors.Success
                                        else -> EvaColors.Danger
                                    }
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text("Eva Phone Bridge", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                                        Text(
                                            text = when {
                                                !relayState.running -> "Stopped"
                                                relayState.connected -> "Connected to VPS • Ready"
                                                else -> "Connecting to VPS..."
                                            },
                                            color = EvaColors.TextMuted,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                                Switch(
                                    checked = bridgeEnabled,
                                    onCheckedChange = { on ->
                                        bridgeEnabled = on
                                        PhoneRelayService.setBridgeEnabled(ctx, on)
                                    }
                                )
                            }
                            if (relayState.lastResult.isNotBlank()) {
                                Text("Last: ${relayState.lastResult}", color = EvaColors.TextSecondary, fontSize = 12.sp)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { PhoneRelayService.triggerEmergencyStop(ctx) },
                                    colors = ButtonDefaults.buttonColors(containerColor = EvaColors.Danger),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Stop, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("STOP ALL", color = Color.White, fontWeight = FontWeight.SemiBold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (overlayGranted) {
                                            EvaKillSwitchOverlay.show(ctx, "Eva Active") {
                                                EvaKillSwitchOverlay.hide(ctx)
                                                PhoneRelayService.triggerEmergencyStop(ctx)
                                            }
                                        } else {
                                            runCatching {
                                                ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (overlayGranted) "Test Stop Pill" else "Allow Pill", color = EvaColors.EvaPrimary, fontSize = 12.5.sp)
                                }
                            }
                        }
                    }
                }

                item {
                    Text("Permissions", color = EvaColors.TextMuted, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }

                item {
                    PermissionRowCard(
                        icon = Icons.Rounded.AccessibilityNew,
                        title = "Screen Agent (Accessibility)",
                        subtitle = "UI-tree vachun tap, type & scroll (no step limit, Kill Switch ON)",
                        granted = accRunning,
                        onOpen = { runCatching { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }
                    )
                }

                item {
                    PermissionRowCard(
                        icon = Icons.Rounded.Layers,
                        title = "Floating Kill Switch Pill",
                        subtitle = "Screen var nehami 'Eva Active • STOP' pill dakhavayla",
                        granted = overlayGranted,
                        onOpen = {
                            runCatching {
                                ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                            }
                        }
                    )
                }

                item {
                    PermissionRowCard(
                        icon = Icons.Rounded.NotificationsActive,
                        title = "Safe Notification Reader",
                        subtitle = "Messages summarize karel (OTP, Bank & UPI auto-filtered)",
                        granted = notifGranted,
                        onOpen = { runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
                    )
                }

                item {
                    PermissionRowCard(
                        icon = Icons.Rounded.Security,
                        title = "Do Not Disturb Access (Optional)",
                        subtitle = "Voice ne DND ON/OFF karnyasathi",
                        granted = dndGranted,
                        onOpen = { runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) } }
                    )
                }

                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = EvaColors.EvaSurface,
                        modifier = Modifier.fillMaxWidth().border(1.dp, EvaColors.EvaPrimary.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.BatteryChargingFull, null, tint = EvaColors.EvaPrimary, modifier = Modifier.size(18.dp))
                                Text("OnePlus / OxygenOS Setup Guide", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            }
                            Text("1. Restricted Settings: Khali 'Open App Info' tap kar → top-right 3 dots → 'Allow restricted settings' (he kelyavarach Accessibility ON hoil).", color = EvaColors.TextSecondary, fontSize = 12.5.sp)
                            Text("2. Battery: App Info → Battery usage → 'Allow foreground activity' ani 'Allow background activity' ON thev.", color = EvaColors.TextSecondary, fontSize = 12.5.sp)
                            Text("3. Lock in Recents: Recent apps madhe Eva card var 3 dots → Lock kar.", color = EvaColors.TextSecondary, fontSize = 12.5.sp)
                            Spacer(Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                                    }
                                },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.OpenInNew, null, tint = EvaColors.EvaPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open Eva App Info", color = EvaColors.EvaPrimary)
                            }
                        }
                    }
                }

                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = EvaColors.Danger.copy(alpha = 0.10f),
                        modifier = Modifier.fillMaxWidth().border(1.dp, EvaColors.Danger.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Hardcoded Red Blocklist (Always Protected)", color = Color(0xFFFFB4AB), fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                            Text("UPI/Banking (GPay, PhonePe, Paytm, BHIM, CRED, Banks, Groww, Zerodha), OTP SMS, 2FA/Authenticators, Password Managers, Screen Lock/PIN & App Uninstall — Eva kadhich touch karu shakat nahi.", color = EvaColors.TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onOpen: () -> Unit
) {
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(14.dp),
        color = EvaColors.EvaSurface,
        modifier = Modifier.fillMaxWidth().border(1.dp, EvaColors.BorderSubtle, RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, null, tint = if (granted) EvaColors.Success else EvaColors.EvaPrimary, modifier = Modifier.size(22.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Text(subtitle, color = EvaColors.TextMuted, fontSize = 12.sp)
            }
            Icon(
                if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                contentDescription = null,
                tint = if (granted) EvaColors.Success else Color(0xFFFDD663),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
