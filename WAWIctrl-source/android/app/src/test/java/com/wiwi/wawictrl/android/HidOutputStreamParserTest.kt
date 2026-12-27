package com.wiwi.wawictrl.android

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.StringReader

class HidOutputStreamParserTest {
    @Test
    fun readsAdjacentJsonEventsWithoutNewlines() {
        val messages = mutableListOf<String>()
        val input = StringReader(
            """{"eventId":13,"deviceId":3,"message":"brace } and quote \""}{"eventId":6,"deviceId":3}"""
        )

        HidOutputStreamParser.consume(input, messages::add)

        assertEquals(
            listOf(
                """{"eventId":13,"deviceId":3,"message":"brace } and quote \""}""",
                """{"eventId":6,"deviceId":3}"""
            ),
            messages
        )
    }

    @Test
    fun preservesPlainDiagnosticLinesAlongsideJsonEvents() {
        val messages = mutableListOf<String>()
        val input = StringReader(
            """HID ready
{"eventId":13,"deviceId":3}
another diagnostic
"""
        )

        HidOutputStreamParser.consume(input, messages::add)

        assertEquals(
            listOf(
                "HID ready",
                """{"eventId":13,"deviceId":3}""",
                "another diagnostic"
            ),
            messages
        )
    }
}
