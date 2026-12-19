package com.omarchehab.topcase.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MonitorPickerTest {

    private val r = MonitorPicker()
    private val phone = DisplayInfo(id = 0, width = 1080, height = 2400, isDefault = true)

    @Test fun picksNonDefaultDisplay() {
        val monitor = DisplayInfo(id = 2, width = 1920, height = 1080, isDefault = false)
        assertEquals(monitor, r.pick(listOf(phone, monitor)))
    }

    @Test fun nullWhenOnlyDefaultPresent() {
        assertNull(r.pick(listOf(phone)))
    }

    @Test fun nullWhenEmpty() {
        assertNull(r.pick(emptyList()))
    }

    @Test fun picksFirstExternalWhenMultiple() {
        val first = DisplayInfo(id = 2, width = 1920, height = 1080, isDefault = false)
        val second = DisplayInfo(id = 3, width = 1280, height = 720, isDefault = false)
        assertEquals(first, r.pick(listOf(phone, first, second)))
    }
}
