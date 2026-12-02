package com.example.dao

import com.example.schema.CustomersDao
import org.jetbrains.exposed.v1.core.dao.id.EntityID
import org.jetbrains.exposed.v1.dao.java.UUIDEntity
import org.jetbrains.exposed.v1.dao.java.UUIDEntityClass
import java.util.UUID

/**
 * DAO entity from the syllabus's "Introduction to the DAO API" step.
 * The DSL repositories and this entity write to the same `customers` table.
 */
class CustomerEntity(id: EntityID<UUID>) : UUIDEntity(id) {
    companion object : UUIDEntityClass<CustomerEntity>(CustomersDao)

    var name by CustomersDao.name
    var email by CustomersDao.email
}
