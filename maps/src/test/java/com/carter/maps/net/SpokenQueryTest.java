package com.carter.maps.net;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SpokenQueryTest {
    @Test public void counted_house_numbers_become_digits() {
        assertEquals("4512 elm drive", SpokenQuery.normalize("four thousand five hundred twelve elm drive"));
        assertEquals("4508 oak drive", SpokenQuery.normalize("four thousand five hundred eight oak drive"));
        assertEquals("4508 oak drive", SpokenQuery.normalize("four thousand five hundred and eight oak drive"));
        assertEquals("450 main street", SpokenQuery.normalize("four hundred fifty main street"));
    }

    @Test public void paired_and_digit_house_numbers_become_digits() {
        assertEquals("4508 oak drive", SpokenQuery.normalize("forty five oh eight oak drive"));
        assertEquals("4508 oak drive", SpokenQuery.normalize("four five oh eight oak drive"));
        assertEquals("1234 park road", SpokenQuery.normalize("twelve thirty four park road"));
        assertEquals("78 elm street", SpokenQuery.normalize("seventy eight elm street"));
    }

    @Test public void place_names_and_typed_queries_are_left_alone() {
        assertEquals("Franks Beer Shop", SpokenQuery.normalize("Franks Beer Shop"));
        assertEquals("4508 Oak Drive", SpokenQuery.normalize("4508 Oak Drive"));
        // "oh" only counts inside a number, so a name starting with it is untouched
        assertEquals("oh my bagel", SpokenQuery.normalize("oh my bagel"));
        assertEquals("starbucks", SpokenQuery.normalize("navigate to starbucks"));
        assertEquals("Starbox", SpokenQuery.normalize("Starbox."));
        assertEquals("4508 oak drive", SpokenQuery.normalize("four thousand five hundred eight oak drive."));
    }

    @Test public void looks_like_address_needs_a_leading_house_number() {
        assertTrue(SpokenQuery.looksLikeAddress("4508 oak drive"));
        assertTrue(SpokenQuery.looksLikeAddress("12b oak st"));
        assertFalse(SpokenQuery.looksLikeAddress("auto shop of the carolinas"));
        assertFalse(SpokenQuery.looksLikeAddress("4508"));
    }
}
