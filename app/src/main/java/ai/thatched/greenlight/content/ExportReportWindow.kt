package ai.thatched.greenlight.content

import ai.thatched.greenlight.core.designsystem.BrandTokens
import ai.thatched.greenlight.core.model.Review
import ai.thatched.greenlight.feature.report.BuildIssueMarkdown
import ai.thatched.greenlight.core.model.ReviewStatus
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private val Brand = BrandTokens.Dark

/** Export row: one GitHub issue per stamped review, sent through our Worker (the token never reaches the headset). */
@Composable
fun ExportReportWindow(count: Int, status: String, onExport: () -> Unit, buttonModifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            buttonModifier
                .background(Color(if (count > 0) Brand.accent else Brand.line), RoundedCornerShape(12.dp))
                .pointerInput(Unit) { detectTapGestures { onExport() } }
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            BasicText("Export $count issue${if (count == 1) "" else "s"}", style = TextStyle(Color(if (count > 0) Brand.bg else Brand.muted), 16.sp))
        }
        BasicText(status, style = TextStyle(Color(Brand.muted), 14.sp), modifier = Modifier.padding(start = 14.dp))
    }
}

/** Blocking POST of one review to the Worker route; call off the main thread. Returns (http status, issue number or -1). */
object IssueExporter {
    fun post(endpoint: String, review: Review): Pair<Int, Int> {
        val draft = BuildIssueMarkdown.build(review)
        val verdict = (review.status as? ReviewStatus.Stamped)?.verdict?.label ?: return 0 to -1
        val payload = JSONObject()
            .put("asset", review.asset.name)
            .put("verdict", verdict)
            .put("title", draft.title)
            .put("body", draft.body)
            .put("labels", JSONArray(draft.labels))
            .toString().toByteArray()
        val c = URL(endpoint).openConnection() as HttpURLConnection
        return try {
            c.requestMethod = "POST"
            c.connectTimeout = 5000
            c.readTimeout = 10000
            c.doOutput = true
            c.setRequestProperty("content-type", "application/json")
            c.outputStream.use { it.write(payload) }
            val code = c.responseCode
            val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            code to (runCatching { JSONObject(text).optInt("number", -1) }.getOrDefault(-1))
        } finally {
            c.disconnect()
        }
    }
}
