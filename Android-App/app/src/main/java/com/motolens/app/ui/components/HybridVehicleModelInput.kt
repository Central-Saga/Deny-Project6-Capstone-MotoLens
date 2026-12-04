package com.motolens.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.motolens.app.data.model.MotorcycleModelRefDto
import com.motolens.app.util.Formatters
import com.motolens.app.util.MotorcycleModelMatcher
import com.motolens.app.util.ResolvedVehicleSelection

/**
 * Input hibrida Merek & Tipe/Model Motor (Dropdown Saran Master + Bebas Ketik Sendiri).
 * Digunakan baik pada layar Form Inspeksi maupun layar Terbitkan Listing agar konsisten.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HybridVehicleModelInput(
    models: List<MotorcycleModelRefDto>,
    brandValue: String,
    modelValue: String,
    onBrandChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var brandExpanded by remember { mutableStateOf(false) }
    var modelExpanded by remember { mutableStateOf(false) }

    val filteredBrands = remember(models, brandValue) {
        MotorcycleModelMatcher.filterBrands(models, brandValue)
    }
    val filteredModels = remember(models, brandValue, modelValue) {
        MotorcycleModelMatcher.filterModelsForBrand(models, brandValue, modelValue)
    }
    val resolved: ResolvedVehicleSelection = remember(models, brandValue, modelValue) {
        MotorcycleModelMatcher.resolveSelection(models, brandValue, modelValue)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Merek Motor — Editable Dropdown (Pilih atau Ketik Bebas)
        ExposedDropdownMenuBox(
            expanded = brandExpanded && filteredBrands.isNotEmpty(),
            onExpandedChange = { brandExpanded = it }
        ) {
            OutlinedTextField(
                value = brandValue,
                onValueChange = { next ->
                    onBrandChange(next)
                    brandExpanded = true
                },
                label = { Text("Merek Motor (Pilih atau Ketik Bebas)") },
                placeholder = { Text("Contoh: Honda, Yamaha, Polytron, Royal Enfield") },
                singleLine = true,
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(
                        expanded = brandExpanded && filteredBrands.isNotEmpty()
                    )
                },
                modifier = Modifier
                    .menuAnchor(MenuAnchorType.PrimaryEditable)
                    .fillMaxWidth()
            )

            ExposedDropdownMenu(
                expanded = brandExpanded && filteredBrands.isNotEmpty(),
                onDismissRequest = { brandExpanded = false }
            ) {
                filteredBrands.forEach { brandOption ->
                    DropdownMenuItem(
                        text = { Text(brandOption, fontWeight = FontWeight.SemiBold) },
                        onClick = {
                            onBrandChange(brandOption)
                            brandExpanded = false
                        }
                    )
                }
            }
        }

        // 2. Tipe / Model Motor — Editable Dropdown (Pilih atau Ketik Bebas)
        ExposedDropdownMenuBox(
            expanded = modelExpanded && filteredModels.isNotEmpty(),
            onExpandedChange = { modelExpanded = it }
        ) {
            OutlinedTextField(
                value = modelValue,
                onValueChange = { next ->
                    onModelChange(next)
                    modelExpanded = true
                },
                label = { Text("Tipe / Model Motor (Pilih atau Ketik Bebas)") },
                placeholder = { Text("Contoh: Genio, Stylo 160, Fox-R Electric") },
                singleLine = true,
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(
                        expanded = modelExpanded && filteredModels.isNotEmpty()
                    )
                },
                modifier = Modifier
                    .menuAnchor(MenuAnchorType.PrimaryEditable)
                    .fillMaxWidth()
            )

            ExposedDropdownMenu(
                expanded = modelExpanded && filteredModels.isNotEmpty(),
                onDismissRequest = { modelExpanded = false }
            ) {
                filteredModels.forEach { modelOption ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(
                                    text = "${modelOption.brand} ${modelOption.modelName}",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "${modelOption.engineCc}cc • Standar ${Formatters.formatRupiah(modelOption.standardPrice)}",
                                    fontSize = 11.sp,
                                    color = Color(0xFF64748B)
                                )
                            }
                        },
                        onClick = {
                            onBrandChange(modelOption.brand)
                            onModelChange(modelOption.modelName)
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
                        text = "Cocok Referensi Master (#${matched.id}): ${matched.brand} ${matched.modelName} (${matched.engineCc}cc) • Harga Standar ${Formatters.formatRupiah(matched.standardPrice)}",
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
