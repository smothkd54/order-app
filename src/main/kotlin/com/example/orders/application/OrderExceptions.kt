package com.example.orders.application

import java.util.UUID

class OrderNotFoundException(val orderId: UUID) :
    NoSuchElementException("order $orderId not found")

class CustomerNotFoundException(val customerId: UUID) :
    NoSuchElementException("customer $customerId not found")

class ProductNotFoundException(val productId: UUID) :
    NoSuchElementException("product $productId not found")

/**
 * Lab 5: another writer updated the same order between this aggregate's read and
 * its conditional write. The expected version is the one the caller loaded.
 */
class OptimisticLockException(val orderId: UUID, val expectedVersion: Int) :
    RuntimeException("order $orderId was modified concurrently (expected version $expectedVersion)")
