package org.allpick.qrgenerator

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class QrHistoryItem(
    val id: Long,
    val type: QrType,
    val title: String,
    val payload: String,
    val fgHex: String,
    val bgHex: String,
    val dotStyle: DotStyle,
    val badge: String,
    val caption: String,
    val createdAtMs: Long
)

object QrHistoryStore {
    private const val PREFS_NAME = "allpick_qr_prefs"
    private const val KEY_HISTORY = "qr_history_v1"
    private const val MAX_ITEMS = 30

    fun load(context: Context): List<QrHistoryItem> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_HISTORY, null) ?: return emptyList()
        val list = mutableListOf<QrHistoryItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list.add(
                    QrHistoryItem(
                        id = o.optLong("id", i.toLong()),
                        type = QrType.fromCode(o.optString("type")),
                        title = o.optString("title", context.getString(R.string.default_qr_title)),
                        payload = o.optString("payload", ""),
                        fgHex = o.optString("fgHex", "#0F172A"),
                        bgHex = o.optString("bgHex", "#FFFFFF"),
                        dotStyle = DotStyle.fromCode(o.optString("dotStyle")),
                        badge = o.optString("badge", ""),
                        caption = o.optString("caption", ""),
                        createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                    )
                )
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return list
    }

    fun addOrUpdate(context: Context, item: QrHistoryItem): List<QrHistoryItem> {
        val current = load(context).toMutableList()
        current.removeAll { it.payload == item.payload && it.caption == item.caption && it.badge == item.badge }
        current.add(0, item)
        val trimmed = current.take(MAX_ITEMS)
        saveAll(context, trimmed)
        return trimmed
    }

    fun delete(context: Context, id: Long): List<QrHistoryItem> {
        val remaining = load(context).filterNot { it.id == id }
        saveAll(context, remaining)
        return remaining
    }

    private fun saveAll(context: Context, items: List<QrHistoryItem>) {
        val arr = JSONArray()
        for (it in items) {
            val o = JSONObject().apply {
                put("id", it.id)
                put("type", it.type.code)
                put("title", it.title)
                put("payload", it.payload)
                put("fgHex", it.fgHex)
                put("bgHex", it.bgHex)
                put("dotStyle", it.dotStyle.code)
                put("badge", it.badge)
                put("caption", it.caption)
                put("createdAtMs", it.createdAtMs)
            }
            arr.put(o)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_HISTORY, arr.toString())
            .apply()
    }

    fun formatTimestamp(ms: Long): String {
        val sdf = SimpleDateFormat("MM/dd HH:mm", Locale.getDefault())
        return sdf.format(Date(ms))
    }
}
