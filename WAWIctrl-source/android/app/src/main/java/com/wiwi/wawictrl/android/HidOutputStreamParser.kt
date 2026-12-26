package com.wiwi.wawictrl.android

import java.io.Reader

/**
 * /system/bin/hid writes UHID events as compact JSON objects without a trailing
 * newline. A readLine()-based consumer never sees those events until shutdown,
 * so frame objects by their braces while respecting quoted strings and escapes.
 */
internal object HidOutputStreamParser {
    fun consume(reader: Reader, onMessage: (String) -> Unit) {
        val buffer = StringBuilder()
        var depth = 0
        var inString = false
        var escaped = false

        while (true) {
            val value = reader.read()
            if (value < 0) break
            val ch = value.toChar()

            if (depth == 0) {
                if (ch == '{') {
                    buffer.setLength(0)
                    buffer.append(ch)
                    depth = 1
                    inString = false
                    escaped = false
                } else if (ch == '\n' || ch == '\r') {
                    if (buffer.isNotEmpty()) {
                        onMessage(buffer.toString())
                        buffer.setLength(0)
                    }
                } else {
                    buffer.append(ch)
                }
                continue
            }

            buffer.append(ch)
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            onMessage(buffer.toString())
                            buffer.setLength(0)
                        }
                    }
                }
            }
        }

        if (buffer.isNotEmpty()) onMessage(buffer.toString())
    }
}
