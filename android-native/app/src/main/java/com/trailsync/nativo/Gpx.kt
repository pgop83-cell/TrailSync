package com.trailsync.nativo

import java.io.StringReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource

data class GpxWaypoint(val lat: Double, val lon: Double, val name: String?)

data class GpxData(
    val name: String?,
    /** Cada segmento de track o ruta, en orden. */
    val segments: List<List<TrackPoint>>,
    val waypoints: List<GpxWaypoint>,
) {
    val allPoints: List<TrackPoint> get() = segments.flatten()
}

/** Lectura y escritura de GPX 1.1 (compatible con lo que exporta la PWA). */
object Gpx {
    const val NS_GARMIN = "http://www.garmin.com/xmlschemas/TrackPointExtension/v2"
    const val NS_MOTO = "urn:moto-telemetry:1"

    fun looksLikeGpx(text: String): Boolean =
        text.contains("<gpx") || text.contains("<trkpt") || text.contains("<rtept")

    /** La app no usa las extensiones al abrir una ruta; sin ellas, una salida larga con telemetría no llena la memoria. */
    fun parse(text: String): GpxData {
        val light = withoutExtensions(text)
        return if (light.length == text.length) parseXml(text) else runCatching { parseXml(light) }.getOrElse { parseXml(text) }
    }

    private fun withoutExtensions(text: String): String {
        val open = "<extensions>"; val close = "</extensions>"
        var from = text.indexOf(open)
        if (from < 0) return text
        val out = StringBuilder(text.length)
        var copied = 0
        while (from >= 0) {
            val end = text.indexOf(close, from)
            if (end < 0) break
            out.append(text, copied, from)
            copied = end + close.length
            from = text.indexOf(open, copied)
        }
        return out.append(text, copied, text.length).toString()
    }

    private fun parseXml(text: String): GpxData {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            // Un GPX no necesita DTD ni entidades externas: se desactivan (XXE)
            trySet { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            trySet { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            trySet { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            isExpandEntityReferences = false
        }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(text.trimStart('﻿', ' ', '\n', '\r', '\t'))))
        val root = doc.documentElement

        val segments = mutableListOf<List<TrackPoint>>()
        for (seg in root.elements("trkseg")) {
            val pts = seg.elements("trkpt").mapNotNull(::toPoint)
            if (pts.isNotEmpty()) segments += pts
        }
        for (rte in root.elements("rte")) {
            val pts = rte.elements("rtept").mapNotNull(::toPoint)
            if (pts.isNotEmpty()) segments += pts
        }
        val waypoints = root.elements("wpt").mapNotNull { el ->
            val p = toPoint(el) ?: return@mapNotNull null
            GpxWaypoint(p.lat, p.lon, el.childText("name"))
        }
        val name = root.elements("metadata").firstOrNull()?.childText("name")
            ?: root.elements("trk").firstOrNull()?.childText("name")
            ?: root.elements("rte").firstOrNull()?.childText("name")
        return GpxData(name, segments, waypoints)
    }

    /** Con qué se reconoce una salida grabada fuera de TrailSync. [share] es si se puede enseñar al grupo. */
    data class RideTag(val id: String, val mounted: Boolean, val share: Boolean)

    fun write(name: String, points: List<TrackPoint>, creator: String = "TrailSync", desc: String = "", ride: RideTag? = null, marks: List<Mark> = emptyList()): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"").append(esc(creator))
            .append("\" xmlns=\"http://www.topografix.com/GPX/1/1\"")
        val recorded = points.any { it.speed != null || it.course != null || it.accuracy != null || it.moto != null }
        if (recorded || marks.any { it.kind != null }) {
            sb.append(" xmlns:gpxtpx=\"").append(NS_GARMIN).append("\" xmlns:moto=\"").append(NS_MOTO).append('"')
        }
        sb.append(">\n")
        sb.append("  <metadata><name>").append(esc(name)).append("</name>")
        if (desc.isNotBlank()) sb.append("<desc>").append(esc(desc)).append("</desc>")
        sb.append("</metadata>\n")
        // Incidencias marcadas en marcha: puntos normales de GPX, antes del recorrido, que PlanRutero reconoce por el tipo
        val isoMark = isoFormat("")
        for (m in marks) {
            sb.append("  <wpt lat=\"").append(fmt(m.lat)).append("\" lon=\"").append(fmt(m.lon)).append("\"><time>").append(isoMark.format(Date(m.time)))
                .append("</time><name>Incidencia</name><type>incidencia</type>")
            m.kind?.let { sb.append("<extensions><moto:incident kind=\"").append(esc(it)).append("\"/></extensions>") }
            sb.append("</wpt>\n")
        }
        sb.append("  <trk><name>").append(esc(name)).append("</name>")
        // La inclinación se calibra sola en marcha; dónde va el móvil no se sabe y no se pone
        if (recorded) sb.append("<extensions><moto:recording version=\"1\" calibration=\"auto\"")
            .append(ride?.let { " id=\"${esc(it.id)}\" app=\"trailsync\" mounted=\"${if (it.mounted) 1 else 0}\" share=\"${if (it.share) 1 else 0}\"" } ?: "").append("/></extensions>")
        sb.append("<trkseg>\n")
        val iso = isoFormat("")
        val isoMs = isoFormat(".SSS")
        for (p in points) {
            sb.append("    <trkpt lat=\"").append(fmt(p.lat)).append("\" lon=\"").append(fmt(p.lon)).append("\">")
            p.ele?.let { sb.append("<ele>").append(String.format(Locale.ROOT, "%.1f", it)).append("</ele>") }
            p.time?.let { sb.append("<time>").append((if (it % 1000 == 0L) iso else isoMs).format(Date(it))).append("</time>") }
            extensions(sb, p)
            sb.append("</trkpt>\n")
        }
        sb.append("  </trkseg></trk>\n</gpx>\n")
        return sb.toString()
    }

    /**
     * Telemetría de un punto: velocidad y rumbo en la extensión de Garmin, que leen muchas aplicaciones, y el resto
     * en la nuestra, igual que Rodybook y PlanRutero. Lo que no se ha medido no se escribe.
     */
    private fun extensions(sb: StringBuilder, p: TrackPoint) {
        val garmin = StringBuilder()
        fun StringBuilder.tag(name: String, v: Double?, decimals: Int) {
            if (v != null && v.isFinite()) append('<').append(name).append('>').append(num(v, decimals)).append("</").append(name).append('>')
        }
        garmin.tag("gpxtpx:speed", p.speed?.toDouble(), 2)
        // Redondeado antes de dar la vuelta, para no escribir 360.0
        garmin.tag("gpxtpx:course", p.course?.let { Math.floorMod(Math.round(it * 10), 3600) / 10.0 }, 1)
        val moto = StringBuilder()
        moto.tag("moto:hAcc", p.accuracy?.toDouble(), 1)
        p.moto?.let { m ->
            moto.tag("moto:lean", m.motion.leanDeg, 1)
            moto.tag("moto:leanMax", m.motion.leanMaxDeg, 1)
            moto.tag("moto:yaw", m.motion.yawDegS, 1)
            moto.tag("moto:gMax", m.motion.gMax, 2)
            moto.tag("moto:accMin", m.motion.accMin, 1)
            moto.tag("moto:accMax", m.motion.accMax, 1)
            moto.tag("moto:rough", m.motion.roughG, 2)
            for (j in m.motion.jumps) moto.append("<moto:jump air=\"").append(num(j.airS, 2)).append("\" impact=\"").append(num(j.impactG, 1)).append("\"/>")
            moto.tag("moto:rpm", m.rpm, 0)
            moto.tag("moto:throttle", m.throttle, 0)
            moto.tag("moto:gear", m.gear?.toDouble(), 0)
        }
        if (garmin.isEmpty() && moto.isEmpty()) return
        sb.append("<extensions>")
        if (garmin.isNotEmpty()) sb.append("<gpxtpx:TrackPointExtension>").append(garmin).append("</gpxtpx:TrackPointExtension>")
        if (moto.isNotEmpty()) sb.append("<moto:telemetry>").append(moto).append("</moto:telemetry>")
        sb.append("</extensions>")
    }

    private fun num(v: Double, decimals: Int) = String.format(Locale.ROOT, "%.${decimals}f", v).let { if (it.startsWith("-") && it.none { c -> c in '1'..'9' }) it.drop(1) else it }

    private fun toPoint(el: Element): TrackPoint? {
        val lat = el.getAttribute("lat").toDoubleOrNull() ?: return null
        val lon = el.getAttribute("lon").toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        val ele = el.childText("ele")?.toDoubleOrNull()
        val time = el.childText("time")?.let(::parseTime)
        return TrackPoint(lat, lon, ele, time)
    }

    private fun parseTime(s: String): Long? {
        val patterns = listOf("yyyy-MM-dd'T'HH:mm:ss.SSSX", "yyyy-MM-dd'T'HH:mm:ssX", "yyyy-MM-dd'T'HH:mm:ss")
        for (p in patterns) {
            try {
                val f = SimpleDateFormat(p, Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
                return f.parse(s.trim())?.time
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun isoFormat(ms: String) = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss$ms'Z'", Locale.ROOT).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    private fun fmt(d: Double) = String.format(Locale.ROOT, "%.7f", d)

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun Element.elements(localName: String): List<Element> {
        val nodes = getElementsByTagNameNS("*", localName)
        val out = ArrayList<Element>(nodes.length)
        for (i in 0 until nodes.length) out += nodes.item(i) as Element
        return out
    }

    private fun Element.childText(localName: String): String? {
        val kids = childNodes
        for (i in 0 until kids.length) {
            val n = kids.item(i)
            if (n is Element && (n.localName ?: n.nodeName) == localName) return n.textContent?.trim()?.ifEmpty { null }
        }
        return null
    }

    private inline fun trySet(block: () -> Unit) {
        try { block() } catch (_: Exception) { }
    }
}
