package com.example.orders.domain

/**
 * The syllabus describes OrderStatus as a sealed class, but Exposed's
 * `enumerationByName` maps a real enum's constants by name. An enum is the
 * compatible choice and keeps the database column a plain VARCHAR(20).
 */
enum class OrderStatus {
    PENDING,
    CONFIRMED,
    SHIPPED,
    CANCELLED,
}
