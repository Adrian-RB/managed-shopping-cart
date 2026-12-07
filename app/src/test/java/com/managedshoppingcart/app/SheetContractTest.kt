package com.managedshoppingcart.app

import org.junit.Assert.*
import org.junit.Test

class SheetContractTest {
    @Test fun singleFileOnly() {
        assertEquals("example_1-2", SheetContract.selectedId("example_1-2"))
        listOf(null, "", "a,b", "../a", "a?b", "a/b", "a b", "x".repeat(257)).forEach {
            assertNull(SheetContract.selectedId(it))
        }
    }
    @Test fun requiredAndOptionalHeaders() {
        val required = listOf("Product name", "Walmart URL", "Quantity")
        assertTrue(SheetContract.validHeaders(SheetContract.catalogHeaders))
        assertTrue(SheetContract.validHeaders(SheetContract.frequencyHeaders))
        assertFalse(SheetContract.validHeaders(SheetContract.catalogHeaders + "Wrong"))
        assertFalse(SheetContract.validHeaders(SheetContract.frequencyHeaders + "Extra"))
        assertFalse(SheetContract.validHeaders(SheetContract.catalogHeaders.reversed()))
        assertTrue(SheetContract.validHeaders(required))
        assertTrue(SheetContract.validHeaders(required + "Image URL"))
        assertFalse(SheetContract.validHeaders(required.reversed()))
        assertFalse(SheetContract.validHeaders(required.take(2)))
        assertFalse(SheetContract.validHeaders(required + "Wrong"))
        assertFalse(SheetContract.validHeaders(required + listOf("Image URL", "Extra")))
    }
}
