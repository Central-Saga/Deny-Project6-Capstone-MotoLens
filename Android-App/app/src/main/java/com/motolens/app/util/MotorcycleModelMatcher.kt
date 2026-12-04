package com.motolens.app.util

import com.motolens.app.data.model.MotorcycleModelRefDto

data class ResolvedVehicleSelection(
    val motorcycleModelId: Int?,
    val brand: String,
    val modelName: String,
    val matchedModel: MotorcycleModelRefDto?,
    val isCustom: Boolean
)

/**
 * Mencocokkan input hibrida (pilih dari saran atau ketik bebas) untuk Merek & Model/Tipe motor
 * terhadap daftar master referensi `/api/v1/motorcycle-models` secara case-insensitive.
 *
 * Jika cocok -> ikatkan `motorcycleModelId` referensi master.
 * Jika kustom (tidak ada di master) -> `motorcycleModelId = null` dan simpan teks `brand` + `modelName`
 * tanpa pernah memaksa fallback ke ID 1 (Honda Beat).
 */
object MotorcycleModelMatcher {

    fun distinctBrands(models: List<MotorcycleModelRefDto>): List<String> {
        return models
            .map { it.brand.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
    }

    fun filterBrands(models: List<MotorcycleModelRefDto>, query: String): List<String> {
        val brands = distinctBrands(models)
        val q = query.trim()
        if (q.isEmpty()) return brands
        return brands.filter { it.contains(q, ignoreCase = true) }
    }

    fun filterModelsForBrand(
        models: List<MotorcycleModelRefDto>,
        brandInput: String,
        modelQuery: String
    ): List<MotorcycleModelRefDto> {
        val cleanBrand = brandInput.trim()
        val cleanQuery = modelQuery.trim()

        val brandScoped = if (cleanBrand.isNotEmpty()) {
            val exactBrandMatches = models.filter { it.brand.trim().equals(cleanBrand, ignoreCase = true) }
            if (exactBrandMatches.isNotEmpty()) {
                exactBrandMatches
            } else {
                models.filter { it.brand.contains(cleanBrand, ignoreCase = true) }
            }
        } else {
            models
        }

        if (cleanQuery.isEmpty()) return brandScoped
        return brandScoped.filter {
            it.modelName.contains(cleanQuery, ignoreCase = true) ||
                it.displayTitle.contains(cleanQuery, ignoreCase = true)
        }
    }

    fun resolveSelection(
        models: List<MotorcycleModelRefDto>,
        brandInput: String,
        modelInput: String
    ): ResolvedVehicleSelection {
        val cleanBrand = brandInput.trim()
        val cleanModel = modelInput.trim()

        val matched = if (cleanBrand.isNotEmpty() && cleanModel.isNotEmpty()) {
            models.firstOrNull {
                it.brand.trim().equals(cleanBrand, ignoreCase = true) &&
                    it.modelName.trim().equals(cleanModel, ignoreCase = true)
            }
        } else {
            null
        }

        return if (matched != null) {
            ResolvedVehicleSelection(
                motorcycleModelId = matched.id,
                brand = matched.brand.trim(),
                modelName = matched.modelName.trim(),
                matchedModel = matched,
                isCustom = false
            )
        } else {
            ResolvedVehicleSelection(
                motorcycleModelId = null,
                brand = cleanBrand,
                modelName = cleanModel,
                matchedModel = null,
                isCustom = cleanBrand.isNotEmpty() || cleanModel.isNotEmpty()
            )
        }
    }
}
