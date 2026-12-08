package com.managedshoppingcart.app

import org.junit.Assert.*
import org.junit.Test

class ProductIdentityTest {
    private val a = "00000000-0000-4000-8000-000000000001"
    private val b = "00000000-0000-4000-8000-000000000002"
    private fun row(name: String, id: String, link: String = "", qty: Int = 0) =
        listOf(name,"Category",qty,link,"","","",id)
    @Test fun newSchemaAndMissingLinks() {
        assertTrue(SheetContract.validHeaders(SheetContract.identityHeaders))
        val catalog = CatalogParser.parse(listOf(SheetContract.identityHeaders,row("A",a),row("B",b)))
        assertEquals(0,catalog.rejected)
        assertEquals(listOf("product:"+a,"product:"+b),catalog.products.map { it.key })
    }
    @Test fun duplicateIdsRejectedEvenMalformedPeer() {
        val catalog = CatalogParser.parse(listOf(SheetContract.identityHeaders,row("A",a),row("",a),row("B",b)))
        assertEquals(2,catalog.rejected)
        assertEquals(listOf("B"),catalog.products.map { it.name })
    }
    @Test fun duplicateLinksDistinctAndMissingIdsRejected() {
        val link = "https://walmart.com/ip/123"
        val catalog = CatalogParser.parse(listOf(SheetContract.identityHeaders,row("A",a,link),
            row("B",b,link),row("C","",link)))
        assertEquals(1,catalog.rejected)
        assertEquals(2,catalog.products.size)
    }
    @Test fun migrationOnlyEmptyColumnAndBlankRowsPreserved() {
        val existing = listOf(SheetContract.frequencyHeaders,listOf("A","Category",1),emptyList(),listOf("B"))
        val ids = listOf(a,b).iterator()
        assertEquals(listOf(listOf("Product ID"),listOf(a),listOf(""),listOf(b)),
            ProductIdentity.migration(existing) { ids.next() })
        assertNull(ProductIdentity.migration(listOf(SheetContract.identityHeaders,row("A",a))))
        assertNull(ProductIdentity.migration(existing) { a })
    }
    @Test fun confirmationChecksCatalogAndUniqueIds() {
        val before = listOf(SheetContract.frequencyHeaders,listOf("A","Category",1))
        val after = listOf(SheetContract.identityHeaders,row("A",a,qty=1))
        assertTrue(ProductIdentity.complete(after))
        assertFalse(ProductIdentity.complete(listOf(SheetContract.identityHeaders,row("A",a),row("B",a))))
        assertTrue(ProductIdentity.unchangedCatalog(before,after))
        assertFalse(ProductIdentity.unchangedCatalog(before,listOf(SheetContract.identityHeaders,row("A",a,qty=2))))
    }
    @Test fun linkReplacementDoesNotChangeStableIdentity() {
        val old = CatalogParser.parse(listOf(SheetContract.identityHeaders,row("A",a,"https://walmart.com/ip/123",1)))
        val fresh = CatalogParser.parse(listOf(SheetContract.identityHeaders,row("A",a,"https://walmart.com/ip/456",1)))
        assertEquals(old.products.single().key,fresh.products.single().key)
        var state = fresh
        val result = QuantityUpdate.apply(old.products.single(),1,{state},{true}) { _,q ->
            state = state.copy(products=state.products.map { it.copy(quantity=q) })
        }
        assertTrue(result is QuantityResult.Saved)
        assertEquals(2,state.products.single().quantity)
    }
}
