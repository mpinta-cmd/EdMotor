package com.example.edmotor.online

import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

private val supplierPageHosts = setOf(
    "www.todorenaultmanizales.com",
    "filtroswilly.co", "www.filtroswilly.co",
    "genuineimports.net", "www.genuineimports.net",
    "osoriorepuestos.com", "www.osoriorepuestos.com",
    "incolca.com", "www.incolca.com"
)

private val supplierPhotoHosts = supplierPageHosts + setOf(
    "images.jumpseller.com", "cdnx.jumpseller.com", "cdn-productos.osoriorepuestos.com"
)

internal fun supplierProductPage(value: String?): HttpUrl? = supplierUrl(value, supplierPageHosts)

private fun supplierUrl(value: String?, allowedHosts: Set<String>): HttpUrl? =
    value?.toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.port == 443 && it.host in allowedHosts && it.username.isEmpty() &&
            it.password.isEmpty() && it.fragment == null
    }

internal object SupplierCatalogPhotos {
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    fun read(value: String, maxBytes: Int): ByteArray? {
        val url = supplierUrl(value, supplierPhotoHosts) ?: return null
        val request = Request.Builder().url(url).header("Accept", "image/jpeg,image/webp,image/png").build()
        return client.newCall(request).execute().use { response ->
            val body = response.body ?: return@use null
            if (!response.isSuccessful || body.contentType()?.type != "image" ||
                body.contentLength() > maxBytes
            ) return@use null
            body.byteStream().readWithin(maxBytes)
        }
    }
}
