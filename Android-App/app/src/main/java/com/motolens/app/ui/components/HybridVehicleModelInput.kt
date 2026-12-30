package com.motolens.app.ui.components

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupProperties
import com.motolens.app.data.model.MotorcycleModelRefDto
import com.motolens.app.util.Formatters
import com.motolens.app.util.MotorcycleModelMatcher
import com.motolens.app.util.ResolvedVehicleSelection

/**
 * Input hibrida Merek & Tipe/Model Motor (Dropdown Saran Master + Bebas Ketik Sendiri).
 *
 * Menggunakan `Box` anchor + `DropdownMenu(..., properties = PopupProperties(focusable = false))`
 * dan tombol panah `IconButton` eksplisit agar daftar dropdown tidak pernah terblokir/tertutup
 * oleh fokus keyboard (IME) di perangkat Android fisik, sekaligus tetap memungkinkan ketik bebas.
 */
@Composable
fun HybridVehicleModelInput(
    models: List<MotorcycleModelRefDto>,
    brandValue: String,
    modelValue: String,
    onBrandChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    isLoadingModels: Boolean = false,
    modelsErrorMessage: String? = null,
    onReloadModels: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current

    var brandExpanded by remember { mutableStateOf(false) }
    var modelExpanded by remember { mutableStateOf(false) }
    var isFilteringBrand by remember { mutableStateOf(false) }
    var isFilteringModel by remember { mutableStateOf(false) }

    var brandFieldWidthPx by remember { mutableIntStateOf(0) }
    var modelFieldWidthPx by remember { mutableIntStateOf(0) }
    var brandWasFocused by remember { mutableStateOf(false) }
    var modelWasFocused by remember { mutableStateOf(false) }
    var brandLastDismissMs by remember { mutableLongStateOf(0L) }
    var modelLastDismissMs by remember { mutableLongStateOf(0L) }

    val brandInteractionSource = remember { MutableInteractionSource() }
    val modelInteractionSource = remember { MutableInteractionSource() }

    val allBrands = remember(models) {
        MotorcycleModelMatcher.distinctBrands(models)
    }
    val suggestedBrands = remember(models, brandValue, isFilteringBrand) {
        MotorcycleModelMatcher.suggestBrands(
            models = models,
            query = brandValue,
            isFiltering = isFilteringBrand
        )
    }
    val suggestedModels = remember(models, brandValue, modelValue, isFilteringModel) {
        MotorcycleModelMatcher.suggestModelsForBrand(
            models = models,
            brandInput = brandValue,
            modelQuery = modelValue,
            isFiltering = isFilteringModel
        )
    }
    val resolved: ResolvedVehicleSelection = remember(models, brandValue, modelValue) {
        MotorcycleModelMatcher.resolveSelection(models, brandValue, modelValue)
    }

    // Membuka dropdown seluruh opsi merek saat field Merek diketuk (termasuk jika sudah fokus)
    LaunchedEffect(brandInteractionSource, allBrands) {
        brandInteractionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Release && allBrands.isNotEmpty()) {
                isFilteringBrand = false
                modelExpanded = false
                brandExpanded = true
            }
        }
    }

    // Membuka dropdown seluruh opsi model milik merek terpilih saat field Model diketuk
    LaunchedEffect(modelInteractionSource, models, brandValue) {
        modelInteractionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Release) {
                val available = MotorcycleModelMatcher.suggestModelsForBrand(
                    models = models,
                    brandInput = brandValue,
                    modelQuery = modelValue,
                    isFiltering = false
                )
                if (available.isNotEmpty()) {
                    isFilteringModel = false
                    brandExpanded = false
                    modelExpanded = true
                }
            }
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 0. Status Pemuatan Daftar Master Referensi (Loading / Retry / Info)
        if (isLoadingModels) {
            Surface(
                color = Color(0xFFF1F5F9),
                contentColor = Color(0xFF334155),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Memuat daftar referensi merek & tipe motor...",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        } else if (models.isEmpty()) {
            Surface(
                color = Color(0xFFFEF3C7),
                contentColor = Color(0xFF92400E),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Color(0xFFFCD34D)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = Color(0xFFD97706),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = modelsErrorMessage
                                ?: "Daftar dropdown referensi belum termuat. Anda tetap bisa mengetik manual.",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 14.sp
                        )
                    }
                    if (onReloadModels != null) {
                        TextButton(
                            onClick = onReloadModels,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Muat Ulang",
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Muat Ulang",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${allBrands.size} merek • ${models.size} tipe referensi tersedia (pilih dari dropdown atau ketik bebas)",
                    fontSize = 11.sp,
                    color = Color(0xFF64748B),
                    modifier = Modifier.weight(1f)
                )
                if (onReloadModels != null) {
                    IconButton(
                        onClick = onReloadModels,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Muat Ulang Daftar Model",
                            tint = Color(0xFF64748B),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // 1. Merek Motor — Editable Dropdown (Pilih atau Ketik Bebas)
        val isBrandMenuVisible = brandExpanded && suggestedBrands.isNotEmpty()
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = brandValue,
                onValueChange = { next ->
                    onBrandChange(next)
                    isFilteringBrand = true
                    modelExpanded = false
                    brandExpanded = true
                },
                label = { Text("Merek Motor (Pilih atau Ketik Bebas)") },
                placeholder = { Text("Contoh: Honda, Yamaha, Kawasaki, Suzuki") },
                singleLine = true,
                interactionSource = brandInteractionSource,
                trailingIcon = {
                    IconButton(
                        onClick = {
                            if (brandExpanded) {
                                brandExpanded = false
                            } else if (SystemClock.uptimeMillis() - brandLastDismissMs > 220L) {
                                isFilteringBrand = false
                                modelExpanded = false
                                if (allBrands.isNotEmpty()) {
                                    brandExpanded = true
                                } else {
                                    onReloadModels?.invoke()
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (isBrandMenuVisible) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                            contentDescription = "Tampilkan Daftar Merek"
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coordinates ->
                        brandFieldWidthPx = coordinates.size.width
                    }
                    .onFocusChanged { focusState ->
                        if (focusState.isFocused && !brandWasFocused && allBrands.isNotEmpty()) {
                            isFilteringBrand = false
                            modelExpanded = false
                            brandExpanded = true
                        }
                        brandWasFocused = focusState.isFocused
                    }
            )

            DropdownMenu(
                expanded = isBrandMenuVisible,
                onDismissRequest = {
                    brandExpanded = false
                    brandLastDismissMs = SystemClock.uptimeMillis()
                },
                properties = PopupProperties(focusable = false),
                modifier = Modifier
                    .then(
                        if (brandFieldWidthPx > 0) {
                            Modifier.width(with(density) { brandFieldWidthPx.toDp() })
                        } else {
                            Modifier.fillMaxWidth(0.9f)
                        }
                    )
                    .heightIn(max = 260.dp)
            ) {
                suggestedBrands.forEach { brandOption ->
                    val isSelected = brandValue.trim().equals(brandOption, ignoreCase = true)
                    val modelCount = models.count { it.brand.trim().equals(brandOption, ignoreCase = true) }
                    DropdownMenuItem(
                        text = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = brandOption,
                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = if (isSelected) Color(0xFFB91C1C) else Color(0xFF0F172A)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "$modelCount tipe",
                                        fontSize = 11.sp,
                                        color = Color(0xFF64748B)
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = Color(0xFFB91C1C),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        },
                        modifier = if (isSelected) Modifier.background(Color(0xFFFEF2F2)) else Modifier,
                        onClick = {
                            onBrandChange(brandOption)
                            isFilteringBrand = false
                            brandExpanded = false

                            // Jika tipe saat ini bukan milik merek baru, kosongkan agar daftar tipe merek baru langsung siap dipilih
                            val modelBelongsToBrand = models.any {
                                it.brand.trim().equals(brandOption, ignoreCase = true) &&
                                    it.modelName.trim().equals(modelValue.trim(), ignoreCase = true)
                            }
                            if (modelValue.isNotBlank() && !modelBelongsToBrand) {
                                onModelChange("")
                            }
                            val modelsForSelectedBrand = MotorcycleModelMatcher.suggestModelsForBrand(
                                models = models,
                                brandInput = brandOption,
                                modelQuery = "",
                                isFiltering = false
                            )
                            if (modelsForSelectedBrand.isNotEmpty()) {
                                isFilteringModel = false
                                modelExpanded = true
                            }
                        }
                    )
                }
            }
        }

        // 2. Tipe / Model Motor — Editable Dropdown (Pilih atau Ketik Bebas)
        val isModelMenuVisible = modelExpanded && suggestedModels.isNotEmpty()
        val brandModelCount = remember(models, brandValue) {
            MotorcycleModelMatcher.suggestModelsForBrand(
                models = models,
                brandInput = brandValue,
                modelQuery = "",
                isFiltering = false
            ).size
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = modelValue,
                onValueChange = { next ->
                    onModelChange(next)
                    isFilteringModel = true
                    brandExpanded = false
                    modelExpanded = true
                },
                label = {
                    val suffix = if (brandValue.isNotBlank() && brandModelCount > 0) {
                        " ($brandModelCount opsi ${brandValue.trim()})"
                    } else {
                        " (Pilih atau Ketik Bebas)"
                    }
                    Text("Tipe / Model Motor$suffix")
                },
                placeholder = { Text("Contoh: Genio, Beat, Vario 160, Stylo 160") },
                singleLine = true,
                interactionSource = modelInteractionSource,
                trailingIcon = {
                    IconButton(
                        onClick = {
                            if (modelExpanded) {
                                modelExpanded = false
                            } else if (SystemClock.uptimeMillis() - modelLastDismissMs > 220L) {
                                isFilteringModel = false
                                brandExpanded = false
                                val available = MotorcycleModelMatcher.suggestModelsForBrand(
                                    models = models,
                                    brandInput = brandValue,
                                    modelQuery = modelValue,
                                    isFiltering = false
                                )
                                if (available.isNotEmpty()) {
                                    modelExpanded = true
                                } else if (models.isEmpty()) {
                                    onReloadModels?.invoke()
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (isModelMenuVisible) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                            contentDescription = "Tampilkan Daftar Tipe Motor"
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coordinates ->
                        modelFieldWidthPx = coordinates.size.width
                    }
                    .onFocusChanged { focusState ->
                        if (focusState.isFocused && !modelWasFocused) {
                            val available = MotorcycleModelMatcher.suggestModelsForBrand(
                                models = models,
                                brandInput = brandValue,
                                modelQuery = modelValue,
                                isFiltering = false
                            )
                            if (available.isNotEmpty()) {
                                isFilteringModel = false
                                brandExpanded = false
                                modelExpanded = true
                            }
                        }
                        modelWasFocused = focusState.isFocused
                    }
            )

            DropdownMenu(
                expanded = isModelMenuVisible,
                onDismissRequest = {
                    modelExpanded = false
                    modelLastDismissMs = SystemClock.uptimeMillis()
                },
                properties = PopupProperties(focusable = false),
                modifier = Modifier
                    .then(
                        if (modelFieldWidthPx > 0) {
                            Modifier.width(with(density) { modelFieldWidthPx.toDp() })
                        } else {
                            Modifier.fillMaxWidth(0.9f)
                        }
                    )
                    .heightIn(max = 280.dp)
            ) {
                suggestedModels.forEach { modelOption ->
                    val isSelected =
                        brandValue.trim().equals(modelOption.brand.trim(), ignoreCase = true) &&
                            modelValue.trim().equals(modelOption.modelName.trim(), ignoreCase = true)
                    DropdownMenuItem(
                        text = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${modelOption.brand} ${modelOption.modelName}",
                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = if (isSelected) Color(0xFFB91C1C) else Color(0xFF0F172A)
                                    )
                                    Text(
                                        text = "${modelOption.engineCc}cc • Standar ${Formatters.formatRupiah(modelOption.effectiveStandardPrice)}",
                                        fontSize = 11.sp,
                                        color = Color(0xFF64748B)
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = Color(0xFFB91C1C),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        },
                        modifier = if (isSelected) Modifier.background(Color(0xFFFEF2F2)) else Modifier,
                        onClick = {
                            onBrandChange(modelOption.brand)
                            onModelChange(modelOption.modelName)
                            isFilteringBrand = false
                            isFilteringModel = false
                            modelExpanded = false
                        }
                    )
                }
            }
        }

        // 3. Status Matching Indicator Pill (Master Reference vs Custom Input)
        if (resolved.matchedModel != null) {
            val matched = resolved.matchedModel
            Surface(
                color = Color(0xFFECFDF5),
                contentColor = Color(0xFF065F46),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = Color(0xFF059669),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Cocok Referensi Master (#${matched.id}): ${matched.brand} ${matched.modelName} " +
                            "(${matched.engineCc}cc) • Harga Standar ${Formatters.formatRupiah(matched.effectiveStandardPrice)}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 15.sp
                    )
                }
            }
        } else if (brandValue.isNotBlank() && modelValue.isNotBlank()) {
            Surface(
                color = Color(0xFFEEF2FF),
                contentColor = Color(0xFF3730A3),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Color(0xFFC7D2FE)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        tint = Color(0xFF4F46E5),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Model Kustom: ${brandValue.trim()} ${modelValue.trim()} — Tersimpan sesuai ketikan Anda dengan valuasi AI adaptif.",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 15.sp
                    )
                }
            }
        }
    }
}
