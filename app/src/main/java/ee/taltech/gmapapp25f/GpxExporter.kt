package ee.taltech.gmapapp25f

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class GpxExporter(private val context: Context) {
    private val timeFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    suspend fun exportSession(
        session: SessionSummary,
        points: List<TrackPoint>,
        checkpoints: List<Checkpoint>
    ): Uri = withContext(Dispatchers.IO) {
        val gpxDir = File(context.cacheDir, "gpx")
        if (!gpxDir.exists()) {
            gpxDir.mkdirs()
        }
        val file = File(gpxDir, buildFileName(session))
        file.writeText(buildGpx(session, points, checkpoints), Charsets.UTF_8)
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    private fun buildFileName(session: SessionSummary): String {
        val base = sanitizeFileName(session.name).ifBlank { "session" }
        return "${base}_${session.id}.gpx"
    }

    private fun buildGpx(
        session: SessionSummary,
        points: List<TrackPoint>,
        checkpoints: List<Checkpoint>
    ): String {
        val builder = StringBuilder()
        builder.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        builder.append("<gpx version=\"1.1\" creator=\"GMapApp25f\" ")
            .append("xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        builder.append("  <metadata>\n")
        builder.append("    <name>").append(escapeXml(session.name)).append("</name>\n")
        builder.append("    <time>").append(formatTime(session.startTimeMs)).append("</time>\n")
        builder.append("  </metadata>\n")
        checkpoints.forEachIndexed { index, checkpoint ->
            builder.append("  <wpt lat=\"")
                .append(formatCoordinate(checkpoint.latitude))
                .append("\" lon=\"")
                .append(formatCoordinate(checkpoint.longitude))
                .append("\">\n")
            builder.append("    <name>")
                .append(escapeXml("CP ${index + 1}"))
                .append("</name>\n")
            builder.append("    <time>")
                .append(formatTime(checkpoint.timestampMs))
                .append("</time>\n")
            builder.append("  </wpt>\n")
        }
        builder.append("  <trk>\n")
        builder.append("    <name>").append(escapeXml(session.name)).append("</name>\n")
        builder.append("    <trkseg>\n")
        points.forEach { point ->
            builder.append("      <trkpt lat=\"")
                .append(formatCoordinate(point.latitude))
                .append("\" lon=\"")
                .append(formatCoordinate(point.longitude))
                .append("\">")
            builder.append("<time>")
                .append(formatTime(point.timestampMs))
                .append("</time></trkpt>\n")
        }
        builder.append("    </trkseg>\n")
        builder.append("  </trk>\n")
        builder.append("</gpx>\n")
        return builder.toString()
    }

    private fun formatTime(timestampMs: Long): String {
        return timeFormatter.format(Date(timestampMs))
    }

    private fun formatCoordinate(value: Double): String {
        return String.format(Locale.US, "%.6f", value)
    }

    private fun sanitizeFileName(name: String): String {
        return name.trim().replace(Regex("[^A-Za-z0-9._-]+"), "_")
    }

    private fun escapeXml(value: String): String {
        return value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }
}
