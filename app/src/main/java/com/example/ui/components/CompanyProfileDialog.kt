package com.example.ui.components

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.CompanyProfile
import com.example.ui.theme.MoneyExpenseRed
import com.example.ui.theme.PrimaryGreen
import com.example.ui.viewmodel.AccountingViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun CompanyProfileDialog(
    viewModel: AccountingViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savedProfile by viewModel.companyProfile.collectAsStateWithLifecycle()

    var companyName by rememberSaveable(savedProfile.companyName) { mutableStateOf(savedProfile.companyName) }
    var tagline by rememberSaveable(savedProfile.tagline) { mutableStateOf(savedProfile.tagline) }
    var phone by rememberSaveable(savedProfile.phone) { mutableStateOf(savedProfile.phone) }
    var email by rememberSaveable(savedProfile.email) { mutableStateOf(savedProfile.email) }
    var address by rememberSaveable(savedProfile.address) { mutableStateOf(savedProfile.address) }
    var taxNumber by rememberSaveable(savedProfile.taxNumber) { mutableStateOf(savedProfile.taxNumber) }
    var footerNote by rememberSaveable(savedProfile.footerNote) { mutableStateOf(savedProfile.footerNote) }
    var showLogoInReports by rememberSaveable(savedProfile.showLogoInReports) { mutableStateOf(savedProfile.showLogoInReports) }
    var logoPath by rememberSaveable(savedProfile.logoPath) { mutableStateOf(savedProfile.logoPath) }
    var isProcessingLogo by remember { mutableStateOf(false) }
    var showQuickLogoStudio by rememberSaveable { mutableStateOf(false) }

    fun handlePickedImageUri(uri: Uri?) {
        if (uri == null) return
        scope.launch {
            isProcessingLogo = true
            val savedPath = withContext(Dispatchers.IO) {
                viewModel.updateCompanyLogo(uri)
            }
            isProcessingLogo = false
            if (savedPath != null) {
                logoPath = savedPath
                Toast.makeText(context, "تم تحديث شعار الشركة بنجاح", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "تعذر قراءة الصورة المختارة، جرب صورة أخرى أو استخدم الشعار الجاهز", Toast.LENGTH_LONG).show()
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = ::handlePickedImageUri
    )
    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = ::handlePickedImageUri
    )
    val getContentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
        onResult = ::handlePickedImageUri
    )

    fun launchSafeImagePicker() {
        val pickRequest = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        val pickVisualIntent = runCatching {
            ActivityResultContracts.PickVisualMedia().createIntent(context, pickRequest)
        }.getOrNull()

        if (pickVisualIntent != null && canHandlePickerIntent(context, pickVisualIntent)) {
            val launched = runCatching {
                photoPickerLauncher.launch(pickRequest)
            }.isSuccess
            if (launched) return
        }

        val openDocIntent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        if (canHandlePickerIntent(context, openDocIntent)) {
            val launched = runCatching {
                openDocumentLauncher.launch(arrayOf("image/*"))
            }.isSuccess
            if (launched) return
        }

        val getContentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        if (canHandlePickerIntent(context, getContentIntent)) {
            val launched = runCatching {
                getContentLauncher.launch("image/*")
            }.isSuccess
            if (launched) return
        }

        Toast.makeText(
            context,
            "لا يتوفر معرض صور على هذا الجهاز، يمكنك تصميم شعار جاهز فوراً",
            Toast.LENGTH_LONG
        ).show()
        showQuickLogoStudio = true
    }

    val logoBitmap = remember(logoPath) {
        if (logoPath.isNotBlank() && File(logoPath).exists()) {
            runCatching { BitmapFactory.decodeFile(logoPath)?.asImageBitmap() }.getOrNull()
        } else null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(PrimaryGreen.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Business,
                            contentDescription = null,
                            tint = PrimaryGreen,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "بيانات الشركة والشعار",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "تظهر في ترويسة تقارير PDF و Excel",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("close_company_profile_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Live Report Header Preview Card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, PrimaryGreen.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "معاينة ترويسة التقرير الرسمية",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = PrimaryGreen
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (showLogoInReports) {
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .border(
                                                1.dp,
                                                PrimaryGreen.copy(alpha = 0.35f),
                                                RoundedCornerShape(10.dp)
                                            )
                                            .background(Color.White),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (logoBitmap != null) {
                                            Image(
                                                bitmap = logoBitmap,
                                                contentDescription = "شعار الشركة",
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(3.dp),
                                                contentScale = ContentScale.Fit
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Business,
                                                contentDescription = null,
                                                tint = PrimaryGreen,
                                                modifier = Modifier.size(26.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                }
                                Column {
                                    Text(
                                        text = companyName.ifBlank { "محاسبي الذكي (اسم الشركة)" },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = PrimaryGreen,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (tagline.isNotBlank()) {
                                        Text(
                                            text = tagline,
                                            fontSize = 10.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    val metaParts = listOfNotNull(
                                        phone.takeIf { it.isNotBlank() },
                                        taxNumber.takeIf { it.isNotBlank() }?.let { "ضريبي: $it" }
                                    )
                                    if (metaParts.isNotEmpty()) {
                                        Text(
                                            text = metaParts.joinToString(" • "),
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Logo Picker Actions
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { launchSafeImagePicker() },
                            enabled = !isProcessingLogo,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("pick_company_logo_button"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            if (isProcessingLogo) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = PrimaryGreen
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.AddPhotoAlternate,
                                    contentDescription = null,
                                    tint = PrimaryGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (logoBitmap != null) "تغيير الشعار" else "اختيار شعار الشركة",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (logoBitmap != null) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.removeCompanyLogo()
                                    logoPath = ""
                                    Toast.makeText(context, "تمت إزالة الشعار", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("remove_company_logo_button"),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MoneyExpenseRed.copy(alpha = 0.5f))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "حذف الشعار",
                                    tint = MoneyExpenseRed,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { showQuickLogoStudio = true },
                        enabled = !isProcessingLogo,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("quick_company_logo_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = PrimaryGreen,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "تصميم شعار سريع بأحرف الشركة",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "إظهار الشعار في التقارير المطبوعة",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Switch(
                        checked = showLogoInReports,
                        onCheckedChange = { showLogoInReports = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = PrimaryGreen)
                    )
                }

                HorizontalDivider()

                OutlinedTextField(
                    value = companyName,
                    onValueChange = { companyName = it },
                    label = { Text("اسم الشركة أو المؤسسة") },
                    placeholder = { Text("مثال: شركة النخبة للتجارة العامة") },
                    leadingIcon = { Icon(Icons.Default.Business, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("company_name_input")
                )

                OutlinedTextField(
                    value = tagline,
                    onValueChange = { tagline = it },
                    label = { Text("النشاط التجاري / الوصف المختصر") },
                    placeholder = { Text("مثال: تجارة الأجهزة الإلكترونية والتوريدات") },
                    leadingIcon = { Icon(Icons.Default.Storefront, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("company_tagline_input")
                )

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("رقم الهاتف / الجوال") },
                    placeholder = { Text("مثال: 0501234567") },
                    leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("company_phone_input")
                )

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("البريد الإلكتروني / الموقع") },
                    placeholder = { Text("info@company.com") },
                    leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("company_email_input")
                )

                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("العنوان / المدينة") },
                    placeholder = { Text("مثال: الرياض - حي العليا - شارع التخصصي") },
                    leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("company_address_input")
                )

                OutlinedTextField(
                    value = taxNumber,
                    onValueChange = { taxNumber = it },
                    label = { Text("الرقم الضريبي / السجل التجاري") },
                    placeholder = { Text("مثال: 300123456700003") },
                    leadingIcon = { Icon(Icons.Default.Receipt, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("company_tax_input")
                )

                OutlinedTextField(
                    value = footerNote,
                    onValueChange = { footerNote = it },
                    label = { Text("ملاحظة تذييل التقارير والسندات") },
                    placeholder = { Text("مثال: شكراً لتعاملكم معنا • تطبق الشروط والأحكام") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = null) },
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("company_footer_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    viewModel.saveCompanyProfile(
                        CompanyProfile(
                            companyName = companyName,
                            tagline = tagline,
                            phone = phone,
                            email = email,
                            address = address,
                            taxNumber = taxNumber,
                            footerNote = footerNote,
                            logoPath = logoPath,
                            showLogoInReports = showLogoInReports
                        )
                    )
                    Toast.makeText(context, "تم حفظ بيانات الشركة وتطبيقها على جميع التقارير", Toast.LENGTH_SHORT).show()
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("save_company_profile_button")
            ) {
                Text("حفظ وتطبيق", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("إلغاء")
            }
        }
    )

    if (showQuickLogoStudio) {
        QuickLogoStudioDialog(
            companyName = companyName,
            onDismiss = { showQuickLogoStudio = false },
            onApply = { colorArgb, styleIndex ->
                showQuickLogoStudio = false
                scope.launch {
                    isProcessingLogo = true
                    val generatedPath = withContext(Dispatchers.IO) {
                        viewModel.generateCompanyLogo(
                            companyName = companyName.ifBlank { "محاسبي الذكي" },
                            primaryColorArgb = colorArgb,
                            styleIndex = styleIndex
                        )
                    }
                    isProcessingLogo = false
                    if (generatedPath != null) {
                        logoPath = generatedPath
                        Toast.makeText(context, "تم إنشاء وتطبيق شعار الشركة بنجاح", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "تعذر إنشاء الشعار", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }
}

@Composable
private fun QuickLogoStudioDialog(
    companyName: String,
    onDismiss: () -> Unit,
    onApply: (colorArgb: Int, styleIndex: Int) -> Unit
) {
    val palette = listOf(
        PrimaryGreen,
        Color(0xFF1565C0),
        Color(0xFF00897B),
        Color(0xFF6A1B9A),
        Color(0xFFC62828),
        Color(0xFF37474F)
    )
    val styles = listOf("مربع ناعم", "دائري", "رسمي")
    var selectedColorIndex by remember { mutableIntStateOf(0) }
    var selectedStyleIndex by remember { mutableIntStateOf(0) }
    val selectedColor = palette[selectedColorIndex]
    val previewShape = when (selectedStyleIndex) {
        1 -> CircleShape
        2 -> RoundedCornerShape(8.dp)
        else -> RoundedCornerShape(18.dp)
    }
    val initials = remember(companyName) {
        val words = companyName.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it !in setOf("شركة", "مؤسسة", "مكتب", "متجر", "ال") }
        when {
            words.size >= 2 -> "${words[0].first()}${words[1].first()}"
            words.size == 1 -> words[0].take(2)
            companyName.trim().isNotEmpty() -> companyName.trim().take(2)
            else -> "م ذ"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "تصميم شعار سريع للشركة",
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(previewShape)
                        .background(selectedColor)
                        .border(2.dp, Color.White.copy(alpha = 0.45f), previewShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = initials,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "لون الشعار",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        palette.forEachIndexed { idx, color ->
                            val isSelected = idx == selectedColorIndex
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .padding(4.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .border(
                                        width = if (isSelected) 3.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.5f),
                                        shape = CircleShape
                                    )
                                    .clickable { selectedColorIndex = idx }
                                    .testTag("logo_color_option_$idx"),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "مختار",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "شكل الإطار",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        styles.forEachIndexed { idx, label ->
                            FilterChip(
                                selected = selectedStyleIndex == idx,
                                onClick = { selectedStyleIndex = idx },
                                label = { Text(label, fontSize = 11.5.sp) },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("logo_style_option_$idx")
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(selectedColor.toArgb(), selectedStyleIndex) },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("apply_quick_logo_button")
            ) {
                Text("تطبيق الشعار", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("إلغاء")
            }
        }
    )
}

private fun canHandlePickerIntent(context: Context, intent: Intent): Boolean {
    return runCatching {
        context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
    }.getOrDefault(false)
}
