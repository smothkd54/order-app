package com.example.api

import com.example.orders.domain.Order
import kotlinx.serialization.Serializable

@Serializable
data class RegisterCustomerRequest(val name: String, val email: String)

@Serializable
data class CustomerResponse(val id: String, val name: String, val email: String)

@Serializable
data class OrderItemRequest(val productId: String, val quantity: Int)

@Serializable
data class PlaceOrderRequest(val customerId: String, val items: List<OrderItemRequest>)

@Serializable
data class OrderItemResponse(val productId: String, val quantity: Int, val unitPrice: String)

@Serializable
data class OrderResponse(
    val id: String,
    val customerId: String,
    val status: String,
    val total: String,
    val items: List<OrderItemResponse>,
)

@Serializable
data class ErrorResponse(val error: String)

fun Order.toResponse() = OrderResponse(
    id = id.toString(),
    customerId = customerId.toString(),
    status = status.name,
    total = total.toPlainString(),
    items = items.map { OrderItemResponse(it.productId.toString(), it.quantity, it.unitPrice.toPlainString()) },
)
