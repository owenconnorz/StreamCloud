package com.liskovsoft.youtubeapi.community

import android.util.Base64
import com.liskovsoft.sharedutils.mylogger.Log
import com.liskovsoft.youtubeapi.web.WebSession
import org.json.JSONObject
import java.io.IOException

/**
 * Reporting a comment, as youtube.com does it with the web sign-in: the comment's menu leads to
 * YouTube's form (its reasons are YouTube's, in the person's language), and choosing one files the
 * report. The TV comments have no such menu, so a video's comment is looked up on the web first.
 * Worker thread only.
 */
object CommentReport {
    internal const val PANEL = "PAabuse_report"
    private const val FLOW = "abuse_report_flow"
    private const val TAG = "CommentReport"

    /** YouTube answered, and didn't take the report. The message is its own words, to show as is. */
    class Refused(message: String) : IOException(message)

    class Reason internal constructor(@JvmField val text: String, internal val key: String, internal val command: JSONObject)

    class Form internal constructor(
        /** YouTube's note over the reasons, or empty. */
        @JvmField val note: String,
        @JvmField val reasons: List<Reason>,
        private val state: JSONObject,
    ) {
        /** Files the report. Returns YouTube's confirmation, or an empty text. */
        fun send(reason: Reason): String = confirmation(WebSession.post("flow", request(reason)))

        internal fun request(reason: Reason): JSONObject {
            val state = JSONObject(state.toString())
            state.getJSONObject("abuseReportFlowState").put("reasonKey", reason.key)
                .put("navigationEnabled", true).put("isReportFormDirty", true)
                .put("navigationCommand", reason.command)
            return JSONObject().put("flowId", FLOW).put("targetId", FLOW).put("flowState", state)
                .put("flowStateEntityKey", state.optString("key"))
        }
    }

    /** The form for a comment on [videoId], or (null) on a post whose comments were loaded signed in. */
    @JvmStatic
    fun open(videoId: String?, commentId: String): Form {
        if (videoId != null) {
            val page = WebSession.post("next", JSONObject().put("videoId", videoId).put("params", linkParams(commentId)))
            val token = PostCommentsParser.commentsToken(page) ?: throw IOException("No comments on this video")
            PostCommentsParser.readReportParams(WebSession.post("next", JSONObject().put("continuation", token)))
        }
        val params = PostCommentsParser.reportParams[commentId] ?: throw IOException("This comment has no report form")
        return parseForm(WebSession.post("get_panel", JSONObject().put("panelId", PANEL).put("params", params)))
    }

    /** What a link to one comment (&lc=) asks the watch page for: field 15, the comment's id. */
    internal fun linkParams(commentId: String): String {
        val id = commentId.toByteArray()
        require(id.size < 128) // one length byte
        return Base64.encodeToString(byteArrayOf(0x7a, id.size.toByte()) + id, Base64.URL_SAFE or Base64.NO_WRAP)
    }

    internal fun parseForm(panel: JSONObject): Form {
        val reasons = ArrayList<Reason>()
        var note = ""
        var state: JSONObject? = null
        PostCommentsParser.walk(panel) { node ->
            node.optJSONObject("reportFormReasonSelectPageViewModel")?.let { note = text(it.opt("bodyText")) }
            node.optJSONObject("flowStateEntity")?.takeIf { it.has("abuseReportFlowState") }?.let { state = it }
            node.optJSONObject("radioButtonItemViewModel")?.let {
                val command = it.optJSONObject("command")
                val label = text(it.opt("text"))
                if (command != null && label.isNotEmpty()) reasons.add(Reason(label, it.optString("key"), command))
            }
        }
        val found = state
        if (found == null || reasons.isEmpty()) throw IOException("Unknown report form")
        return Form(note, reasons, found)
    }

    /** Only YouTube's confirmation page means the report was taken. */
    internal fun confirmation(answer: JSONObject): String {
        var page: JSONObject? = null
        var refusal = ""
        PostCommentsParser.walk(answer) { node ->
            node.optJSONObject("reportFormConfirmationPageViewModel")?.let { page = it }
            node.optJSONObject("notificationActionRenderer")?.let { refusal = text(it.opt("responseText")) }
        }
        page?.let { return text(it.opt("confirmationHeader")).ifEmpty { text(it.opt("confirmationText")) } }
        Log.e(TAG, "no confirmation, answer has: %s", answer.keys().asSequence().toList())
        throw Refused(refusal)
    }

    private fun text(node: Any?): String = when (node) {
        is String -> node
        is JSONObject -> node.optString("content").ifEmpty {
            val runs = node.optJSONArray("runs")
            (0 until (runs?.length() ?: 0)).joinToString("") { runs!!.optJSONObject(it)?.optString("text").orEmpty() }
        }
        else -> ""
    }.trim()
}
