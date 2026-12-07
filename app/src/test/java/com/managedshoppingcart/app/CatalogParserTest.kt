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
        val result = CatalogParser.parse(listOf(header,row("A","1",1,"http://example.org/a.jpg"),row("B","2",1,"https://example.org/b.jpg")))
        assertEquals(2,result.products.size)
        assertEquals(1,result.rejectedImages)
        assertNull(result.products.first().image)
        assertEquals("https://example.org/b.jpg",result.products.last().image)
    }
    @Test fun modernCatalogAndRetailers() {
        val h = SheetContract.catalogHeaders
        val result = CatalogParser.parse(listOf(h,
            listOf("A","Bakery",2,"https://www.walmart.com/ip/product/123","https://i5.walmartimages.com/a.jpg","Store Delivery"),
            listOf("B","Household",0,"https://www.example.com/product/123?variant=4","","Shipping")))
        assertEquals(0,result.rejected)
        assertEquals(0,result.rejectedImages)
        assertEquals(listOf(2,0),result.products.map { it.quantity })
        assertEquals("Bakery",result.products[0].category)
        assertEquals("Store Delivery",result.products[0].delivery)
        assertEquals("https://i5.walmartimages.com/a.jpg",result.products[0].image)
        assertEquals("https://www.example.com/product/123?variant=4",result.products[1].key)
        assertNull(CatalogParser.retailerKey("http://example.com/a"))
        assertNull(CatalogParser.retailerKey("https://user@example.com/a"))
        assertNull(CatalogParser.retailerKey("https://www.walmart.com/invalid"))
        assertNull(CatalogParser.authorizedImage("https://www.walmart.com/ip/123"))
        assertTrue(CatalogParser.parse(listOf(h)).products.isEmpty())
    }
    @Test fun modernDuplicatesAndMissingLinksFailClosed() {
        val h = SheetContract.catalogHeaders
        val result = CatalogParser.parse(listOf(h,
            listOf("A","Bakery",2,"https://walmart.com/ip/a/123"),
            listOf("B","Bakery",0,"https://www.walmart.com/ip/123"),
            listOf("C","Bakery",0,""),
            listOf("D","Bakery",1,"https://example.org/product/456")))
        assertEquals(3,result.rejected)
        assertEquals(listOf("D"),result.products.map { it.name })
    }
    @Test fun frequencyColumnOptionalAndIdentityPreserved() {
        val rows = listOf(
            listOf("A","Bakery",2,"https://walmart.com/ip/1","","Shipping"," Frequently "),
            listOf("B","Dairy",0,"https://walmart.com/ip/2","","Store Delivery"),
            listOf("C","Dairy",3,"https://walmart.com/ip/3","","Shipping","unexpected"))
        val modern = CatalogParser.parse(listOf(SheetContract.frequencyHeaders) + rows)
        assertEquals(listOf("Frequently","",""), modern.products.map { it.frequency })
        assertEquals(listOf(2,3,4), modern.products.map { it.row })
        assertEquals(0,modern.rejected)
        assertTrue(CatalogParser.parse(listOf(SheetContract.frequencyHeaders)).products.isEmpty())
        val old = CatalogParser.parse(listOf(SheetContract.catalogHeaders) + rows.map { it.take(6) })
        assertEquals(listOf("","",""),old.products.map { it.frequency })
    }
    @Test(expected=IllegalArgumentException::class) fun invalidHeaders() {
        CatalogParser.parse(listOf(listOf("Wrong","Walmart URL","Quantity")))
    }
}
