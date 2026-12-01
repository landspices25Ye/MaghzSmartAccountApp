package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.backup.DriveSyncStatusSnapshot
import com.example.data.backup.DriveSyncVisualState
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class SyncVisualPresentation(
    val containerColor: Color,
    val contentColor: Color,
    val dotColor: Color,
    val icon: ImageVector,
    val title: String,
    val badgeText: String
)

@Composable
private fun rememberSyncVisualPresentation(
    snapshot: DriveSyncStatusSnapshot,
    isEnglish: Boolean
): SyncVisualPresentation {
    val offlineAmber = Color(0xFFF57C00)
    val offlineBg = Color(0xFFFFF3E0)

    return when (snapshot.visualState) {
        DriveSyncVisualState.SYNCING -> SyncVisualPresentation(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            dotColor = MaterialTheme.colorScheme.primary,
            icon = Icons.Default.Sync,
            title = AppStrings.tr(
                isEnglish,
                "مزامنة قاعدة Room مع Google Drive...",
                "Syncing Room DB with Google Drive..."
            ),
            badgeText = AppStrings.tr(isEnglish, "مزامنة", "Syncing")
        )
        DriveSyncVisualState.SYNCED -> SyncVisualPresentation(
            containerColor = MoneyIncomeGreen.copy(alpha = 0.12f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            dotColor = MoneyIncomeGreen,
            icon = Icons.Default.CloudDone,
            title = AppStrings.tr(
                isEnglish,
                "Room متزامن مع Google Drive",
                "Room synced with Google Drive"
            ),
            badgeText = AppStrings.tr(isEnglish, "متزامن", "Synced")
        )
        DriveSyncVisualState.PENDING_OFFLINE -> SyncVisualPresentation(
            containerColor = offlineBg,
            contentColor = Color(0xFF8D4000),
            dotColor = offlineAmber,
            icon = Icons.Default.Schedule,
            title = if (!snapshot.isOnline) {
                AppStrings.tr(
                    isEnglish,
                    "أوفلاين • تغييرات Room بانتظار الإنترنت",
                    "Offline • Room changes queued for Drive"
                )
            } else {
                AppStrings.tr(
                    isEnglish,
                    "تغييرات محلية بانتظار المزامنة مع Drive",
                    "Local Room changes awaiting Drive sync"
                )
            },
            badgeText = if (!snapshot.isOnline) {
                AppStrings.tr(isEnglish, "معلق", "Queued")
            } else {
                AppStrings.tr(isEnglish, "معلق", "Pending")
            }
        )
        DriveSyncVisualState.OFFLINE_PAUSED -> SyncVisualPresentation(
            containerColor = offlineBg.copy(alpha = 0.75f),
            contentColor = Color(0xFF795548),
            dotColor = offlineAmber,
            icon = Icons.Default.CloudOff,
            title = AppStrings.tr(
                isEnglish,
                "أوفلاين • يتم الحفظ محلياً في Room",
                "Offline • Saved locally in Room"
            ),
            badgeText = AppStrings.tr(isEnglish, "مؤقت", "Paused")
        )
        DriveSyncVisualState.ERROR -> SyncVisualPresentation(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            dotColor = MaterialTheme.colorScheme.error,
            icon = Icons.Default.ErrorOutline,
            title = AppStrings.tr(
                isEnglish,
                "تعذر مزامنة Google Drive • اضغط للمراجعة",
                "Drive sync issue • Tap to review"
            ),
            badgeText = AppStrings.tr(isEnglish, "خطأ", "Error")
        )
        DriveSyncVisualState.LOCAL_ONLY -> SyncVisualPresentation(
            containerColor = if (snapshot.isOnline) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            } else {
                offlineBg.copy(alpha = 0.65f)
            },
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            dotColor = if (snapshot.isOnline) PrimaryGreen else offlineAmber,
            icon = Icons.Default.Storage,
            title = if (snapshot.isOnline) {
                AppStrings.tr(
                    isEnglish,
                    "Room محلي • اربط Google Drive للمزامنة",
                    "Local Room • Tap to link Google Drive"
                )
            } else {
                AppStrings.tr(
                    isEnglish,
                    "أوفلاين • حفظ محلي في قاعدة Room",
                    "Offline • Local Room database active"
                )
            },
            badgeText = AppStrings.tr(isEnglish, "محلي", "Local")
        )
    }
}

/**
 * Persistent real-time status strip displayed below the TopAppBar showing
 * both network state (Online / Offline) and Room <-> Google Drive sync state.
 */
@Composable
fun RoomDriveSyncStatusBar(
    snapshot: DriveSyncStatusSnapshot,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isEnglish = LocalIsEnglish.current
    val presentation = rememberSyncVisualPresentation(snapshot, isEnglish)
    val animatedBg by animateColorAsState(
        targetValue = presentation.containerColor,
        animationSpec = tween(250),
        label = "syncBarBg"
    )
    val infiniteTransition = rememberInfiniteTransition(label = "syncSpin")
    val spinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "syncIconAngle"
    )

    val timeText = if (snapshot.lastSyncTimestamp > 0L && snapshot.isDriveConnected) {
        val fmt = SimpleDateFormat("hh:mm a", if (isEnglish) Locale.ENGLISH else Locale.forLanguageTag("ar"))
        fmt.format(Date(snapshot.lastSyncTimestamp))
    } else ""

    Surface(
        color = animatedBg,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .testTag("room_drive_sync_status_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(presentation.dotColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = presentation.icon,
                    contentDescription = presentation.title,
                    tint = presentation.contentColor,
                    modifier = Modifier
                        .size(16.dp)
                        .then(
                            if (snapshot.visualState == DriveSyncVisualState.SYNCING) {
                                Modifier.rotate(spinAngle)
                            } else {
                                Modifier
                            }
                        )
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = presentation.title,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = presentation.contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (timeText.isNotBlank()) {
                        Text(
                            text = AppStrings.tr(
                                isEnglish,
                                "آخر مزامنة: $timeText",
                                "Last synced: $timeText"
                            ),
                            fontSize = 9.5.sp,
                            color = presentation.contentColor.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Explicit real-time Online / Offline network status badge
            Surface(
                color = if (snapshot.isOnline) {
                    MoneyIncomeGreen.copy(alpha = 0.16f)
                } else {
                    Color(0xFFF57C00).copy(alpha = 0.18f)
                },
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.testTag("network_connectivity_badge")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = if (snapshot.isOnline) Icons.Default.Wifi else Icons.Default.WifiOff,
                        contentDescription = if (snapshot.isOnline) {
                            AppStrings.tr(isEnglish, "متصل بالإنترنت", "Online")
                        } else {
                            AppStrings.tr(isEnglish, "غير متصل بالإنترنت", "Offline")
                        },
                        tint = if (snapshot.isOnline) MoneyIncomeGreen else Color(0xFFE65100),
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (snapshot.isOnline) {
                            AppStrings.tr(isEnglish, "متصل", "Online")
                        } else {
                            AppStrings.tr(isEnglish, "أوفلاين", "Offline")
                        },
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (snapshot.isOnline) MoneyIncomeGreen else Color(0xFFE65100)
                    )
                }
            }
        }
    }
}

/**
 * Detailed live Room <-> Google Drive sync & connectivity summary inside the Backup & Drive card.
 */
@Composable
fun RoomDriveSyncDetailsCard(
    snapshot: DriveSyncStatusSnapshot,
    dateFormat: SimpleDateFormat,
    modifier: Modifier = Modifier
) {
    val isEnglish = LocalIsEnglish.current
    val presentation = rememberSyncVisualPresentation(snapshot, isEnglish)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("gdrive_realtime_sync_card"),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = presentation.containerColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Default.CloudQueue,
                        contentDescription = null,
                        tint = presentation.contentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = presentation.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = presentation.contentColor
                    )
                }

                Surface(
                    color = if (snapshot.isOnline) MoneyIncomeGreen.copy(alpha = 0.16f) else Color(0xFFF57C00).copy(alpha = 0.2f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.testTag("dialog_network_state_pill")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = if (snapshot.isOnline) Icons.Default.Wifi else Icons.Default.WifiOff,
                            contentDescription = null,
                            tint = if (snapshot.isOnline) MoneyIncomeGreen else Color(0xFFE65100),
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (snapshot.isOnline) {
                                AppStrings.tr(isEnglish, "متصل", "Online")
                            } else {
                                AppStrings.tr(isEnglish, "أوفلاين", "Offline")
                            },
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (snapshot.isOnline) MoneyIncomeGreen else Color(0xFFE65100)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val localTime = if (snapshot.lastLocalBackupTimestamp > 0L) {
                    dateFormat.format(Date(snapshot.lastLocalBackupTimestamp))
                } else {
                    AppStrings.tr(isEnglish, "لا يوجد بعد", "None yet")
                }
                val cloudTime = if (snapshot.lastSyncTimestamp > 0L && snapshot.isDriveConnected) {
                    dateFormat.format(Date(snapshot.lastSyncTimestamp))
                } else {
                    AppStrings.tr(isEnglish, "غير مزامن", "Not synced")
                }
                Text(
                    text = AppStrings.tr(isEnglish, "Room المحلي: $localTime", "Local Room: $localTime"),
                    fontSize = 9.5.sp,
                    color = presentation.contentColor.copy(alpha = 0.85f),
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = AppStrings.tr(isEnglish, "سحابة Drive: $cloudTime", "Drive Cloud: $cloudTime"),
                    fontSize = 9.5.sp,
                    color = presentation.contentColor.copy(alpha = 0.85f),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
