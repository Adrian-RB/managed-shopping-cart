package com.managedshoppingcart.app

internal object SheetContract {
    const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    const val MIME = "application/vnd.google-apps.spreadsheet"
    private val idPattern = Regex("[A-Za-z0-9_-]{1,256}")

    fun selectedId(raw: String?): String? = raw?.trim()?.takeIf(idPattern::matches)

    val catalogHeaders = listOf("Product Name", "Product Category", "Quantity", "Product URL", "Image URL", "Delivery")
    val frequencyHeaders = catalogHeaders + "Purchase Frequency"
    val identityHeaders = frequencyHeaders + "Product ID"
    fun modernHeaders(headers: List<String>): Boolean = headers == catalogHeaders || headers == frequencyHeaders || headers == identityHeaders
    fun validHeaders(headers: List<String>): Boolean =
        modernHeaders(headers) ||
            (headers.take(3) == listOf("Product name", "Walmart URL", "Quantity") &&
                (headers.size == 3 || headers.size == 4 && headers[3] == "Image URL"))
}
