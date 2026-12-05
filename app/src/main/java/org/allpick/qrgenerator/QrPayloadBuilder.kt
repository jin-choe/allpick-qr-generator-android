package org.allpick.qrgenerator

import android.content.Context
import java.net.URLEncoder

enum class QrType(val code: String, val label: String) {
    URL("url", "URL"),
    WIFI("wifi", "Wi-Fi"),
    VCARD("vcard", "vCard"),
    PHONE("phone", "Phone"),
    SMS("sms", "SMS"),
    EMAIL("email", "Email"),
    TEXT("text", "Text");

    fun localizedLabel(context: Context): String = when (this) {
        URL -> context.getString(R.string.type_url)
        WIFI -> context.getString(R.string.type_wifi)
        VCARD -> context.getString(R.string.type_vcard)
        PHONE -> context.getString(R.string.type_phone)
        SMS -> context.getString(R.string.type_sms)
        EMAIL -> context.getString(R.string.type_email)
        TEXT -> context.getString(R.string.type_text)
    }

    companion object {
        fun fromCode(code: String?): QrType =
            entries.firstOrNull { it.code == code } ?: URL
    }
}

enum class WifiSecurity(val code: String, val label: String) {
    WPA("WPA", "WPA/WPA2/WPA3"),
    WEP("WEP", "WEP"),
    NOPASS("nopass", "No Password")
}

object QrPayloadBuilder {

    fun buildUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    fun buildWifi(
        ssid: String,
        password: String,
        security: WifiSecurity = WifiSecurity.WPA,
        hidden: Boolean = false
    ): String {
        val cleanSsid = ssid.trim()
        if (cleanSsid.isEmpty()) return ""
        val escapedSsid = escapeWifi(cleanSsid)
        val escapedPass = if (security == WifiSecurity.NOPASS) "" else escapeWifi(password)
        val hFlag = if (hidden) "true" else "false"
        return "WIFI:T:${security.code};S:$escapedSsid;P:$escapedPass;H:$hFlag;;"
    }

    fun buildVCard(
        name: String,
        phone: String,
        email: String,
        org: String,
        title: String,
        website: String
    ): String {
        val n = name.trim()
        val p = phone.trim()
        val e = email.trim()
        val o = org.trim()
        val t = title.trim()
        val w = website.trim()
        if (n.isEmpty() && p.isEmpty() && e.isEmpty()) return ""
        val sb = StringBuilder()
        sb.append("BEGIN:VCARD\n")
        sb.append("VERSION:3.0\n")
        if (n.isNotEmpty()) {
            sb.append("N:;").append(escapeVCard(n)).append(";;;\n")
            sb.append("FN:").append(escapeVCard(n)).append('\n')
        }
        if (o.isNotEmpty()) sb.append("ORG:").append(escapeVCard(o)).append('\n')
        if (t.isNotEmpty()) sb.append("TITLE:").append(escapeVCard(t)).append('\n')
        if (p.isNotEmpty()) sb.append("TEL;TYPE=CELL:").append(p).append('\n')
        if (e.isNotEmpty()) sb.append("EMAIL:").append(e).append('\n')
        if (w.isNotEmpty()) sb.append("URL:").append(buildUrl(w)).append('\n')
        sb.append("END:VCARD")
        return sb.toString()
    }

    fun buildPhone(number: String): String {
        val cleaned = number.trim().replace(" ", "")
        return if (cleaned.isEmpty()) "" else "tel:$cleaned"
    }

    fun buildSms(number: String, body: String): String {
        val cleaned = number.trim().replace(" ", "")
        if (cleaned.isEmpty()) return ""
        return "SMSTO:$cleaned:${body.trim()}"
    }

    fun buildEmail(to: String, subject: String, body: String): String {
        val addr = to.trim()
        if (addr.isEmpty()) return ""
        val params = mutableListOf<String>()
        if (subject.isNotBlank()) {
            params.add("subject=${urlEncode(subject.trim())}")
        }
        if (body.isNotBlank()) {
            params.add("body=${urlEncode(body.trim())}")
        }
        return if (params.isEmpty()) "mailto:$addr" else "mailto:$addr?${params.joinToString("&")}"
    }

    fun buildText(text: String): String = text.trim()

    private fun escapeWifi(value: String): String {
        val out = StringBuilder(value.length + 4)
        for (ch in value) {
            if (ch == '\\' || ch == ';' || ch == ',' || ch == ':' || ch == '"') {
                out.append('\\')
            }
            out.append(ch)
        }
        return out.toString()
    }

    private fun escapeVCard(value: String): String =
        value.replace("\\", "\\\\")
            .replace("\n", "\\n")
            .replace(";", "\\;")
            .replace(",", "\\,")

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
