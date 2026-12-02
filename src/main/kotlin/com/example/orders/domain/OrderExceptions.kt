package com.example.orders.domain

/**
 * Raised when an order transition is not allowed: confirming something that is
 * not PENDING or has no items, cancelling a SHIPPED or CANCELLED order.
 *
 * Lab 6 maps this to HTTP 409; Lab 4 only needs the exception.
 */
class InvalidOrderStateException(message: String) : IllegalStateException(message)
