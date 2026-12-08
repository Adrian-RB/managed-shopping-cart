package com.managedshoppingcart.app

import org.junit.Assert.*
import org.junit.Test

class CatalogViewTest {
    private val rows = listOf(
        ProductRow(2,"Z milk","https://example.org/a",2,null,"Dairy","","Frequently"),
        ProductRow(3,"Apple","https://example.org/b",0,null,"Produce","","Every Order"),
        ProductRow(5,"A milk","https://example.org/c",1,null,"Dairy","","Rarely"),
        ProductRow(8,"Bread","https://example.org/d",0,null,"Bakery"))
    private val full = CatalogSnapshot(rows,2,1)
    @Test fun combinedFiltersRetainExactRow() {
        val result = CatalogFilter("Dairy","Frequently","MILK",true).apply(full)
        assertEquals(listOf(rows[0]),result.products)
        assertEquals(2,result.rejected)
        assertEquals(1,result.rejectedImages)
        assertEquals(4,full.products.size)
        assertEquals(3L,full.totalRequested())
    }
    @Test fun sortingAndUnassigned() {
        assertEquals(listOf(5,3,8,2), CatalogFilter(sort=CatalogSort.NAME).apply(full).products.map { it.row })
        assertEquals(listOf(3,2,5,8), CatalogFilter(sort=CatalogSort.FREQUENCY).apply(full).products.map { it.row })
        assertEquals(listOf(8), CatalogFilter(frequency="").apply(full).products.map { it.row })
        assertEquals(listOf(2,5), CatalogFilter(requestedOnly=true).apply(full).products.map { it.row })
        assertEquals(listOf("Bakery","Dairy","Produce"),CatalogFilter().availableCategories(rows))
        assertEquals(CatalogFilter(),CatalogFilter(category="missing",frequency="invalid").reconcile(rows))
    }
    @Test fun liveQueryAndResetAreIndependent() {
        val dairy=CatalogFilter(category="Dairy",sort=CatalogSort.NAME)
        assertEquals(listOf(rows[2],rows[0]),dairy.copy(query="milk").apply(full).products)
        assertEquals(emptyList<ProductRow>(),dairy.copy(query="apple").apply(full).products)
        assertEquals(listOf(rows[2],rows[0]),dairy.copy(query="").apply(full).products)
        assertTrue(dairy.hasRestrictions())
        assertFalse(dairy.copy(query="apple").clearRestrictions().hasRestrictions())
        assertEquals(listOf(rows[1]),dairy.copy(query="apple").clearRestrictions().apply(full).products)
    }
    @Test fun sortedItemWritesOriginalRow() {
        var changed = rows
        val shown = CatalogFilter(sort=CatalogSort.NAME).apply(full).products[0]
        val result = QuantityUpdate.apply(shown,1,{full.copy(products=changed)},{true}) { row, qty ->
            assertEquals(5,row)
            changed=changed.map { if (it.row == row) it.copy(quantity=qty) else it }
        }
        assertTrue(result is QuantityResult.Saved)
        assertEquals(2,changed.single { it.row == 5 }.quantity)
        assertEquals(2,changed.single { it.row == 2 }.quantity)
    }
}
