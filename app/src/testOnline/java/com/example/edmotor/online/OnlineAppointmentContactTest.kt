package com.example.edmotor.online

import com.google.gson.JsonParser
import okhttp3.RequestBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineAppointmentContactTest {
    @Test
    fun blankContactFieldsStayExplicitlyNullInABooking() {
        val payload = json(contactJsonBody(OnlineAppointmentWrite("test", 12, 345, "Diagnóstico", null, null)))

        assertTrue(payload.get("contactPhone").isJsonNull)
        assertTrue(payload.get("alternateContactPhone").isJsonNull)
    }

    @Test
    fun clearingTheAlternateInTheProfileKeepsThePrimaryPhone() {
        val payload = json(contactJsonBody(OnlineAccountProfileDetails("3105550143", null, null)))

        assertEquals("3105550143", payload.get("phone").asString)
        assertTrue(payload.get("alternatePhone").isJsonNull)
    }

    @Test
    fun localAndInternationalNumbersUseTheSameColombianRecipient() {
        assertEquals("+573105550143", contactPhoneInInternationalFormat("310 555 0143"))
        assertEquals("+573105550143", contactPhoneInInternationalFormat("+57 (310) 555-0143"))
        assertEquals("+12025550136", contactPhoneInInternationalFormat("+1 202-555-0136"))
        assertNull(contactPhoneInInternationalFormat("3105550143?text=m"))
    }

    private fun json(body: RequestBody) = Buffer().let { buffer ->
        body.writeTo(buffer)
        JsonParser.parseString(buffer.readUtf8()).asJsonObject
    }
}
