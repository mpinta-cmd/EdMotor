package com.example.edmotor.online

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

private val contactPhonePattern = Regex("3[0-9]{9}|\\+[1-9][0-9]{6,14}")
private val whatsAppPackages = listOf("com.whatsapp", "com.whatsapp.w4b")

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

private fun Context.openContactIntent(intent: Intent): Boolean =
    try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
