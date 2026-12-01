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

    @Test
    fun approximateMapOpensTheSavedLocalitySearch() {
        val address = "Buesaco nariño"
        val preview = OnlineWorkshopMapPreviewState(
            address = address,
            point = "1.384101,-77.156619",
            approximate = true
        )

        assertEquals(address, workshopMapUrl(preview.destinationFor(address)).queryParameter("query"))
    }

    @Test
    fun exactMapUsesOnlyThePointForTheCurrentAddress() {
        val address = "Carrera 5 # 10-21, Bogotá"
        val point = "4.60971,-74.08175"
        val preview = OnlineWorkshopMapPreviewState(address = address, point = point)

        assertEquals(point, preview.destinationFor(address))
        assertEquals("Buesaco nariño", preview.destinationFor("Buesaco nariño"))
    }
}
