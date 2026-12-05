package com.hotelweb.web;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Paging (20 per page) and CSV cell escaping. */
class PageAndCsvTest {

    private static List<Integer> numbers(int count) {
        return IntStream.rangeClosed(1, count).boxed().toList();
    }

    @Test
    void firstPageHasTwentyItemsAndNextLink() {
        Page<Integer> p = Page.of(numbers(45), null);
        assertEquals(20, p.getItems().size());
        assertEquals(3, p.getPages());
        assertEquals(45, p.getTotal());
        assertEquals(1, p.getFrom());
        assertEquals(20, p.getTo());
        assertFalse(p.isHasPrev());
        assertTrue(p.isHasNext());
    }

    @Test
    void lastPageHoldsTheRemainder() {
        Page<Integer> p = Page.of(numbers(45), "3");
        assertEquals(5, p.getItems().size());
        assertEquals(41, p.getFrom());
        assertEquals(45, p.getTo());
        assertTrue(p.isHasPrev());
        assertFalse(p.isHasNext());
    }

    @Test
    void invalidOrOutOfRangePagesAreCorrected() {
        assertEquals(1, Page.of(numbers(45), "abc").getPage());
        assertEquals(1, Page.of(numbers(45), "-4").getPage());
        assertEquals(3, Page.of(numbers(45), "99").getPage());
    }

    @Test
    void emptyListHasOnePageAndNoItems() {
        Page<Integer> p = Page.of(List.of(), "2");
        assertEquals(1, p.getPage());
        assertEquals(1, p.getPages());
        assertEquals(0, p.getFrom());
        assertEquals(0, p.getTo());
    }

    @Test
    void csvQuotesSeparatorsAndQuotes() {
        assertEquals("\"Smith, John\"", AdminController.csv("Smith, John"));
        assertEquals("\"say \"\"hi\"\"\"", AdminController.csv("say \"hi\""));
    }

    @Test
    void csvNeutralisesFormulaCells() {
        // A cell that starts with = + - @ would run as a formula in a spreadsheet, so it is prefixed with an apostrophe.
        assertEquals("\"'=SUM(A1)\"", AdminController.csv("=SUM(A1)"));
        assertEquals("\"'+61\"", AdminController.csv("+61"));
        assertEquals("\"'-5\"", AdminController.csv("-5"));
        assertEquals("\"'@cmd\"", AdminController.csv("@cmd"));
    }

    @Test
    void csvEmptyForNull() {
        assertEquals("", AdminController.csv(null));
        assertEquals("1234.50", AdminController.csv(new java.math.BigDecimal("1234.50")));
    }
}
