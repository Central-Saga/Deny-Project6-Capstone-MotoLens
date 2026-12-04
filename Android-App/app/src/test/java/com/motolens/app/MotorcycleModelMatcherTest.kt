package com.motolens.app

import com.motolens.app.data.model.MotorcycleModelRefDto
import com.motolens.app.util.MotorcycleModelMatcher
import org.junit.Assert.*
import org.junit.Test

class MotorcycleModelMatcherTest {

    private val fullReferenceModels = listOf(
        MotorcycleModelRefDto(id = 7, brand = "Honda", modelName = "ADV 160", engineCc = 160, standardPrice = 36_500_000L),
        MotorcycleModelRefDto(id = 1, brand = "Honda", modelName = "Beat", engineCc = 110, standardPrice = 18_500_000L),
        MotorcycleModelRefDto(id = 10, brand = "Honda", modelName = "CB150R Streetfire", engineCc = 150, standardPrice = 31_500_000L),
        MotorcycleModelRefDto(id = 11, brand = "Honda", modelName = "CBR150R", engineCc = 150, standardPrice = 38_500_000L),
        MotorcycleModelRefDto(id = 3, brand = "Honda", modelName = "Genio", engineCc = 110, standardPrice = 20_000_000L),
        MotorcycleModelRefDto(id = 6, brand = "Honda", modelName = "PCX 160", engineCc = 160, standardPrice = 33_000_000L),
        MotorcycleModelRefDto(id = 9, brand = "Honda", modelName = "Revo", engineCc = 110, standardPrice = 16_500_000L),
        MotorcycleModelRefDto(id = 2, brand = "Honda", modelName = "Scoopy", engineCc = 110, standardPrice = 22_500_000L),
        MotorcycleModelRefDto(id = 8, brand = "Honda", modelName = "Supra X 125", engineCc = 125, standardPrice = 19_500_000L),
        MotorcycleModelRefDto(id = 4, brand = "Honda", modelName = "Vario 125", engineCc = 125, standardPrice = 23_500_000L),
        MotorcycleModelRefDto(id = 5, brand = "Honda", modelName = "Vario 160", engineCc = 160, standardPrice = 27_500_000L),
        MotorcycleModelRefDto(id = 24, brand = "Kawasaki", modelName = "KLX 150", engineCc = 150, standardPrice = 34_000_000L),
        MotorcycleModelRefDto(id = 25, brand = "Kawasaki", modelName = "Ninja 250", engineCc = 250, standardPrice = 68_000_000L),
        MotorcycleModelRefDto(id = 22, brand = "Suzuki", modelName = "GSX-R150", engineCc = 150, standardPrice = 35_500_000L),
        MotorcycleModelRefDto(id = 21, brand = "Suzuki", modelName = "Nex II", engineCc = 115, standardPrice = 19_500_000L),
        MotorcycleModelRefDto(id = 23, brand = "Suzuki", modelName = "Satria F150", engineCc = 150, standardPrice = 28_500_000L),
        MotorcycleModelRefDto(id = 17, brand = "Yamaha", modelName = "Aerox 155", engineCc = 155, standardPrice = 28_500_000L),
        MotorcycleModelRefDto(id = 16, brand = "Yamaha", modelName = "NMAX 155", engineCc = 155, standardPrice = 34_000_000L)
    )

    @Test
    fun `resolveSelection binds exact master id case-insensitively for Honda Genio`() {
        val resolved = MotorcycleModelMatcher.resolveSelection(
            models = fullReferenceModels,
            brandInput = "  honda ",
            modelInput = "genio "
        )

        assertEquals(3, resolved.motorcycleModelId)
        assertEquals("Honda", resolved.brand)
        assertEquals("Genio", resolved.modelName)
        assertFalse(resolved.isCustom)
        assertNotNull(resolved.matchedModel)
    }

    @Test
    fun `resolveSelection keeps custom brand and model with null id without falling back to id 1`() {
        val resolved = MotorcycleModelMatcher.resolveSelection(
            models = fullReferenceModels,
            brandInput = " Polytron ",
            modelInput = " Fox-R Electric "
        )

        assertNull(resolved.motorcycleModelId)
        assertEquals("Polytron", resolved.brand)
        assertEquals("Fox-R Electric", resolved.modelName)
        assertTrue(resolved.isCustom)
        assertNull(resolved.matchedModel)
    }

    @Test
    fun `suggestBrands keeps all 4 brands visible even when field already has exact match`() {
        val expectedBrands = listOf("Honda", "Kawasaki", "Suzuki", "Yamaha")

        // Saat ikon panah diketuk atau kolom baru difokuskan (isFiltering = false)
        assertEquals(
            expectedBrands,
            MotorcycleModelMatcher.suggestBrands(fullReferenceModels, "Honda", isFiltering = false)
        )
        // Saat teks kolom sudah exact-match dengan "Honda"
        assertEquals(
            expectedBrands,
            MotorcycleModelMatcher.suggestBrands(fullReferenceModels, "Honda", isFiltering = true)
        )
        // Saat user sedang mengetik kata kunci parsial baru -> lakukan filtering
        assertEquals(
            listOf("Yamaha"),
            MotorcycleModelMatcher.suggestBrands(fullReferenceModels, "yam", isFiltering = true)
        )
        // Saat user mengetik merek kustom baru -> saran kosong saat mengetik, namun tetap tampil semua saat panah diketuk
        assertTrue(
            MotorcycleModelMatcher.suggestBrands(fullReferenceModels, "Polytron", isFiltering = true).isEmpty()
        )
        assertEquals(
            expectedBrands,
            MotorcycleModelMatcher.suggestBrands(fullReferenceModels, "Polytron", isFiltering = false)
        )
    }

    @Test
    fun `suggestModelsForBrand shows all 11 Honda models on exact match or arrow click and filters on typing`() {
        // Saat kolom model sudah terisi exact-match ("ADV 160" atau "Beat"), tetap tampilkan 11 tipe Honda
        val allHondaOnExact = MotorcycleModelMatcher.suggestModelsForBrand(
            models = fullReferenceModels,
            brandInput = "Honda",
            modelQuery = "ADV 160",
            isFiltering = true
        )
        assertEquals(11, allHondaOnExact.size)

        val allHondaOnArrow = MotorcycleModelMatcher.suggestModelsForBrand(
            models = fullReferenceModels,
            brandInput = "Honda",
            modelQuery = "Stylo 160",
            isFiltering = false
        )
        assertEquals(11, allHondaOnArrow.size)

        // Saat user aktif mengetik kata kunci baru "vario" -> saring menjadi Vario 125 & Vario 160
        val filteredVario = MotorcycleModelMatcher.suggestModelsForBrand(
            models = fullReferenceModels,
            brandInput = "Honda",
            modelQuery = "vario",
            isFiltering = true
        )
        assertEquals(listOf("Vario 125", "Vario 160"), filteredVario.map { it.modelName })

        // Saat user mengetik tipe kustom di bawah merek Honda -> tidak memaksa fallback
        val customUnderHonda = MotorcycleModelMatcher.suggestModelsForBrand(
            models = fullReferenceModels,
            brandInput = "Honda",
            modelQuery = "Stylo 160",
            isFiltering = true
        )
        assertTrue(customUnderHonda.isEmpty())

        // Saat user mengetik merek kustom "Benelli" -> list saran model kosong
        val unknownBrandModels = MotorcycleModelMatcher.suggestModelsForBrand(
            models = fullReferenceModels,
            brandInput = "Benelli",
            modelQuery = "",
            isFiltering = false
        )
        assertTrue(unknownBrandModels.isEmpty())
    }
}
