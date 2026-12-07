package com.managedshoppingcart.app

import org.junit.Assert.*
import org.junit.Test

class CatalogParserTest {
    private val header = listOf("Product name","Walmart URL","Quantity","Image URL")
    private fun row(name: String, id: String, qty: Any? = "", image: String? = null) =
        listOf(name,"https://www.walmart.com/ip/product/$id?tracking=x",qty,image)
    @Test fun canonicalIdentity() {
        assertEquals("https://www.walmart.com/ip/123",CatalogParser.productKey("https://walmart.com/ip/foo/123?x=1"))
        assertEquals("https://www.walmart.com/ip/123",CatalogParser.productKey("https://www.walmart.com/ip/123"))
        listOf("http://walmart.com/ip/123","https://walmart.com.evil.test/ip/123","https://evil.test/ip/123","https://u@walmart.com/ip/123","https://walmart.com/item/123").forEach {
            assertNull(CatalogParser.productKey(it))
        }
    }
    @Test fun reorderAndBlankRows() {
        val first = CatalogParser.parse(listOf(header,row("A","12",2),emptyList(),row("B","13")))
        assertEquals(listOf(2,4),first.products.map { it.row })
        assertEquals(listOf(2,0),first.products.map { it.quantity })
        val changed = CatalogParser.parse(listOf(header,row("B","13",3),row("C","14")))
        assertEquals(listOf("B","C"),changed.products.map { it.name })
        assertEquals(listOf(2,3),changed.products.map { it.row })
    }
    @Test fun allDuplicateIdentitiesRejectedEvenWithMalformedPeer() {
        val result = CatalogParser.parse(listOf(header,row("A","1"),row("","1",2),row("B","2",3)))
        assertEquals(listOf("B"),result.products.map { it.name })
        assertEquals(2,result.rejected)
    }
    @Test fun invalidQuantities() {
        listOf(-1,1.5,"1.1","NaN",true,"2147483648","=1","=SUM(A1:A2)").forEach { assertNull(CatalogParser.quantity(it)) }
        assertEquals(0,CatalogParser.quantity(""))
        assertEquals(1,CatalogParser.quantity(1.0))
        assertEquals(Int.MAX_VALUE,CatalogParser.quantity(Int.MAX_VALUE))
    }
    @Test fun invalidImageDoesNotHideProduct() {
        val result = CatalogParser.parse(listOf(header,row("A","1",1,"https://i5.walmartimages.com/a.jpg"),row("B","2",1,"https://example.org/b.jpg")))
        assertEquals(2,result.products.size)
        assertEquals(1,result.rejectedImages)
        assertNull(result.products.first().image)
        assertEquals("https://example.org/b.jpg",result.products.last().image)
    }
    @Test(expected=IllegalArgumentException::class) fun invalidHeaders() {
        CatalogParser.parse(listOf(listOf("Wrong","Walmart URL","Quantity")))
    }
}
