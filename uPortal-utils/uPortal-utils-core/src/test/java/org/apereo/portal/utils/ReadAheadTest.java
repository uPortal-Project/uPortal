/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.utils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.apereo.portal.utils.cache.TaggedCacheEntryPurger;
import org.apereo.portal.utils.cache.UsernameTaggedCacheEntryPurger;
import org.junit.jupiter.api.Test;

public class ReadAheadTest {

    private final Object source = new Object();
    private final List<List<String>> reads = new ArrayList<>();
    private final List<String> stored = new ArrayList<>(Arrays.asList("ann", "bob", "Sam"));

    @Test
    public void readsTheNextPeopleTogether() {
        final List<String> names =
                IntStream.range(0, 1200).mapToObj(i -> "p" + i).collect(Collectors.toList());
        stored.addAll(names.subList(0, 1000));
        try (ReadAhead ahead = ReadAhead.of(names)) {
            for (int i = 0; i < names.size(); i++) {
                final String name = names.get(i);
                assertEquals(i < 1000 ? List.of(name) : List.of(), find(name));
            }
        }
        assertEquals(
                List.of(500, 500, 200),
                reads.stream().map(List::size).collect(Collectors.toList()));
    }

    /** A group in the list can have parents from anywhere in the list */
    @Test
    public void readsEachNameOnce() {
        final List<String> names =
                IntStream.range(0, 1200).mapToObj(i -> "p" + i).collect(Collectors.toList());
        stored.addAll(names);
        try (ReadAhead ahead = ReadAhead.of(names)) {
            for (int i = 0; i < names.size(); i++) {
                final String parent = names.get(i * 7 % names.size());
                assertEquals(List.of(names.get(i)), find(names.get(i)));
                assertEquals(List.of(parent), find(parent));
            }
        }
        assertEquals(
                List.of(500, 500, 200),
                reads.stream().map(List::size).collect(Collectors.toList()));
    }

    /** People before the first one that is asked for were in a cache */
    @Test
    public void startsWithTheOneThatIsAskedFor() {
        try (ReadAhead ahead = ReadAhead.of(List.of("x", "y", "ann", "bob"))) {
            assertEquals(List.of("ann"), find("ann"));
            assertEquals(List.of("bob"), find("bob"));
        }
        assertEquals(List.of(List.of("ann", "bob", "x", "y")), reads);
    }

    @Test
    public void leavesEverybodyElseToTheSource() {
        assertNull(find("ann"));
        try (ReadAhead ahead = ReadAhead.of(List.of("ann"))) {
            assertNull(find("bob"));
            try (ReadAhead inner = ReadAhead.of(List.of("bob"))) {
                assertNull(find("ann"));
                assertEquals(List.of("bob"), find("bob"));
            }
            assertEquals(List.of("ann"), find("ann"));
        }
        assertNull(find("ann"));
    }

    /** A database can compare names without case, accents and spaces at the end */
    @Test
    public void leavesANameToTheSourceThatItCanStoreInAnotherWay() {
        stored.add("Zo\u00eb");
        final List<String> names = List.of("sam", "Sam", "SAM ", "zoe", "nobody");
        try (ReadAhead ahead = ReadAhead.of(names)) {
            assertNull(find("sam"));
            assertEquals(List.of("Sam"), find("Sam"));
            assertNull(find("SAM "));
            assertNull(find("zoe"));
            assertEquals(List.of(), find("nobody"));
        }
        assertEquals(1, reads.size());
    }

    /** The table can have both, and then each of them stands for the two rows */
    @Test
    public void leavesANameToTheSourceThatIsStoredInTwoSpellings() {
        stored.add("sam");
        try (ReadAhead ahead = ReadAhead.of(List.of("Sam", "sam", "ann"))) {
            assertNull(find("Sam"));
            assertNull(find("sam"));
            assertEquals(List.of("ann"), find("ann"));
        }
    }

    /** Which other names a database finds for a sharp s depends on the database */
    @Test
    public void leavesAllToTheSourceIfARowCanStandForAnyOfThem() {
        try (ReadAhead ahead = ReadAhead.of(List.of("wei\u00df", "ann"))) {
            assertNull(find("wei\u00df"));
            assertEquals(List.of("ann"), find("ann"));
        }
        stored.add("wei\u00df");
        try (ReadAhead ahead = ReadAhead.of(List.of("weiss", "wei\u00df", "ann"))) {
            assertNull(find("weiss"));
            assertNull(find("ann"));
        }
    }

    @Test
    public void readsAgainAfterAChange() {
        try (ReadAhead ahead = ReadAhead.of(List.of("ann", "new", "bob"))) {
            assertEquals(List.of("ann"), find("ann"));
            stored.add("new");
            ReadAhead.changed();
            assertEquals(List.of("new"), find("new"));
            assertEquals(List.of("bob"), find("bob"));
        }
        assertEquals(List.of(List.of("ann", "new", "bob"), List.of("new", "bob", "ann")), reads);
    }

    /** With many sign-ins, most of a full read would be dropped before anybody asks for it */
    @Test
    public void readsFewerPeopleWhileOthersSignIn() {
        final List<String> names =
                IntStream.range(0, 3000).mapToObj(i -> "p" + i).collect(Collectors.toList());
        stored.addAll(names);
        try (ReadAhead ahead = ReadAhead.of(names)) {
            for (int i = 0; i < 1000; i++) {
                assertEquals(List.of(names.get(i)), find(names.get(i)));
                if (i % 20 == 0) {
                    ReadAhead.changed();
                }
            }
            final int read = reads.stream().mapToInt(List::size).sum();
            assertTrue(read < 4000, read + " for 1000 people");

            for (int i = 1000; i < 3000; i++) {
                assertEquals(List.of(names.get(i)), find(names.get(i)));
            }
        }
        assertEquals(500, reads.get(reads.size() - 2).size(), "As many as before");
    }

    /** A sign-in empties the caches of the user and asks for the attributes again */
    @Test
    public void readsAgainAfterSomebodySignedIn() {
        final UsernameTaggedCacheEntryPurger purger = new UsernameTaggedCacheEntryPurger();
        purger.setTaggedCacheEntryPurger(mock(TaggedCacheEntryPurger.class));
        try (ReadAhead ahead = ReadAhead.of(List.of("ann", "bob"))) {
            assertEquals(List.of("ann"), find("ann"));
            purger.purgeTaggedCacheEntries("bob");
            assertEquals(List.of("bob"), find("bob"));
        }
        assertEquals(2, reads.size());
    }

    @Test
    public void leavesAllToASourceThatCannotReadThemTogether() {
        final List<Object> asked = new ArrayList<>();
        try (ReadAhead ahead = ReadAhead.of(List.of("ann", "bob"))) {
            for (final String name : List.of("ann", "bob")) {
                assertNull(
                        ReadAhead.<String>find(
                                asked,
                                name,
                                names -> {
                                    asked.add(names);
                                    throw new IllegalStateException("away");
                                }));
            }
            assertEquals(List.of("ann"), find("ann"), "Another source");
        }
        assertEquals(1, asked.size());
    }

    /** Like a database, it finds a name that differs only in case, accents or spaces at the end */
    private List<String> find(String name) {
        return ReadAhead.find(source, name, this::read);
    }

    private Map<String, List<String>> read(List<String> names) {
        reads.add(new ArrayList<>(names));
        final Map<String, List<String>> rows = new HashMap<>();
        for (final String row : stored) {
            if (names.stream().anyMatch(name -> plain(name).equals(plain(row)))) {
                rows.put(row, Collections.singletonList(row));
            }
        }
        return rows;
    }

    private static String plain(String name) {
        return name.trim().toLowerCase().replace('\u00eb', 'e');
    }
}
