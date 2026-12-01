package com.example.edmotor.online

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import okhttp3.HttpUrl.Companion.toHttpUrl

private val contactPhonePattern = Regex("3[0-9]{9}|\\+[1-9][0-9]{6,14}")
private val whatsAppPackages = listOf("com.whatsapp", "com.whatsapp.w4b")
private val mapsSearchUrl = "https://www.google.com/maps/search/".toHttpUrl()

internal fun normalizeContactPhone(value: String): String? =
    value.filterNot { it.isWhitespace() || it in "-()" }.takeIf(contactPhonePattern::matches)

internal fun contactPhoneInInternationalFormat(value: String): String? =
    normalizeContactPhone(value)?.let { if (it.startsWith("+")) it else "+57$it" }

internal fun openAppointmentContact(context: Context, phone: String, viaWhatsApp: Boolean): Boolean {
    val international = contactPhoneInInternationalFormat(phone) ?: return false
    if (!viaWhatsApp) {
        return context.openContactIntent(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", international, null)))
    }
    val link = Uri.Builder().scheme("https").authority("wa.me").appendPath(international.removePrefix("+")).build()
    val intent = Intent(Intent.ACTION_VIEW, link)
    return whatsAppPackages.any { context.openContactIntent(Intent(intent).setPackage(it)) } ||
        context.openContactIntent(intent)
}

internal fun workshopMapUrl(address: String) = mapsSearchUrl.newBuilder()
    .addQueryParameter("api", "1")
    .addQueryParameter("query", address.trim())
    .build()

internal fun openWorkshopMap(context: Context, address: String): Boolean {
    if (address.isBlank()) return false
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(workshopMapUrl(address).toString()))
    return context.openContactIntent(Intent(intent).setPackage("com.google.android.apps.maps")) ||
        context.openContactIntent(intent)
}

private fun Context.openContactIntent(intent: Intent): Boolean =
    try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
