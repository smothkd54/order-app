package com.example.architecture

import com.tngtech.archunit.core.importer.ClassFileImporter
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses
import kotlin.test.Test

/**
 * The syllabus's alternative to `internal`: assert the boundaries with ArchUnit.
 *
 * `internal` cannot do this job here, because these are package-based modules
 * inside one Gradle module and `internal` is compilation-unit wide.
 */
class ModuleBoundariesTest {

    private val classes = ClassFileImporter().importPackages("com.example")

    @Test
    fun `customers must not depend on orders`() {
        noClasses()
            .that().resideInAPackage("..customers..")
            .should().dependOnClassesThat().resideInAPackage("..orders..")
            .because("customers.infrastructure must not depend on orders.domain")
            .check(classes)
    }

    @Test
    fun `orders domain and application must not depend on customers`() {
        noClasses()
            .that().resideInAPackage("..orders.domain..")
            .or().resideInAPackage("..orders.application..")
            .should().dependOnClassesThat().resideInAPackage("..customers..")
            .because("orders reaches customers only through the CustomerLookup port")
            .check(classes)
    }
}
