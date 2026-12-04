package com.motolens.app

import com.motolens.app.data.model.MotorcycleModelRefDto
import com.motolens.app.util.MotorcycleModelMatcher
import org.junit.Assert.*
import org.junit.Test

class MotorcycleModelMatcherTest {

    private val sampleModels = listOf(
        MotorcycleModelRefDto(id = 1, brand = "Honda", modelName = "Beat", engineCc = 110, standardPrice = 18_500_000L),
        MotorcycleModelRefDto(id = 2, brand = "Honda", modelName = "Scoopy", engineCc = 110, standardPrice = 22_500_000L),
        MotorcycleModelRefDto(id = 3, brand = "Honda", modelName = "Genio", engineCc = 110, standardPrice = 20_000_000L),
        MotorcycleModelRefDto(id = 16, brand = "Yamaha", modelName = "NMAX 155", engineCc = 155, standardPrice = 34_000_000L)
    )

    @Test
    fun `resolveSelection binds exact master id case-insensitively for Honda Genio`() {
        val resolved = MotorcycleModelMatcher.resolveSelection(
            models = sampleModels,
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
            models = sampleModels,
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
    fun `filterModelsForBrand scopes models by selected brand and search term`() {
        val hondaModels = MotorcycleModelMatcher.filterModelsForBrand(sampleModels, "Honda", "gen")
        assertEquals(1, hondaModels.size)
        assertEquals(3, hondaModels.first().id)

        val unknownBrandModels = MotorcycleModelMatcher.filterModelsForBrand(sampleModels, "Benelli", "")
        assertTrue(unknownBrandModels.isEmpty())
    }
}
