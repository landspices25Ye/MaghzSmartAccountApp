package com.example.ui.components.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AiChatSessionEntity
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.components.common.ModernSearchFilterBar
import com.example.ui.theme.MoneyGold
import com.example.ui.theme.PrimaryGreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatSessionsSheet(
    sessions: List<AiChatSessionEntity>,
    activeSessionId: String,
    onSelectSession: (String) -> Unit,
    onNewChat: () -> Unit,
    onRenameSession: (String, String) -> Unit,
    onTogglePinSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    var sessionToRename by remember { mutableStateOf<AiChatSessionEntity?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var sessionToDelete by remember { mutableStateOf<AiChatSessionEntity?>(null) }

    val dateFormatter = remember(isEnglish) {
        SimpleDateFormat("dd MMM • hh:mm a", if (isEnglish) Locale.ENGLISH else Locale.forLanguageTag("ar"))
    }

    val filteredSessions = remember(sessions, searchQuery) {
        if (searchQuery.isBlank()) sessions
        else sessions.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
                it.lastMessagePreview.contains(searchQuery, ignoreCase = true)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = PrimaryGreen.copy(alpha = 0.14f),
                        shape = CircleShape,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.History,
                                contentDescription = null,
                                tint = PrimaryGreen,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = AppStrings.tr(isEnglish, "سجل المحادثات السابقة", "Chat History"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = AppStrings.tr(isEnglish, "${sessions.size} محادثة محفوظة محلياً", "${sessions.size} locally saved chats"),
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = {
                        onNewChat()
                        onDismiss()
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("sheet_new_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.AddComment,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(AppStrings.tr(isEnglish, "دردشة جديدة", "New Chat"), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (sessions.size > 3) {
                Spacer(modifier = Modifier.height(12.dp))
                ModernSearchFilterBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = AppStrings.tr(isEnglish, "ابحث في عناوين ورسائل المحادثات...", "Search chat titles & messages..."),
                    searchTestTag = "chat_history_search_input"
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Spacer(modifier = Modifier.height(10.dp))

            if (filteredSessions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (searchQuery.isNotBlank()) {
                            AppStrings.tr(isEnglish, "لا توجد محادثات مطابقة للبحث", "No matching chats found")
                        } else {
                            AppStrings.tr(isEnglish, "لا توجد محادثات سابقة بعد", "No previous chats yet")
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                }
            } else {
                val pinnedSessions = remember(filteredSessions) { filteredSessions.filter { it.isPinned } }
                val regularSessions = remember(filteredSessions) { filteredSessions.filter { !it.isPinned } }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (pinnedSessions.isNotEmpty()) {
                        item(key = "header_pinned") {
                            Text(
                                text = AppStrings.tr(isEnglish, "المحادثات المثبتة (${pinnedSessions.size})", "Pinned Chats (${pinnedSessions.size})"),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MoneyGold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                        items(pinnedSessions, key = { it.id }) { session ->
                            SessionSheetRow(
                                session = session,
                                isActive = session.id == activeSessionId,
                                dateFormatter = dateFormatter,
                                onSelect = {
                                    onSelectSession(session.id)
                                    onDismiss()
                                },
                                onTogglePin = { onTogglePinSession(session.id) },
                                onRename = {
                                    renameInput = session.title
                                    sessionToRename = session
                                },
                                onDelete = { sessionToDelete = session }
                            )
                        }
                        if (regularSessions.isNotEmpty()) {
                            item(key = "header_recent") {
                                Text(
                                    text = AppStrings.tr(isEnglish, "المحادثات السابقة (${regularSessions.size})", "Recent Chats (${regularSessions.size})"),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 2.dp)
                                )
                            }
                        }
                    }
                    items(regularSessions, key = { it.id }) { session ->
                        SessionSheetRow(
                            session = session,
                            isActive = session.id == activeSessionId,
                            dateFormatter = dateFormatter,
                            onSelect = {
                                onSelectSession(session.id)
                                onDismiss()
                            },
                            onTogglePin = { onTogglePinSession(session.id) },
                            onRename = {
                                renameInput = session.title
                                sessionToRename = session
                            },
                            onDelete = { sessionToDelete = session }
                        )
                    }
                }
            }
        }
    }

    sessionToRename?.let { target ->
        AlertDialog(
            onDismissRequest = { sessionToRename = null },
            title = { Text(AppStrings.tr(isEnglish, "تعديل عنوان المحادثة", "Rename Chat")) },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text(AppStrings.tr(isEnglish, "عنوان المحادثة", "Chat Title")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameSession(target.id, renameInput)
                        sessionToRename = null
                    },
                    enabled = renameInput.isNotBlank()
                ) {
                    Text(AppStrings.tr(isEnglish, "حفظ", "Save"))
                }
            },
            dismissButton = {
                TextButton(onClick = { sessionToRename = null }) { Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel")) }
            }
        )
    }

    sessionToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { sessionToDelete = null },
            title = { Text(AppStrings.tr(isEnglish, "حذف المحادثة", "Delete Chat")) },
            text = {
                Text(
                    AppStrings.tr(
                        isEnglish,
                        "هل تريد حذف المحادثة \"${target.title}\" بالكامل؟",
                        "Delete the entire chat \"${target.title}\"?"
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteSession(target.id)
                        sessionToDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(AppStrings.tr(isEnglish, "حذف", "Delete"))
                }
            },
            dismissButton = {
                TextButton(onClick = { sessionToDelete = null }) { Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel")) }
            }
        )
    }
}

@Composable
private fun SessionSheetRow(
    session: AiChatSessionEntity,
    isActive: Boolean,
    dateFormatter: SimpleDateFormat,
    onSelect: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val isEnglish = LocalIsEnglish.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onSelect() }
            .testTag("chat_session_item_${session.id}"),
        shape = RoundedCornerShape(16.dp),
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) PrimaryGreen else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = if (isActive) PrimaryGreen else MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (session.isPinned) Icons.Default.PushPin else Icons.Default.ChatBubbleOutline,
                        contentDescription = null,
                        tint = if (isActive) MaterialTheme.colorScheme.onPrimary else if (session.isPinned) MoneyGold else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = session.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isActive) {
                        Surface(
                            color = PrimaryGreen.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = AppStrings.tr(isEnglish, "نشطة", "Active"),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PrimaryGreen,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (session.lastMessagePreview.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = session.lastMessagePreview,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = AppStrings.tr(
                        isEnglish,
                        "${session.messageCount} رسالة • ${dateFormatter.format(Date(session.updatedAt))}",
                        "${session.messageCount} msgs • ${dateFormatter.format(Date(session.updatedAt))}"
                    ),
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.outline
                )
            }

            IconButton(
                onClick = onTogglePin,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Default.PushPin,
                    contentDescription = if (session.isPinned) AppStrings.tr(isEnglish, "إلغاء التثبيت", "Unpin") else AppStrings.tr(isEnglish, "تثبيت المحادثة", "Pin Chat"),
                    tint = if (session.isPinned) MoneyGold else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(
                onClick = onRename,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = AppStrings.tr(isEnglish, "تعديل عنوان المحادثة", "Rename Chat"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("delete_chat_session_${session.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = AppStrings.tr(isEnglish, "حذف المحادثة", "Delete Chat"),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}
