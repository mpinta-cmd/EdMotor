package com.example.edmotor.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OnlineWorkshopMapTest {
    @Test
    fun workshopAddressWithNumberSignIsPassedAsTheEntireSearchQuery() {
        val address = "Carrera 5 # 10-21, Bogotá"
        val location = workshopMapUrl(address)

        assertEquals("https", location.scheme)
        assertEquals("www.google.com", location.host)
        assertEquals("/maps/search/", location.encodedPath)
        assertEquals("1", location.queryParameter("api"))
        assertEquals(address, location.queryParameter("query"))
        assertNull(location.fragment)
    }
}
