package com.example.ui.components.parties

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Party
import com.example.data.model.PartyType
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
import com.example.ui.theme.MoneyDebtBlue
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.MoneyIncomeGreen
import com.example.ui.theme.PrimaryGreen
import java.text.DecimalFormat

@Composable
fun PartyCardItem(
    party: Party,
    currencySymbol: String,
    onOpenStatement: (Party) -> Unit,
    onEdit: (Party) -> Unit,
    onDelete: (Party) -> Unit,
    onQuickPayment: (Party) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isEnglish = LocalIsEnglish.current
    val formatter = remember { DecimalFormat("#,##0.##") }

    val isCustomer = party.type == PartyType.CUSTOMER
    val statusColor = when {
        party.balance > 0 -> if (isCustomer) MoneyIncomeGreen else MoneyExpenseRed
        party.balance < 0 -> if (isCustomer) MoneyExpenseRed else MoneyIncomeGreen
        else -> MaterialTheme.colorScheme.outline
    }

    val statusText = when {
        party.balance > 0 -> if (isCustomer) {
            AppStrings.tr(isEnglish, "له دين مستحق (لنا عنده)", "Receivable due from customer")
        } else {
            AppStrings.tr(isEnglish, "له مستحقات (علينا له)", "Payable due to supplier")
        }
        party.balance < 0 -> if (isCustomer) {
            AppStrings.tr(isEnglish, "دائن لنا (فائض سداد)", "Credit balance (overpaid)")
        } else {
            AppStrings.tr(isEnglish, "سدد زيادة لنا", "Advance / overpayment balance")
        }
        else -> AppStrings.tr(isEnglish, "الحساب خالص (0.00)", "Settled account (0.00)")
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onOpenStatement(party) }
            .testTag("party_card_${party.id}"),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (isCustomer) PrimaryGreen.copy(alpha = 0.12f) else MoneyDebtBlue.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isCustomer) Icons.Default.Person else Icons.Default.Store,
                            contentDescription = null,
                            tint = if (isCustomer) PrimaryGreen else MoneyDebtBlue,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column {
                        Text(
                            text = party.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (party.phone.isNotBlank()) {
                            Text(
                                text = party.phone,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${formatter.format(party.balance)} $currencySymbol",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = statusColor
                    )
                    Text(
                        text = statusText,
                        fontSize = 11.sp,
                        color = statusColor,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (party.notes.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = party.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            // Action Buttons Row (Call, WhatsApp, Statement, Settle/Pay, Edit, Delete)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    // Call phone shortcut
                    if (party.phone.isNotBlank()) {
                        IconButton(
                            onClick = {
                                try {
                                    val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${party.phone}"))
                                    context.startActivity(dialIntent)
                                } catch (e: Exception) {
                                    Toast.makeText(
                                        context,
                                        AppStrings.tr(isEnglish, "تعذر فتح تطبيق الهاتف", "Could not open phone dialer"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Call,
                                contentDescription = AppStrings.tr(isEnglish, "اتصال", "Call"),
                                tint = PrimaryGreen,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        // WhatsApp reminder shortcut
                        IconButton(
                            onClick = {
                                openWhatsApp(context, party, currencySymbol, isEnglish)
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Chat,
                                contentDescription = AppStrings.tr(isEnglish, "واتساب", "WhatsApp"),
                                tint = Color(0xFF25D366),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Open Statement
                    IconButton(
                        onClick = { onOpenStatement(party) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ReceiptLong,
                            contentDescription = AppStrings.tr(isEnglish, "كشف حساب", "Account Statement"),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Quick payment or receipt action pill
                    if (party.balance > 0) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onQuickPayment(party) },
                            color = statusColor.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = if (isCustomer) {
                                    AppStrings.tr(isEnglish, "تسجيل قبض", "Record Receipt")
                                } else {
                                    AppStrings.tr(isEnglish, "تسجيل سداد", "Record Payment")
                                },
                                color = statusColor,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = { onEdit(party) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = AppStrings.tr(isEnglish, "تعديل", "Edit"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    IconButton(
                        onClick = { onDelete(party) },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = AppStrings.tr(isEnglish, "حذف", "Delete"),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun openWhatsApp(
    context: Context,
    party: Party,
    currencySymbol: String,
    isEnglish: Boolean
) {
    val amountFormatted = DecimalFormat("#,##0.##").format(party.balance)
    val message = if (isEnglish) {
        if (party.type == PartyType.CUSTOMER) {
            "Hello ${party.name},\nThis is a friendly reminder regarding your outstanding account balance of $amountFormatted $currencySymbol.\nThank you for your continued business."
        } else {
            "Hello ${party.name},\nRegarding our account with you, our records show a payable balance of $amountFormatted $currencySymbol.\nPlease confirm the balance so we can arrange the upcoming payment. Best regards."
        }
    } else {
        if (party.type == PartyType.CUSTOMER) {
            "السلام عليكم ورحمة الله أخي الكريم ${party.name}،\nنود تذكيركم برصيد الحساب المستحق وقدره $amountFormatted $currencySymbol.\nشاكرين ومقدرين حسن تعاونكم الدائم معنا."
        } else {
            "السلام عليكم ورحمة الله أخي الكريم ${party.name}،\nبخصوص حسابنا لديكم، مسجل لدينا رصيد مستحق لكم قدره $amountFormatted $currencySymbol.\nنرجو التكرم بمطابقة الرصيد وترتيب دفعة السداد القادمة. مع خالص التقدير."
        }
    }

    try {
        val cleanPhone = party.phone.replace(Regex("[^0-9+]"), "")
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=$cleanPhone&text=${Uri.encode(message)}")
        val intent = Intent(Intent.ACTION_VIEW, uri)
        context.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(
            context,
            AppStrings.tr(isEnglish, "تعذر فتح تطبيق واتساب", "Could not open WhatsApp"),
            Toast.LENGTH_SHORT
        ).show()
    }
}
