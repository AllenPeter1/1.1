package com.allenpeter.dailytracker.domain

/** Minimal RFC 4180 CSV writer (quotes only when needed, doubles embedded quotes, CRLF line endings). */
object Csv {

    fun escape(field: String): String {
        val needsQuotes = field.any { it == ',' || it == '"' || it == '\n' || it == '\r' } ||
            field.startsWith(' ') || field.endsWith(' ')
        // Guard against spreadsheet formula injection from free-text notes.
        val safe = if (field.isNotEmpty() && field[0] in FORMULA_PREFIXES && field.toDoubleOrNull() == null) "'$field" else field
        return if (needsQuotes || safe != field) "\"" + safe.replace("\"", "\"\"") + "\"" else field
    }

    fun row(fields: List<String>): String = fields.joinToString(",") { escape(it) }

    fun build(header: List<String>, rows: List<List<String>>): String = buildString {
        // UTF-8 BOM so Excel shows ₹, €, Arabic and Tamil text correctly.
        append('﻿')
        append(row(header)).append("\r\n")
        rows.forEach { append(row(it)).append("\r\n") }
    }

    private val FORMULA_PREFIXES = setOf('=', '+', '-', '@')
}
