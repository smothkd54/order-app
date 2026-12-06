package com.example.api

import kotlinx.serialization.json.Json
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertTrue

class OrderResponseSerializationTest {

    @Test
    fun `total keeps its scale as a json string`() {
        val response = OrderResponse(
            id = "00000000-0000-4000-8000-000000000001",
            customerId = "00000000-0000-4000-8000-000000000002",
            status = "PENDING",
            total = BigDecimal("592.50"),
            items = emptyList(),
        )

        val json = Json.encodeToString(OrderResponse.serializer(), response)

        // BigDecimal equality is scale-sensitive: 592.5 must not replace 592.50.
        assertTrue(json.contains("\"total\":\"592.50\""), json)
    }
}
