package com.managedshoppingcart.app

import android.net.Uri
import org.json.JSONObject
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal class SheetAccessException(val status: Int) : IOException()
internal class InvalidSheetException : IOException()

// Only Google's fixed HTTPS API origins; no redirects or credential-bearing URLs.
internal object SheetConnection {
    fun load(token: String, id: String): CatalogSnapshot {
        require(SheetContract.selectedId(id) == id)
        val metadata = get(token, "https://www.googleapis.com/drive/v3/files/$id" +
            "?fields=mimeType%2Ctrashed%2Ccapabilities%28canEdit%29&supportsAllDrives=true")
        if (metadata.optString("mimeType") != SheetContract.MIME ||
            metadata.optBoolean("trashed", true) ||
            metadata.optJSONObject("capabilities")?.optBoolean("canEdit", false) != true) {
            throw InvalidSheetException()
        }
        val range = Uri.encode("Catalog")
        val values = get(token, "https://sheets.googleapis.com/v4/spreadsheets/$id/values/$range?valueRenderOption=UNFORMATTED_VALUE", 2 * 1024 * 1024)
        val header = values.optJSONArray("values")?.optJSONArray(0) ?: throw InvalidSheetException()
        if (header.length() !in 3..4) throw InvalidSheetException()
        val headers = (0 until header.length()).map { header.optString(it, "") }
        if (!SheetContract.validHeaders(headers)) throw InvalidSheetException()
        val data = values.optJSONArray("values") ?: throw InvalidSheetException()
        if (data.length() > 2001) throw InvalidSheetException()
        val rows = (0 until data.length()).map { index ->
            val row = data.optJSONArray(index) ?: throw InvalidSheetException()
            (0 until row.length()).map { col -> row.opt(col).takeUnless { it == JSONObject.NULL } }
        }
        return CatalogParser.parse(rows)
    }

    fun writeQuantity(token: String, id: String, row: Int, quantity: Int) {
        require(SheetContract.selectedId(id) == id && row in 2..2001 && quantity >= 0)
        val range = "Catalog!C$row"
        val body = JSONObject().put("range", range).put("majorDimension", "ROWS")
            .put("values", JSONArray().put(JSONArray().put(quantity))).toString().toByteArray(Charsets.UTF_8)
        val response = get(token, "https://sheets.googleapis.com/v4/spreadsheets/$id/values/${Uri.encode(range)}?valueInputOption=RAW&includeValuesInResponse=true&responseValueRenderOption=UNFORMATTED_VALUE", body = body)
        val returned = response.optJSONObject("updatedData")?.optJSONArray("values")?.optJSONArray(0)?.opt(0)
        if (response.optString("spreadsheetId") != id || response.optInt("updatedCells") != 1 ||
            response.optString("updatedRange") !in setOf(range, "'Catalog'!C$row", "$range:C$row", "'Catalog'!C$row:C$row") || returned == null ||
            CatalogParser.quantity(returned) != quantity) throw InvalidSheetException()
    }

    private fun get(token: String, url: String, limit: Int = 65536, body: ByteArray? = null): JSONObject {
        val connection = URL(url).openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Accept", "application/json")
            if (body != null) {
                connection.requestMethod = "PUT"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            if (status != 200) throw SheetAccessException(status)
            val data = connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (output.size() + n > limit) throw InvalidSheetException()
                    output.write(buffer, 0, n)
                }
                output.toString("UTF-8")
            }
            return JSONObject(data)
        } finally {
            connection.disconnect()
        }
    }
}
