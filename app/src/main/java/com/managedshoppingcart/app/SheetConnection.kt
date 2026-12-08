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
        val rows = catalogRows(token,id)
        if (!SheetContract.validHeaders(rows.firstOrNull()?.map { it as? String ?: "" } ?: emptyList()))
            throw InvalidSheetException()
        return CatalogParser.parse(rows)
    }

    private fun catalogRows(token: String, id: String): List<List<Any?>> {
        val catalog = sheetProperties(token,id).singleOrNull { it.optString("title") == "Catalog" }
            ?: throw InvalidSheetException()
        val columns = catalog.optJSONObject("gridProperties")?.optInt("columnCount",0) ?: 0
        if (columns < 3) throw InvalidSheetException()
        val last = ('A'.code + minOf(columns,8) - 1).toChar()
        return readRows(token,id,"'Catalog'!A:" + last)
    }

    fun productIdsComplete(token: String,id: String) = ProductIdentity.complete(catalogRows(token,id))

    // Only H may be written, after explicit caregiver approval and successful
    // current-schema validation. Existing H content is never replaced.
    fun prepareProductIds(token: String,id: String,beforeWrite: () -> Boolean): Boolean {
        val rows = catalogRows(token,id)
        if (ProductIdentity.complete(rows)) return true
        val plan = ProductIdentity.migration(rows) ?: throw InvalidSheetException()
        val catalog = sheetProperties(token,id).singleOrNull { it.optString("title") == "Catalog" }
            ?: throw InvalidSheetException()
        val columns = catalog.optJSONObject("gridProperties")?.optInt("columnCount",0) ?: 0
        // Do not alter the grid structure or overwrite an unknown column.
        if (columns < 8 || !beforeWrite()) return false
        val range = "'Catalog'!H1:H" + plan.size
        val cells = JSONArray()
        plan.forEach { cells.put(JSONArray(it)) }
        val body = JSONObject().put("majorDimension","ROWS").put("values",cells)
        val response = get(token,"https://sheets.googleapis.com/v4/spreadsheets/$id/values/" + Uri.encode(range) +
            "?valueInputOption=RAW",body=body.toString().toByteArray(Charsets.UTF_8))
        if (response.optString("spreadsheetId") != id) throw InvalidSheetException()
        val confirmed = catalogRows(token,id)
        if (!ProductIdentity.complete(confirmed) || !ProductIdentity.unchangedCatalog(rows,confirmed)) throw InvalidSheetException()
        val actual = confirmed.map { listOf(it.getOrNull(7)?.toString().orEmpty()) }
        if (actual != plan) throw InvalidSheetException()
        return true
    }

    private fun readRows(token: String, id: String, sheetRange: String): List<List<Any?>> {
        require(SheetContract.selectedId(id) == id)
        val range = Uri.encode(sheetRange)
        val values = get(token, "https://sheets.googleapis.com/v4/spreadsheets/$id/values/$range?valueRenderOption=FORMULA", 2 * 1024 * 1024)
        val data = values.optJSONArray("values") ?: return emptyList()
        if (data.length() > 2001) throw InvalidSheetException()
        return (0 until data.length()).map { index ->
            val row = data.optJSONArray(index) ?: throw InvalidSheetException()
            (0 until row.length()).map { col -> row.opt(col).takeUnless { it == JSONObject.NULL } }
        }
    }

    private fun sheetProperties(token: String, id: String): List<JSONObject> {
        require(SheetContract.selectedId(id) == id)
        val data = get(token, "https://sheets.googleapis.com/v4/spreadsheets/$id?fields=sheets(properties(title,sheetId,gridProperties(columnCount)))")
            .optJSONArray("sheets") ?: throw InvalidSheetException()
        return (0 until data.length()).map { data.getJSONObject(it).getJSONObject("properties") }
    }

    fun loadRequests(token: String, id: String): List<ItemRequest>? {
        if (sheetProperties(token,id).none { it.optString("title") == "Requests" }) return null
        return Requests.parse(readRows(token,id,"'Requests'!A:D"))
    }

    fun settingsConfigured(token: String, id: String): Boolean {
        if (sheetProperties(token,id).none { it.optString("title") == "Settings" }) return false
        return DeliverySettings.configured(readRows(token,id,"'Settings'!A1:B50"))
    }

    // Called only by an explicit Save for an approved new item. AddSheet and
    // its exact header are a single atomic batch; existing tabs never overwritten.
    fun ensureRequests(token: String, id: String): List<ItemRequest> {
        loadRequests(token,id)?.let { return it }
        val existing = sheetProperties(token,id)
        if (existing.any { it.optString("title") == "Requests" })
            return Requests.parse(readRows(token,id,"'Requests'!A:D"))
        val occupied = existing.map { it.getInt("sheetId") }.toSet()
        val newId = generateSequence { java.util.concurrent.ThreadLocalRandom.current().nextInt(1,Int.MAX_VALUE) }
            .first { it !in occupied }
        val properties = JSONObject().put("title","Requests").put("sheetId",newId)
            .put("gridProperties",JSONObject().put("rowCount",2001).put("columnCount",4))
        val cells = JSONArray()
        Requests.headers.forEach { cells.put(JSONObject().put("userEnteredValue",JSONObject().put("stringValue",it))) }
        val update = JSONObject().put("start",JSONObject().put("sheetId",newId).put("rowIndex",0).put("columnIndex",0))
            .put("rows",JSONArray().put(JSONObject().put("values",cells))).put("fields","userEnteredValue")
        val body = JSONObject().put("requests",JSONArray()
            .put(JSONObject().put("addSheet",JSONObject().put("properties",properties)))
            .put(JSONObject().put("updateCells",update)))
        get(token,"https://sheets.googleapis.com/v4/spreadsheets/$id:batchUpdate",
            body=body.toString().toByteArray(Charsets.UTF_8),method="POST")
        return loadRequests(token,id) ?: throw InvalidSheetException()
    }

    fun appendRequest(token: String, id: String, request: ItemRequest) {
        require(SheetContract.selectedId(id) == id && ProductIdentity.valid(request.id) != null &&
            Requests.text(request.item) == request.item && request.status == "Pending")
        val range = Uri.encode("'Requests'!A:D")
        val body = JSONObject().put("majorDimension","ROWS")
            .put("values",JSONArray().put(JSONArray(request.cells()))).toString().toByteArray(Charsets.UTF_8)
        val result = get(token,"https://sheets.googleapis.com/v4/spreadsheets/$id/values/$range:append?valueInputOption=RAW&insertDataOption=INSERT_ROWS",
            body=body,method="POST")
        if (result.optString("spreadsheetId") != id ||
            result.optJSONObject("updates")?.optInt("updatedCells") != 4) throw InvalidSheetException()
    }

    fun writeQuantity(token: String, id: String, row: Int, quantity: Int) {
        require(SheetContract.selectedId(id) == id && row in 2..2001 && quantity >= 0)
        val range = "'Catalog'!C$row"
        val body = JSONObject().put("range", range).put("majorDimension", "ROWS")
            .put("values", JSONArray().put(JSONArray().put(quantity))).toString().toByteArray(Charsets.UTF_8)
        val response = get(token, "https://sheets.googleapis.com/v4/spreadsheets/$id/values/${Uri.encode(range)}?valueInputOption=RAW&includeValuesInResponse=true&responseValueRenderOption=UNFORMATTED_VALUE", body = body)
        val returned = response.optJSONObject("updatedData")?.optJSONArray("values")?.optJSONArray(0)?.opt(0)
        if (response.optString("spreadsheetId") != id || response.optInt("updatedCells") != 1 ||
            response.optString("updatedRange") !in setOf(range, "Catalog!C$row", "$range:C$row", "Catalog!C$row:C$row") || returned == null ||
            CatalogParser.quantity(returned) != quantity) throw InvalidSheetException()
    }

    private fun get(token: String, url: String, limit: Int = 65536, body: ByteArray? = null, method: String = "PUT"): JSONObject {
        val connection = URL(url).openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Accept", "application/json")
            if (body != null) {
                connection.requestMethod = method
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
