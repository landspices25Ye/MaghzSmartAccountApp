package com.example.ui.components

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.CompanyProfile
import com.example.data.local.CompanyProfilePreferences
import com.example.localization.AppStrings
import com.example.localization.LocalIsEnglish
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
    val isEnglish = LocalIsEnglish.current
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
    var isDefaultLogoActive by remember(savedProfile) {
        mutableStateOf(viewModel.isUsingDefaultCompanyLogo())
    }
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
                isDefaultLogoActive = false
                Toast.makeText(
                    context,
                    AppStrings.tr(isEnglish, "تم تحديث شعار الشركة بنجاح", "Company logo updated successfully"),
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                Toast.makeText(
                    context,
                    AppStrings.tr(isEnglish, "تعذر قراءة الصورة المختارة، جرب صورة أخرى أو استخدم الشعار الجاهز", "Could not read selected image, try another or use the quick studio"),
                    Toast.LENGTH_LONG
                ).show()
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
    val galleryPickLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            handlePickedImageUri(result.data?.data)
        }
    }

    fun launchDeviceImagePicker() {
        val pickRequest = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        if (runCatching { photoPickerLauncher.launch(pickRequest) }.isSuccess) return

        if (runCatching { openDocumentLauncher.launch(arrayOf("image/*")) }.isSuccess) return

        if (runCatching { getContentLauncher.launch("image/*") }.isSuccess) return

        val galleryIntent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI).apply {
            type = "image/*"
        }
        if (runCatching { galleryPickLauncher.launch(galleryIntent) }.isSuccess) return

        Toast.makeText(
            context,
            AppStrings.tr(isEnglish, "لا يتوفر تطبيق معرض صور أو مستعرض ملفات على هذا الجهاز", "No gallery or file picker app available on this device"),
            Toast.LENGTH_LONG
        ).show()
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
                            text = AppStrings.tr(isEnglish, "بيانات الشركة والشعار", "Company Profile & Logo"),
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = AppStrings.tr(isEnglish, "تظهر في ترويسة تقارير PDF و Excel", "Shown in PDF & Excel report headers"),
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
                    Icon(Icons.Default.Close, contentDescription = AppStrings.tr(isEnglish, "إغلاق", "Close"))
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
                            text = AppStrings.tr(isEnglish, "معاينة ترويسة التقرير الرسمية", "Official Report Header Preview"),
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
                                                contentDescription = AppStrings.tr(isEnglish, "شعار الشركة", "Company logo"),
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(3.dp),
                                                contentScale = ContentScale.Fit
                                            )
                                        } else if (isDefaultLogoActive) {
                                            Image(
                                                painter = painterResource(id = R.drawable.img_company_logo_1796165439309),
                                                contentDescription = AppStrings.tr(isEnglish, "شعار الشركة الافتراضي", "Default company logo"),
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
                                        text = companyName.ifBlank {
                                            AppStrings.tr(
                                                isEnglish,
                                                CompanyProfilePreferences.DEFAULT_COMPANY_NAME,
                                                "Al-Maghz Trading Co."
                                            )
                                        },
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
                                        taxNumber.takeIf { it.isNotBlank() }?.let {
                                            AppStrings.tr(isEnglish, "ضريبي: $it", "Tax ID: $it")
                                        }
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
                            onClick = { launchDeviceImagePicker() },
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
                                text = if (logoBitmap != null || isDefaultLogoActive) {
                                    AppStrings.tr(isEnglish, "تغيير صورة الشعار", "Change Logo Image")
                                } else {
                                    AppStrings.tr(isEnglish, "اختيار صورة من الجهاز", "Choose Image from Device")
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (logoBitmap != null || isDefaultLogoActive) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.removeCompanyLogo()
                                    logoPath = ""
                                    isDefaultLogoActive = false
                                    Toast.makeText(
                                        context,
                                        AppStrings.tr(isEnglish, "تمت إزالة الشعار", "Logo removed"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("remove_company_logo_button"),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MoneyExpenseRed.copy(alpha = 0.5f))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = AppStrings.tr(isEnglish, "حذف الشعار", "Remove logo"),
                                    tint = MoneyExpenseRed,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    if (!isDefaultLogoActive) {
                        TextButton(
                            onClick = {
                                viewModel.restoreDefaultCompanyLogo()
                                logoPath = ""
                                isDefaultLogoActive = true
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("restore_default_logo_button")
                        ) {
                            Text(
                                text = AppStrings.tr(isEnglish, "استعادة شعار شركة المغز الافتراضي", "Restore Default Al-Maghz Logo"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PrimaryGreen
                            )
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
                            text = AppStrings.tr(isEnglish, "تصميم شعار سريع بأحرف الشركة", "Quick Initials Logo Studio"),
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
                        text = AppStrings.tr(isEnglish, "إظهار الشعار في التقارير المطبوعة", "Show logo in printed reports"),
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
                    label = { Text(AppStrings.tr(isEnglish, "اسم الشركة أو المؤسسة", "Company or Business Name")) },
                    placeholder = { Text(AppStrings.tr(isEnglish, "مثال: شركة المغز للتجارة", "e.g. Al-Maghz Trading Co.")) },
                    leadingIcon = { Icon(Icons.Default.Business, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("company_name_input")
                )

                OutlinedTextField(
                    value = tagline,
                    onValueChange = { tagline = it },
                    label = { Text(AppStrings.tr(isEnglish, "النشاط التجاري / الوصف المختصر", "Business Activity / Tagline")) },
                    placeholder = { Text(AppStrings.tr(isEnglish, "مثال: تجارة عامة وتوريدات", "e.g. General Trading & Supplies")) },
                    leadingIcon = { Icon(Icons.Default.Storefront, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("company_tagline_input")
                )

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(AppStrings.tr(isEnglish, "رقم الهاتف / الجوال", "Phone / Mobile Number")) },
                    placeholder = { Text(AppStrings.tr(isEnglish, "مثال: 967777781844", "e.g. +967777781844")) },
                    leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("company_phone_input")
                )

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text(AppStrings.tr(isEnglish, "البريد الإلكتروني / الموقع", "Email / Website")) },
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
                    label = { Text(AppStrings.tr(isEnglish, "العنوان / المدينة", "Address / City")) },
                    placeholder = { Text(AppStrings.tr(isEnglish, "مثال: الرياض - حي العليا - شارع التخصصي", "e.g. Riyadh - Olaya District")) },
                    leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("company_address_input")
                )

                OutlinedTextField(
                    value = taxNumber,
                    onValueChange = { taxNumber = it },
                    label = { Text(AppStrings.tr(isEnglish, "الرقم الضريبي / السجل التجاري", "Tax ID / CR Number")) },
                    placeholder = { Text(AppStrings.tr(isEnglish, "مثال: 300123456700003", "e.g. 300123456700003")) },
                    leadingIcon = { Icon(Icons.Default.Receipt, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("company_tax_input")
                )

                OutlinedTextField(
                    value = footerNote,
                    onValueChange = { footerNote = it },
                    label = { Text(AppStrings.tr(isEnglish, "ملاحظة تذييل التقارير والسندات", "Reports & Vouchers Footer Note")) },
                    placeholder = { Text(AppStrings.tr(isEnglish, "مثال: شكراً لتعاملكم معنا • تطبق الشروط والأحكام", "e.g. Thank you for your business")) },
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
                    Toast.makeText(
                        context,
                        AppStrings.tr(isEnglish, "تم حفظ بيانات الشركة وتطبيقها على جميع التقارير", "Company profile saved and applied to all reports"),
                        Toast.LENGTH_SHORT
                    ).show()
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryGreen),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("save_company_profile_button")
            ) {
                Text(AppStrings.tr(isEnglish, "حفظ وتطبيق", "Save & Apply"), color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"))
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
                            companyName = companyName.ifBlank {
                                AppStrings.tr(isEnglish, CompanyProfilePreferences.DEFAULT_COMPANY_NAME, "Al-Maghz Trading Co.")
                            },
                            primaryColorArgb = colorArgb,
                            styleIndex = styleIndex
                        )
                    }
                    isProcessingLogo = false
                    if (generatedPath != null) {
                        logoPath = generatedPath
                        isDefaultLogoActive = false
                        Toast.makeText(
                            context,
                            AppStrings.tr(isEnglish, "تم إنشاء وتطبيق شعار الشركة بنجاح", "Company logo generated and applied"),
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            AppStrings.tr(isEnglish, "تعذر إنشاء الشعار", "Failed to generate logo"),
                            Toast.LENGTH_SHORT
                        ).show()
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
    val isEnglish = LocalIsEnglish.current
    val palette = listOf(
        PrimaryGreen,
        Color(0xFF1565C0),
        Color(0xFF00897B),
        Color(0xFF6A1B9A),
        Color(0xFFC62828),
        Color(0xFF37474F)
    )
    val styles = if (isEnglish) {
        listOf("Rounded", "Circle", "Formal")
    } else {
        listOf("مربع ناعم", "دائري", "رسمي")
    }
    var selectedColorIndex by remember { mutableIntStateOf(0) }
    var selectedStyleIndex by remember { mutableIntStateOf(0) }
    val selectedColor = palette[selectedColorIndex]
    val previewShape = when (selectedStyleIndex) {
        1 -> CircleShape
        2 -> RoundedCornerShape(8.dp)
        else -> RoundedCornerShape(18.dp)
    }
    val initials = remember(companyName, isEnglish) {
        val words = companyName.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it !in setOf("شركة", "مؤسسة", "مكتب", "متجر", "ال", "Co", "LLC", "Inc") }
        when {
            words.size >= 2 -> "${words[0].first()}${words[1].first()}"
            words.size == 1 -> words[0].take(2)
            companyName.trim().isNotEmpty() -> companyName.trim().take(2)
            else -> if (isEnglish) "SA" else "م ذ"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = AppStrings.tr(isEnglish, "تصميم شعار سريع للشركة", "Quick Company Logo Studio"),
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
                        text = AppStrings.tr(isEnglish, "لون الشعار", "Logo Color"),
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
                                        contentDescription = AppStrings.tr(isEnglish, "مختار", "Selected"),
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
                        text = AppStrings.tr(isEnglish, "شكل الإطار", "Frame Shape"),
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
                Text(AppStrings.tr(isEnglish, "تطبيق الشعار", "Apply Logo"), color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(AppStrings.tr(isEnglish, "إلغاء", "Cancel"))
            }
        }
    )
}
