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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

public class FillingMapTest {
    private final Map<String, List<String>> map = new FillingMap<>(ArrayList::new);

    @Test
    public void getCreatesAndKeepsAValue() {
        map.get("mail").add("kim@example.edu");

        assertEquals(List.of("kim@example.edu"), map.get("mail"));
        assertSame(map.get("phone"), map.get("phone"));
        assertEquals(Map.of("mail", List.of("kim@example.edu"), "phone", List.of()), map);
    }

    @Test
    public void onlyGetCreates() {
        assertFalse(map.containsKey("mail"));
        assertNull(map.getOrDefault("mail", null));
        assertNull(map.remove("mail"));
        assertEquals(0, map.size());
    }

    @Test
    public void aNullThatWasPutStays() {
        map.put("mail", null);
        assertNull(map.get("mail"));
    }

    @Test
    public void aCopyCreatesNothing() {
        map.get("mail");
        final Map<String, List<String>> copy = new HashMap<>(map);
        assertNull(copy.get("phone"));
        assertEquals(1, map.size());
    }

    /** The forms are kept in the session */
    @Test
    @SuppressWarnings("unchecked")
    public void createsAlsoAfterItWasStored() throws Exception {
        map.get("mail").add("kim@example.edu");
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(map);
        }
        final Map<String, List<String>> read;
        try (ObjectInputStream in =
                new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            read = (Map<String, List<String>>) in.readObject();
        }

        assertEquals(map, read);
        assertEquals(List.of(), read.get("phone"));
    }
}
