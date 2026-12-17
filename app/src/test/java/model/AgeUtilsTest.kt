package com.example.meditakip.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AgeUtilsTest {
    private val today = LocalDate.of(2026, 12, 1)

    @Test
    fun cocukModu() =
        assertEquals(ProfileMode.CHILD, AgeUtils.suggestedMode("2015-05-10", today))

    @Test
    fun onYediYasHalaCocuk() =
        assertEquals(ProfileMode.CHILD, AgeUtils.suggestedMode("2008-12-02", today))

    @Test
    fun onSekizYasNormal() =
        assertEquals(ProfileMode.NORMAL, AgeUtils.suggestedMode("2008-12-01", today))

    @Test
    fun altmisBesYasYasli() =
        assertEquals(ProfileMode.ELDERLY, AgeUtils.suggestedMode("1961-12-01", today))

    @Test
    fun altmisDortYasNormal() =
        assertEquals(ProfileMode.NORMAL, AgeUtils.suggestedMode("1961-12-02", today))

    @Test
    fun gecersizTarihNormal() =
        assertEquals(ProfileMode.NORMAL, AgeUtils.suggestedMode("bozuk", today))

    @Test
    fun gozetimliKurali() {
        assertTrue(Profile(dogumTarihi = "2015-05-10").isSupervised)
        assertTrue(Profile(dogumTarihi = "1950-01-01").isSupervised)
        assertFalse(Profile(dogumTarihi = "1990-01-01").isSupervised)
    }

    @Test
    fun ekranFormatindanIsoya() {
        assertEquals("1990-03-15", AgeUtils.displayToIso("15.03.1990"))
        assertNull(AgeUtils.displayToIso("31.02.2020"))
        assertNull(AgeUtils.displayToIso("abc"))
    }

    @Test
    fun isoyaGoreEkranFormati() =
        assertEquals("15.03.1990", AgeUtils.isoToDisplay("1990-03-15"))

    @Test
    fun gecerliDogumTarihi() {
        assertTrue(AgeUtils.isValidBirthDate("1990-03-15", today))
        assertFalse(AgeUtils.isValidBirthDate("2030-01-01", today))
        assertFalse(AgeUtils.isValidBirthDate("1850-01-01", today))
    }
}