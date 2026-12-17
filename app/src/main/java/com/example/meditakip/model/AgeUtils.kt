package com.example.meditakip.model

import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle

object AgeUtils {
    private val displayFormat: DateTimeFormatter =
        DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(ResolverStyle.STRICT)

    fun parse(iso: String): LocalDate? =
        try { LocalDate.parse(iso) } catch (_: DateTimeParseException) { null }

    fun ageOf(iso: String, today: LocalDate = LocalDate.now()): Int? =
        parse(iso)?.let { Period.between(it, today).years }

    /** Gelecekte olmayan ve 1900'den sonraki geçerli bir tarih mi? */
    fun isValidBirthDate(iso: String, today: LocalDate = LocalDate.now()): Boolean {
        val d = parse(iso) ?: return false
        return !d.isAfter(today) && d.year >= 1900
    }

    /** 18 yaş altı: çocuk, 65 ve üstü: yaşlı, diğer: normal */
    fun suggestedMode(iso: String, today: LocalDate = LocalDate.now()): ProfileMode {
        val age = ageOf(iso, today) ?: return ProfileMode.NORMAL
        return when {
            age < 18 -> ProfileMode.CHILD
            age >= 65 -> ProfileMode.ELDERLY
            else -> ProfileMode.NORMAL
        }
    }

    /** Ekranda yazılan "gg.aa.yyyy" metnini "yyyy-MM-dd"ye çevirir; geçersizse null. */
    fun displayToIso(text: String): String? =
        try { LocalDate.parse(text.trim(), displayFormat).toString() }
        catch (_: DateTimeParseException) { null }

    fun isoToDisplay(iso: String): String = parse(iso)?.format(displayFormat).orEmpty()
}