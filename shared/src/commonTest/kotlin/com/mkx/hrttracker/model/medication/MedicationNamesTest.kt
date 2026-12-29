package com.mkx.hrttracker.model.medication

import com.mkx.hrttracker.shared.readTestFixtureText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class MedicationNamesTest {
    @Test
    fun namesAreWrittenAsAndroidStoredThem() {
        val cases = Json.parseToJsonElement(readTestFixtureText("medicine/names.json"))
            .jsonObject.getValue("names").jsonArray.map { it.jsonObject }
        assertEquals(
            cases.map { it.getValue("stored").jsonPrimitive.content },
            cases.map { normalizeCustomMedicationName(it.getValue("typed").jsonPrimitive.content) },
        )
    }

    @Test
    fun aBlankDisplayNameIsNotInTheKey() {
        assertEquals("C|X", identityKeyWithDisplayName("C|X", null))
        assertEquals("C|X", identityKeyWithDisplayName("C|X", " \u3000"))
        assertEquals("C|X|name=a b", identityKeyWithDisplayName("C|X", " A \u00a0B "))
    }
}
