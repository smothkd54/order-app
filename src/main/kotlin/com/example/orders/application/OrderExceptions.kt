package com.example.orders.application

import java.util.UUID

class OrderNotFoundException(val orderId: UUID) :
    NoSuchElementException("order $orderId not found")

class CustomerNotFoundException(val customerId: UUID) :
    NoSuchElementException("customer $customerId not found")

class ProductNotFoundException(val productId: UUID) :
    NoSuchElementException("product $productId not found")
