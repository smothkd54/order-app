package com.example.api

import com.example.orders.domain.Order
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.math.BigDecimal

@Serializable
data class RegisterCustomerRequest(val name: String, val email: String)

@Serializable
data class CustomerResponse(val id: String, val name: String, val email: String)

@Serializable
data class OrderItemRequest(val productId: String, val quantity: Int)

@Serializable
data class CreateOrderRequest(val customerId: String, val items: List<OrderItemRequest>)

@Serializable
data class UpdateOrderStatusRequest(val status: String)

@Serializable
data class LoginRequest(val username: String, val password: String)

@Serializable
data class LoginResponse(val token: String)

@Serializable
data class OrderItemResponse(val productId: String, val quantity: Int, val unitPrice: String)

/**
 * `total` stays a JSON string (`"592.50"`) so the exact decimal scale survives.
 * BigDecimal equality is scale-sensitive, and a JSON number would invite clients
 * to parse it as a double.
 */
object BigDecimalStringSerializer : KSerializer<BigDecimal> {
    override val descriptor =
        PrimitiveSerialDescriptor("BigDecimal", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: BigDecimal) =
        encoder.encodeString(value.toPlainString())

    override fun deserialize(decoder: Decoder): BigDecimal =
        BigDecimal(decoder.decodeString())
}

@Serializable
data class OrderResponse(
    val id: String,
    val customerId: String,
    val status: String,
    @Serializable(with = BigDecimalStringSerializer::class) val total: BigDecimal,
    val items: List<OrderItemResponse>,
)

@Serializable
data class ErrorResponse(val error: String, val details: List<String> = emptyList())

fun Order.toResponse() = OrderResponse(
    id = id.toString(),
    customerId = customerId.toString(),
    status = status.name,
    total = total,
    items = items.map { OrderItemResponse(it.productId.toString(), it.quantity, it.unitPrice.toPlainString()) },
)
