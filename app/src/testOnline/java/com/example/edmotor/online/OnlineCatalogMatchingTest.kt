package com.example.edmotor.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineCatalogMatchingTest {
    private val aveo = CatalogVehicle("Chevrolet", "Aveo")
    private val sail = CatalogVehicle("Chevrolet", "Sail")

    @Test
    fun findsBothAveoRadiatorsRegardlessOfWordOrderAndSpelling() {
        val products = indexCatalogProducts(listOf(
            part("Radiador Kaiten · Chevrolet Aveo con A/C"),
            part("Radiador Kapars · Chevrolet Aveo Emotion GT"),
            part("Radiador Cooling Xpert · Chevrolet Corsa")
        ))

        assertEquals(listOf("Kaiten", "Kapars"), products.filter { it.matchesWords("radiador aveo") }
            .map { it.product.name.split(" ")[1] })
        assertEquals(2, products.count { it.matchesWords(" ÁVEO,  RADIADOR ") })
        assertFalse(products.first().matchesWords("radiador aveo correa"))
    }

    @Test
    fun searchesDescriptionAndCategoryAndSupportsOfferTogetherWithOtherWords() {
        val part = part(
            name = "Filtro A-14616P",
            description = "Para Chevrolet Sail y Spark GT",
            category = "Aceites y lubricación"
        )
        val products = indexCatalogProducts(listOf(part, part.copy(promotionPriceCop = 17_000)))

        assertTrue(products.first().matchesWords("sail filtro lubricacion 14616p"))
        assertFalse(products.first().matchesWords("sail ofer"))
        assertTrue(products.last().matchesWords("ofer sail filtro"))
    }

    @Test
    fun yearRequiresAnExplicitApplicationForTheSelectedVehicle() {
        val products = indexCatalogProducts(listOf(
            part("Radiador Kaiten · Chevrolet Aveo con A/C", "Ref. 2012"),
            part("Motoventilador Isaka · Chevrolet Aveo Emotion GT", "Conjunto para Aveo Emotion GT 2008–2011."),
            part("Caja de dirección · Chevrolet Sail 2013–2020"),
            part("Farola derecha · Chevrolet Corsa", "Pieza para Corsa referenciada como modelo 2000.")
        ))

        assertEquals(setOf(aveo), products.first().vehicles)
        assertTrue(products.first().matchesVehicle(aveo, null))
        assertFalse(products.first().matchesVehicle(aveo, 2012))
        assertEquals(setOf(2008, 2009, 2010, 2011), products[1].yearsFor(aveo))
        assertTrue(products[1].matchesVehicle(aveo, 2008))
        assertTrue(products[1].matchesVehicle(aveo, 2011))
        assertFalse(products[1].matchesVehicle(aveo, 2012))
        assertFalse(products[1].matchesVehicle(sail, 2010))
        assertTrue(products[2].matchesVehicle(null, 2017))
        assertEquals(setOf(2000), products.last().yearsFor(CatalogVehicle("Chevrolet", "Corsa")))
    }

    @Test
    fun keepsSeparateModelsAndDoesNotExtendAnOpenEndedYear() {
        val products = indexCatalogProducts(listOf(
            part("Conjunto Aveo 2008-2011 y Sail 2014 a 2018"),
            part("Radiador Chevrolet Corsa", "Para Corsa que el proveedor identifica desde 1995."),
            part("Exploradora para Chevrolet Sail", "La ficha del proveedor parte del modelo 2012."),
            part("Filtro para Mazda 2"),
            part("Aceite 2 litros")
        ))

        assertEquals(setOf(aveo, sail), products.first().vehicles)
        assertTrue(products.first().matchesVehicle(aveo, 2009))
        assertTrue(products.first().matchesVehicle(sail, 2016))
        assertFalse(products.first().matchesVehicle(aveo, 2016))
        assertFalse(products.first().matchesVehicle(sail, 2009))
        assertEquals(setOf(1995), products[1].yearsFor(null))
        assertFalse(products[1].matchesVehicle(null, 2025))
        assertEquals(setOf(2012), products[2].yearsFor(sail))
        assertEquals(setOf(CatalogVehicle("Mazda", "2")), products[3].vehicles)
        assertTrue(products.last().vehicles.isEmpty())
    }

    private fun part(name: String, description: String = "", category: String = "Refrigeración") = OnlineProduct(
        id = 1,
        version = 0,
        name = name,
        description = description,
        category = category,
        priceCop = 20_000,
        promotionPriceCop = null,
        stock = 1,
        imagePath = null
    )
}
