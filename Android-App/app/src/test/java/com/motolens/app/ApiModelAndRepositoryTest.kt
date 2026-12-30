package com.motolens.app

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.motolens.app.core.Formatters
import com.motolens.app.data.mapper.toDomain
import com.motolens.app.data.model.ApiResponse
import com.motolens.app.data.model.MotorcycleDetailDto
import com.motolens.app.data.model.MotorcycleModelRefDto
import com.motolens.app.domain.util.MotorcycleModelMatcher
import org.junit.Assert.*
import org.junit.Test

class ApiModelAndRepositoryTest {

    private val gson = Gson()

    @Test
    fun `normalizeBaseUrl ensures trailing api v1 slash and https default scheme`() {
        assertEquals(
            "https://10.0.2.2:8000/api/v1/",
            Formatters.normalizeBaseUrl("10.0.2.2:8000")
        )
        assertEquals(
            "https://demo-motolens.trycloudflare.com/api/v1/",
            Formatters.normalizeBaseUrl("https://demo-motolens.trycloudflare.com")
        )
        assertEquals(
            "http://192.168.1.25:8000/api/v1/",
            Formatters.normalizeBaseUrl("http://192.168.1.25:8000/api/v1")
        )
    }

    @Test
    fun `resolveMediaUrl rewrites localhost 8000 to active emulator or tunnel host`() {
        val rawUrl = "http://localhost:8000/storage/inspections/annotated_1.jpg"
        val resolvedEmulator = Formatters.resolveMediaUrl(rawUrl, "http://10.0.2.2:8000/api/v1/")
        assertEquals("http://10.0.2.2:8000/storage/inspections/annotated_1.jpg", resolvedEmulator)

        val resolvedTunnel = Formatters.resolveMediaUrl(
            rawUrl,
            "https://bali-motolens.trycloudflare.com/api/v1/"
        )
        assertEquals(
            "https://bali-motolens.trycloudflare.com/storage/inspections/annotated_1.jpg",
            resolvedTunnel
        )
    }

    @Test
    fun `Gson deserializes MotorcycleDetailDto and ExplainablePriceBreakdownDto accurately`() {
        val sampleJson = """
            {
              "success": true,
              "message": "Detail motor berhasil dimuat.",
              "data": {
                "id": 15,
                "title": "Honda PCX 160 ABS 2023 Mulus",
                "brand": "Honda",
                "model_name": "PCX 160",
                "category": "matic",
                "engine_cc": 160,
                "year": 2023,
                "odometer_km": 12000,
                "tax_status": "active",
                "seller_price": 27500000,
                "base_depreciated_price": 29000000,
                "ml_predicted_price": 28130000,
                "damage_penalty_percent": 3.0,
                "price_label": "good_deal",
                "condition_grade": "mulus",
                "location_address": "Denpasar Selatan, Bali",
                "status": "available",
                "moderation_status": "approved",
                "verification_status": "verified",
                "source_type": "android_camera",
                "is_camera_verified": true,
                "price_breakdown": {
                  "standard_price": 33000000,
                  "vehicle_year": 2023,
                  "vehicle_age_years": 3,
                  "age_depreciation_percent": 12.12,
                  "age_depreciation_amount": 4000000,
                  "odometer_km": 12000,
                  "odometer_penalty": 0,
                  "tax_status": "active",
                  "tax_penalty": 0,
                  "base_depreciated_price": 29000000,
                  "damage_penalty_percent": 3.0,
                  "ml_predicted_price": 28130000,
                  "seller_price": 27500000,
                  "price_label": "good_deal",
                  "condition_grade": "mulus",
                  "confidence_threshold": 0.35,
                  "model_version": "v2.0.0"
                },
                "inspection_certificate": {
                  "id": 99,
                  "certificate_number": "MTL-2026-00099",
                  "model_name": "YOLOv8n-ONNX",
                  "model_version": "v2.0.0",
                  "image_width": 640,
                  "image_height": 640,
                  "inference_time_ms": 48,
                  "detections": [
                    {
                      "class_name": "Scratch",
                      "confidence": 0.87,
                      "bbox": [110, 140, 220, 260]
                    }
                  ],
                  "counts": {
                    "scratch": 1,
                    "dent": 0,
                    "accident": 0,
                    "total": 1
                  }
                }
              }
            }
        """.trimIndent()

        val type = object : TypeToken<ApiResponse<MotorcycleDetailDto>>() {}.type
        val parsed: ApiResponse<MotorcycleDetailDto> = gson.fromJson(sampleJson, type)

        assertTrue(parsed.success)
        val detail = parsed.data
        assertNotNull(detail)
        assertEquals(15, detail!!.id)
        assertEquals("good_deal", detail.priceLabel)
        assertTrue(detail.isCameraVerified)

        val breakdown = detail.priceBreakdown
        assertNotNull(breakdown)
        assertEquals(33000000L, breakdown!!.standardPrice)
        assertEquals(28130000L, breakdown.mlPredictedPrice)
        assertEquals(3.0, breakdown.damagePenaltyPercent, 0.01)

        val cert = detail.inspectionCertificate
        assertNotNull(cert)
        assertEquals("MTL-2026-00099", cert!!.certificateNumber)
        assertEquals(1, cert.allDetections.size)
        val bbox = cert.allDetections.first().parsedBbox
        assertNotNull(bbox)
        assertEquals(110f, bbox!!.x1, 0.01f)
    }

    @Test
    fun `Gson deserializes full 25-model motorcycle-models response with empty meta object`() {
        val rawModelsJson = """
            {
              "success": true,
              "message": "Daftar model referensi berhasil diambil.",
              "data": [
                {"id":7,"brand":"Honda","model_name":"ADV 160","engine_cc":160,"category":"matic","standard_price":36500000,"base_price":36500000,"price_source":"OTR Bali 2026","price_reference_date":"2026-01-01","is_active":true,"created_at":"2026-01-01T00:00:00.000000Z","updated_at":"2026-01-01T00:00:00.000000Z"},
                {"id":1,"brand":"Honda","model_name":"Beat","engine_cc":110,"category":"matic","standard_price":18500000,"base_price":18500000,"price_source":"OTR Bali 2026","price_reference_date":"2026-01-01","is_active":true},
                {"id":10,"brand":"Honda","model_name":"CB150R Streetfire","engine_cc":150,"category":"sport","standard_price":31500000,"base_price":31500000,"is_active":true},
                {"id":11,"brand":"Honda","model_name":"CBR150R","engine_cc":150,"category":"sport","standard_price":38500000,"base_price":38500000,"is_active":true},
                {"id":3,"brand":"Honda","model_name":"Genio","engine_cc":110,"category":"matic","standard_price":20000000,"base_price":20000000,"is_active":true},
                {"id":6,"brand":"Honda","model_name":"PCX 160","engine_cc":160,"category":"matic","standard_price":33000000,"base_price":33000000,"is_active":true},
                {"id":9,"brand":"Honda","model_name":"Revo","engine_cc":110,"category":"bebek","standard_price":16500000,"base_price":16500000,"is_active":true},
                {"id":2,"brand":"Honda","model_name":"Scoopy","engine_cc":110,"category":"matic","standard_price":22500000,"base_price":22500000,"is_active":true},
                {"id":8,"brand":"Honda","model_name":"Supra X 125","engine_cc":125,"category":"bebek","standard_price":19500000,"base_price":19500000,"is_active":true},
                {"id":4,"brand":"Honda","model_name":"Vario 125","engine_cc":125,"category":"matic","standard_price":23500000,"base_price":23500000,"is_active":true},
                {"id":5,"brand":"Honda","model_name":"Vario 160","engine_cc":160,"category":"matic","standard_price":27500000,"base_price":27500000,"is_active":true},
                {"id":24,"brand":"Kawasaki","model_name":"KLX 150","engine_cc":150,"category":"trail","standard_price":34000000,"base_price":34000000,"is_active":true},
                {"id":25,"brand":"Kawasaki","model_name":"Ninja 250","engine_cc":250,"category":"sport","standard_price":68000000,"base_price":68000000,"is_active":true},
                {"id":22,"brand":"Suzuki","model_name":"GSX-R150","engine_cc":150,"category":"sport","standard_price":35500000,"base_price":35500000,"is_active":true},
                {"id":21,"brand":"Suzuki","model_name":"Nex II","engine_cc":115,"category":"matic","standard_price":19500000,"base_price":19500000,"is_active":true},
                {"id":23,"brand":"Suzuki","model_name":"Satria F150","engine_cc":150,"category":"bebek","standard_price":28500000,"base_price":28500000,"is_active":true},
                {"id":17,"brand":"Yamaha","model_name":"Aerox 155","engine_cc":155,"category":"matic","standard_price":28500000,"base_price":28500000,"is_active":true},
                {"id":14,"brand":"Yamaha","model_name":"Fazzio","engine_cc":125,"category":"matic","standard_price":23000000,"base_price":23000000,"is_active":true},
                {"id":15,"brand":"Yamaha","model_name":"Filano","engine_cc":125,"category":"matic","standard_price":27000000,"base_price":27000000,"is_active":true},
                {"id":13,"brand":"Yamaha","model_name":"Gear 125","engine_cc":125,"category":"matic","standard_price":19000000,"base_price":19000000,"is_active":true},
                {"id":18,"brand":"Yamaha","model_name":"Lexi LX 155","engine_cc":155,"category":"matic","standard_price":25500000,"base_price":25500000,"is_active":true},
                {"id":12,"brand":"Yamaha","model_name":"Mio M3 125","engine_cc":125,"category":"matic","standard_price":18000000,"base_price":18000000,"is_active":true},
                {"id":16,"brand":"Yamaha","model_name":"NMAX 155","engine_cc":155,"category":"matic","standard_price":34000000,"base_price":34000000,"is_active":true},
                {"id":20,"brand":"Yamaha","model_name":"R15 Connected","engine_cc":155,"category":"sport","standard_price":40000000,"base_price":40000000,"is_active":true},
                {"id":19,"brand":"Yamaha","model_name":"Vixion R","engine_cc":155,"category":"sport","standard_price":33500000,"base_price":33500000,"is_active":true}
              ],
              "meta": {}
            }
        """.trimIndent()

        val type = object : TypeToken<ApiResponse<List<MotorcycleModelRefDto>>>() {}.type
        val parsed: ApiResponse<List<MotorcycleModelRefDto>> = gson.fromJson(rawModelsJson, type)

        assertTrue(parsed.success)
        assertNotNull(parsed.meta)
        val models = parsed.data
        assertNotNull(models)
        assertEquals(25, models!!.size)

        val first = models.first()
        assertEquals(7, first.id)
        assertEquals("Honda", first.brand)
        assertEquals("ADV 160", first.modelName)
        assertEquals(36_500_000L, first.effectiveStandardPrice)
        assertEquals("OTR Bali 2026", first.priceSource)

        val domainModels = models.map { it.toDomain() }
        val brands = MotorcycleModelMatcher.distinctBrands(domainModels)
        assertEquals(listOf("Honda", "Kawasaki", "Suzuki", "Yamaha"), brands)

        val hondaModels = MotorcycleModelMatcher.suggestModelsForBrand(
            models = domainModels,
            brandInput = "Honda",
            modelQuery = "",
            isFiltering = false
        )
        assertEquals(11, hondaModels.size)
        assertEquals(
            listOf(
                "ADV 160",
                "Beat",
                "CB150R Streetfire",
                "CBR150R",
                "Genio",
                "PCX 160",
                "Revo",
                "Scoopy",
                "Supra X 125",
                "Vario 125",
                "Vario 160"
            ),
            hondaModels.map { it.modelName }
        )
    }
}
