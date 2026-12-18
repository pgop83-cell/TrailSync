package com.trailsync.nativo

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Registro de diagnóstico en memoria (las últimas 3000 líneas), para enviarlo si algo falla. */
object AppLog {
    private const val MAX = 3000
    private val lines = ArrayDeque<String>()
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.ROOT)

    @Synchronized
    fun log(tag: String, msg: String) {
        lines.addLast("${fmt.format(Date())} [$tag] $msg")
        while (lines.size > MAX) lines.removeFirst()
    }

    @Synchronized
    fun dump(): String = lines.joinToString("\n")

    @Synchronized
    fun size() = lines.size
}
