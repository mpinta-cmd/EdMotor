package com.example.edmotor.online

import java.text.Normalizer
import java.util.Locale

internal data class CatalogVehicle(val brand: String, val model: String)

internal class CatalogProductMatch(
    val product: OnlineProduct,
    private val searchText: String,
    private val vehicleYears: Map<CatalogVehicle, Set<Int>>
) {
    val vehicles: Set<CatalogVehicle> = vehicleYears.keys

    fun matchesWords(query: String): Boolean = matchesWords(catalogSearchTerms(query))

    fun matchesWords(terms: Set<String>): Boolean = terms.all { term ->
        term in searchText || (product.currentPriceCop < product.priceCop && "oferta".startsWith(term))
    }

    fun matchesVehicle(vehicle: CatalogVehicle?, year: Int?): Boolean = when {
        year != null -> year in yearsFor(vehicle)
        vehicle != null -> vehicle in vehicles
        else -> true
    }

    fun yearsFor(vehicle: CatalogVehicle?): Set<Int> = if (vehicle == null) {
        vehicleYears.values.flatten().toSet()
    } else {
        vehicleYears[vehicle].orEmpty()
    }
}

private val catalogAccents = Regex("\\p{M}+")
private val catalogWords = Regex("[\\p{L}\\p{N}]+")
private val applicationSentences = Regex("[.!?;](?=\\s)|[\\r\\n]+")
private val catalogYear = Regex("(?<![\\p{L}\\p{N}-])((?:19|20)[0-9]{2})(?:\\s*(?:[-‐‑‒–—−]|a(?:l)?)\\s*((?:19|20)[0-9]{2}))?(?![\\p{L}\\p{N}-])")

// Qualifiers between a model and an application year in the catalog's product text.
private val yearAfterModel = Regex(
    """(?:[\s,():/-]*(?:emotion|gt|family|evolution|sedan|vision|gyro|revolution|ix35|ii|[1-6][.][0-9]|modelos?|anos?|desde|referenciad[oa]\s+como|que\s+el\s+proveedor\s+identifica\s+desde))*[\s,():/-]*"""
)
private val standaloneModelYear = Regex("\\bparte\\s+del\\s+modelo\\s*$")

// Vehicle names explicitly used by the bundled products and the public catalog expansion.
private val catalogVehicleModels = listOf(
    CatalogVehicle("Chevrolet", "Aveo"),
    CatalogVehicle("Chevrolet", "Beat"),
    CatalogVehicle("Chevrolet", "Captiva"),
    CatalogVehicle("Chevrolet", "Corsa"),
    CatalogVehicle("Chevrolet", "Monza"),
    CatalogVehicle("Chevrolet", "Sail"),
    CatalogVehicle("Chevrolet", "Spark"),
    CatalogVehicle("Chevrolet", "Sprint"),
    CatalogVehicle("Hyundai", "Accent"),
    CatalogVehicle("Hyundai", "Sonata"),
    CatalogVehicle("Hyundai", "Tucson"),
    CatalogVehicle("Mazda", "2"),
    CatalogVehicle("Renault", "Clio"),
    CatalogVehicle("Renault", "Logan"),
    CatalogVehicle("Renault", "Sandero"),
    CatalogVehicle("Toyota", "Hilux")
).associateWith { vehicle ->
    val name = if (vehicle.model.all(Char::isDigit)) "${vehicle.brand} ${vehicle.model}" else vehicle.model
    Regex("(?<![\\p{L}\\p{N}])${Regex.escape(normalizeCatalogText(name))}(?![\\p{L}\\p{N}])")
}

private fun normalizeCatalogText(value: String): String =
    Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(catalogAccents, "")

internal fun catalogSearchTerms(query: String): Set<String> =
    catalogWords.findAll(normalizeCatalogText(query)).map { it.value }.toSet()

internal fun indexCatalogProducts(products: List<OnlineProduct>): List<CatalogProductMatch> = products.map { product ->
    val title = normalizeCatalogText(product.name)
    val description = normalizeCatalogText(product.description)
    val searchText = catalogWords.findAll("$title ${normalizeCatalogText(product.category)} $description")
        .joinToString(" ") { it.value }
    CatalogProductMatch(product, searchText, applicationYears(title, description))
}

private data class CatalogVehicleMention(val vehicle: CatalogVehicle, val end: Int)

private fun applicationYears(title: String, description: String): Map<CatalogVehicle, Set<Int>> {
    val sentences = listOf(title) + description.split(applicationSentences)
    val mentionsBySentence = sentences.map { sentence ->
        catalogVehicleModels.flatMap { (vehicle, modelPattern) ->
            modelPattern.findAll(sentence).map { CatalogVehicleMention(vehicle, it.range.last + 1) }.toList()
        }.sortedBy { it.end }
    }
    val vehicleYears = mentionsBySentence.flatten().map(CatalogVehicleMention::vehicle).distinct()
        .associateWith { mutableSetOf<Int>() }

    sentences.zip(mentionsBySentence).forEach { (sentence, mentions) ->
        catalogYear.findAll(sentence).forEach { year ->
            val precedingMention = mentions.lastOrNull { it.end <= year.range.first }
            val vehicle = if (precedingMention != null) {
                val qualifier = sentence.substring(precedingMention.end, year.range.first)
                precedingMention.vehicle.takeIf { yearAfterModel.matches(qualifier) }
            } else {
                vehicleYears.keys.singleOrNull()?.takeIf {
                    standaloneModelYear.containsMatchIn(sentence.substring(0, year.range.first))
                }
            }
            if (vehicle != null) {
                val first = year.groupValues[1].toInt()
                val last = year.groupValues[2].toIntOrNull() ?: first
                // A lone reference year does not imply coverage of later model years.
                vehicleYears.getValue(vehicle).addAll(first..last)
            }
        }
    }
    return vehicleYears
}
