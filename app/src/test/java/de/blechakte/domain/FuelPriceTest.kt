package de.blechakte.domain

import de.blechakte.domain.fuelprice.FuelGrade
import de.blechakte.domain.fuelprice.Station
import de.blechakte.domain.fuelprice.StationChoice
import de.blechakte.domain.fuelprice.StationLookup
import de.blechakte.domain.fuelprice.TankerkoenigParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FuelPriceTest {
    private fun found(json: String): List<Station> {
        val r = TankerkoenigParser.parse(json, 42L)
        return (r as StationLookup.Found).stations
    }

    private fun one(fields: String): Station =
        found("""{"ok":true,"stations":[{"id":"x","name":"N","dist":1.0,$fields}]}""").single()

    private fun st(dist: Double, open: Boolean = true, prices: Map<FuelGrade, Long> = emptyMap()) =
        Station("i$dist", "Aral", "", dist, open, prices)

    private val sample = """
        {"ok":true,"license":"CC BY 4.0","data":"MTS-K","status":"ok","stations":[
         {"id":"b","name":"ARAL BERLIN","brand":"ARAL","street":"HAUPTSTRASSE","place":"BERLIN","lat":1,"lng":2,"dist":2.5,
          "diesel":1.659,"e5":1.759,"e10":1.739,"isOpen":true,"houseNumber":"5","postCode":10115},
         {"id":"a","name":"TOTAL BERLIN","brand":"TOTAL","street":"MARGARETE-SOMMER-STR.","place":"BERLIN","lat":52.5,"lng":13.4,
          "dist":1.1,"diesel":1.109,"e5":1.339,"e10":1.319,"isOpen":true,"houseNumber":"2","postCode":10407}]}
    """

    @Test fun `beispielantwort wird gelesen und nach entfernung sortiert`() {
        val r = TankerkoenigParser.parse(sample, 42L) as StationLookup.Found
        assertEquals(42L, r.fetchedAtMillis)
        assertEquals(listOf("a", "b"), r.stations.map { it.id })
        val a = r.stations[0]
        assertEquals("Total", a.name)
        assertEquals("Margarete-Sommer-Str. 2, 10407 Berlin", a.address)
        assertEquals(1.1, a.distanceKm, 0.0)
        assertEquals(mapOf(FuelGrade.DIESEL to 1109L, FuelGrade.E5 to 1339L, FuelGrade.E10 to 1319L), a.pricesMilli)
        assertEquals("Hauptstrasse 5, 10115 Berlin", r.stations[1].address)
    }

    @Test fun `preise werden sauber gerundet`() {
        val s = one(""""diesel":1.009,"e5":2.119,"e10":1.339""")
        assertEquals(1009L, s.pricesMilli[FuelGrade.DIESEL])
        assertEquals(2119L, s.pricesMilli[FuelGrade.E5])
        assertEquals(1339L, s.pricesMilli[FuelGrade.E10])
        assertEquals(1299L, one(""""e5":1.299""").pricesMilli[FuelGrade.E5])
        assertEquals(1700L, one(""""e5":1.7""").pricesMilli[FuelGrade.E5])
    }

    @Test fun `preis null false fehlend oder nicht positiv wird weggelassen`() {
        val s = one(""""diesel":null,"e5":false,"e10":0""")
        assertEquals(emptyMap<FuelGrade, Long>(), s.pricesMilli)
        assertEquals(emptyMap<FuelGrade, Long>(), one(""""e5":-1.2""").pricesMilli)
        assertEquals(setOf(FuelGrade.E10), one(""""e10":1.5""").pricesMilli.keys)
    }

    @Test fun `postleitzahl als zahl bekommt fuehrende null`() {
        assertEquals("01067 Dresden", one(""""place":"DRESDEN","postCode":1067""").address)
        assertEquals("01067 Dresden", one(""""place":"Dresden","postCode":"1067"""").address)
        assertEquals("10115 Berlin", one(""""place":"Berlin","postCode":"10115"""").address)
    }

    @Test fun `fehlende oder leere hausnummer`() {
        assertEquals("Hauptstr, 10115 Berlin", one(""""street":"Hauptstr","place":"Berlin","postCode":10115,"houseNumber":null""").address)
        assertEquals("Hauptstr, 10115 Berlin", one(""""street":"Hauptstr","place":"Berlin","postCode":10115,"houseNumber":""""").address)
        assertEquals("Hauptstr, 10115 Berlin", one(""""street":"Hauptstr","place":"Berlin","postCode":10115""").address)
        assertEquals("Hauptstr 3, 10115 Berlin", one(""""street":"Hauptstr","houseNumber":" 3 ","place":"Berlin","postCode":10115""").address)
    }

    @Test fun `leere marke faellt auf name zurueck`() {
        val json = """{"ok":true,"stations":[{"id":"1","name":"Freie Tankstelle Meier","brand":"","dist":1}]}"""
        assertEquals("Freie Tankstelle Meier", found(json).single().name)
    }

    @Test fun `marke ohne name genuegt und station ohne beides wird uebersprungen`() {
        val list = found(
            """{"ok":true,"stations":[{"id":"1","brand":"SHELL","dist":1},{"id":"2","name":" ","brand":"","dist":1},
            {"name":"X","dist":1},{"id":"4","name":"OK","dist":2}]}""",
        )
        assertEquals(listOf("1", "4"), list.map { it.id })
        assertEquals("Shell", list[0].name)
    }

    @Test fun `markenschreibweisen`() {
        fun brand(b: String) = found("""{"ok":true,"stations":[{"id":"1","name":"N","brand":"$b","dist":1}]}""").single().name
        assertEquals("Aral", brand("ARAL"))
        assertEquals("Total", brand("TOTAL"))
        assertEquals("Shell", brand("SHELL"))
        assertEquals("JET", brand("JET"))
        assertEquals("HEM", brand("HEM"))
        assertEquals("OMV", brand("OMV"))
        assertEquals("AVIA", brand("AVIA"))
        assertEquals("bft", brand("BFT"))
        assertEquals("bft", brand("bft"))
        assertEquals("Esso", brand("ESSO"))
        assertEquals("TotalEnergies", brand("TotalEnergies"))
        assertEquals("TotalEnergies", brand("TOTALENERGIES"))
        assertEquals("star", brand("STAR"))
        assertEquals("Q1", brand("Q1"))
        assertEquals("OIL!", brand("OIL!"))
        assertEquals("Agip Eni", brand("AGIP ENI"))
        assertEquals("Raiffeisen", brand("Raiffeisen"))
    }

    @Test fun `orts und strassenschreibweisen`() {
        fun addr(street: String, place: String) =
            one(""""street":"$street","place":"$place","postCode":60311,"houseNumber":"1"""").address
        assertEquals("Margarete-Sommer-Str. 1, 60311 Berlin", addr("MARGARETE-SOMMER-STR.", "BERLIN"))
        assertEquals("Hauptstr. 1, 60311 Frankfurt am Main", addr("Hauptstr.", "FRANKFURT AM MAIN"))
        assertEquals("Hauptstr. 1, 60311 Bad Homburg v.d. Höhe", addr("Hauptstr.", "BAD HOMBURG V.D. HÖHE"))
        assertEquals("Am Markt 1, 60311 Ulm", addr("AM MARKT", "ULM"))
        assertEquals("Straße der Einheit 1, 60311 Halle an der Saale", addr("STRAßE DER EINHEIT", "HALLE AN DER SAALE"))
        assertEquals("Münchner Str. 1, 60311 Würzburg", addr("MÜNCHNER STR.", "WÜRZBURG"))
        assertEquals("Hauptstr. 1, 60311 Frankfurt (Oder)", addr("Hauptstr.", "Frankfurt (Oder)"))
    }

    @Test fun `gemischte schreibweise bleibt unveraendert`() {
        assertEquals("Neustadt a.d. Weinstraße", one(""""place":"Neustadt a.d. Weinstraße"""").address)
        assertEquals("Am Dom 3, 50667 Köln", one(""""street":"Am Dom","houseNumber":"3","place":"Köln","postCode":50667""").address)
    }

    @Test fun `unbekannte felder und isOpen`() {
        val s = one(""""foo":{"bar":[1,2]},"isOpen":false""")
        assertEquals(false, s.isOpen)
        assertEquals(true, one(""""x":1""").isOpen)
    }

    @Test fun `ok false ist abgelehnt mit meldung`() {
        val r = TankerkoenigParser.parse("""{"ok":false,"message":"apikey nicht angegeben, falsch, oder im falschen Format"}""", 1L)
        assertEquals(
            StationLookup.Failed(StationLookup.Reason.REJECTED, "apikey nicht angegeben, falsch, oder im falschen Format"),
            r,
        )
    }

    @Test fun `kaputtes json oder fehlende stationsliste ist ungueltig`() {
        for (bad in listOf("", "nope", "{", "[]", """{"ok":true}""", """{"ok":true,"stations":null}""", """{"ok":true,"stations":{}}""")) {
            assertEquals(bad, StationLookup.Failed(StationLookup.Reason.INVALID_RESPONSE), TankerkoenigParser.parse(bad, 1L))
        }
    }

    @Test fun `leere stationsliste ist gefunden ohne treffer`() {
        assertEquals(StationLookup.Found(emptyList(), 7L), TankerkoenigParser.parse("""{"ok":true,"stations":[]}""", 7L))
    }

    @Test fun `sortierung nach entfernung`() {
        val list = found(
            """{"ok":true,"stations":[{"id":"c","name":"C","dist":3},{"id":"a","name":"A","dist":0.4},{"id":"b","name":"B","dist":1.2}]}""",
        )
        assertEquals(listOf("a", "b", "c"), list.map { it.id })
    }

    @Test fun `grades und defaultGrade`() {
        assertEquals(listOf(FuelGrade.DIESEL), StationChoice.gradesFor(FuelType.DIESEL))
        assertEquals(listOf(FuelGrade.E5, FuelGrade.E10), StationChoice.gradesFor(FuelType.PETROL))
        assertEquals(listOf(FuelGrade.E5, FuelGrade.E10), StationChoice.gradesFor(FuelType.HYBRID))
        assertEquals(listOf(FuelGrade.E5, FuelGrade.E10), StationChoice.gradesFor(FuelType.PLUGIN_HYBRID))
        assertEquals(emptyList<FuelGrade>(), StationChoice.gradesFor(FuelType.ELECTRIC))
        assertEquals(FuelGrade.E10, StationChoice.defaultGrade(FuelType.PETROL, FuelGrade.E10))
        assertEquals(FuelGrade.E5, StationChoice.defaultGrade(FuelType.PETROL, null))
        assertEquals(FuelGrade.E5, StationChoice.defaultGrade(FuelType.HYBRID, FuelGrade.DIESEL))
        assertEquals(FuelGrade.DIESEL, StationChoice.defaultGrade(FuelType.DIESEL, FuelGrade.E5))
        assertNull(StationChoice.defaultGrade(FuelType.ELECTRIC, FuelGrade.E5))
    }

    @Test fun `preselect nur bei genau einer nahen station`() {
        assertNull(StationChoice.preselect(emptyList()))
        assertNull(StationChoice.preselect(listOf(st(0.3), st(1.0))))
        val near = st(0.08)
        assertEquals(near, StationChoice.preselect(listOf(near, st(0.4))))
        assertNull(StationChoice.preselect(listOf(st(0.05), st(0.1))))
        val edge = st(0.15)
        assertEquals(edge, StationChoice.preselect(listOf(edge, st(0.151))))
        assertNull(StationChoice.preselect(listOf(st(0.151))))
    }

    @Test fun `label mit preis meter und kilometer`() {
        val s = st(0.123, prices = mapOf(FuelGrade.E5 to 1759L))
        assertEquals("Aral · 120 m · 1,759 €/l", StationChoice.label(s, FuelGrade.E5))
        assertEquals("Aral · 120 m · kein Preis", StationChoice.label(s, FuelGrade.DIESEL))
        assertEquals("Aral · 120 m · kein Preis", StationChoice.label(s, null))
        assertEquals("Aral · 1,2 km · kein Preis", StationChoice.label(st(1.24), FuelGrade.E5))
        assertEquals("Aral · 12,0 km · 1,009 €/l", StationChoice.label(st(12.0, prices = mapOf(FuelGrade.E10 to 1009L)), FuelGrade.E10))
        assertEquals("Aral · 0 m · kein Preis", StationChoice.label(st(0.0), null))
        assertEquals("Aral · 1,0 km · kein Preis", StationChoice.label(st(0.998), null))
    }

    @Test fun `label geschlossen`() {
        val s = st(0.5, open = false, prices = mapOf(FuelGrade.E10 to 1500L))
        assertEquals("Aral · 500 m · 1,500 €/l · geschlossen", StationChoice.label(s, FuelGrade.E10))
    }
}
