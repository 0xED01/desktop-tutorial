package com.trailrec.app.export

import com.trailrec.app.data.PointEntity
import com.trailrec.app.data.TrackEntity
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object Gpx {
    private fun utc(ms: Long): String {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        return f.format(Date(ms))
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;")

    fun fileName(t: TrackEntity): String {
        val f = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US)
        return "Track_${f.format(Date(t.startTime))}.gpx"
    }

    /** 写出 GPX 1.1：WGS-84 原始坐标，带海拔与 UTC 时间，每一段一个 trkseg */
    fun write(t: TrackEntity, points: List<PointEntity>, out: OutputStream) {
        val w = out.bufferedWriter(Charsets.UTF_8)
        w.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        w.write("<gpx version=\"1.1\" creator=\"山野轨迹 TrailRecorder\" xmlns=\"http://www.topografix.com/GPX/1/1\" ")
        w.write("xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" ")
        w.write("xsi:schemaLocation=\"http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd\">\n")
        w.write("  <metadata>\n    <name>${esc(t.name)}</name>\n    <time>${utc(t.startTime)}</time>\n  </metadata>\n")
        w.write("  <trk>\n    <name>${esc(t.name)}</name>\n    <type>hiking</type>\n")
        var seg: Int? = null
        for (p in points) {
            if (p.segment != seg) {
                if (seg != null) w.write("    </trkseg>\n")
                w.write("    <trkseg>\n")
                seg = p.segment
            }
            w.write(String.format(Locale.US, "      <trkpt lat=\"%.7f\" lon=\"%.7f\">", p.lat, p.lon))
            if (p.alt != null) w.write(String.format(Locale.US, "<ele>%.1f</ele>", p.alt))
            w.write("<time>${utc(p.time)}</time>")
            w.write("</trkpt>\n")
        }
        if (seg != null) w.write("    </trkseg>\n")
        w.write("  </trk>\n</gpx>\n")
        w.flush()
    }
}
