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
package org.apereo.portal.dao.usertype;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.Test;

/** {@link FunctionalNameColumnConverter} and {@link NullSafeStringColumnConverter} on their own */
public class StringColumnConvertersTest {
    private static final String PATTERN = FunctionalNameType.VALID_FNAME_PATTERN.pattern();

    private final FunctionalNameColumnConverter fname = new FunctionalNameColumnConverter();
    private final NullSafeStringColumnConverter nullSafe = new NullSafeStringColumnConverter();

    @Test
    public void anFnameIsStoredAsItIs() {
        assertEquals("my_fname-1", fname.convertToDatabaseColumn("my_fname-1"));
        assertEquals("my_fname-1", fname.convertToEntityAttribute("my_fname-1"));
        assertNull(fname.convertToDatabaseColumn(null));
        assertNull(fname.convertToEntityAttribute(null));
    }

    @Test
    public void anInvalidFnameIsRefusedInBothDirections() {
        for (final String invalid : new String[] {"", "my fname", "caf\u00e9", "fname\n"}) {
            assertEquals(
                    "Value being stored '"
                            + invalid
                            + "' does not validate against pattern: "
                            + PATTERN,
                    assertThrows(
                                    PersistenceException.class,
                                    () -> fname.convertToDatabaseColumn(invalid))
                            .getMessage());
            assertEquals(
                    "Value from database '"
                            + invalid
                            + "' does not validate against pattern: "
                            + PATTERN,
                    assertThrows(
                                    PersistenceException.class,
                                    () -> fname.convertToEntityAttribute(invalid))
                            .getMessage());
        }
    }

    @Test
    public void aStringGetsThePrefixAndLosesItAgain() {
        for (final String value : new String[] {"", " ", "_", "value", "_value"}) {
            assertEquals("_" + value, nullSafe.convertToDatabaseColumn(value));
            assertEquals(value, nullSafe.convertToEntityAttribute("_" + value));
        }
        assertNull(nullSafe.convertToDatabaseColumn(null));
        assertNull(nullSafe.convertToEntityAttribute(null));
    }

    @Test
    public void aStoredStringWithoutThePrefixIsReported() {
        for (final String stored : new String[] {"", "value"}) {
            assertEquals(
                    "Persistent storage of "
                            + NullSafeStringColumnConverter.class.getName()
                            + " corrupted, database contained string ["
                            + stored
                            + "] which should be prefixed by: _",
                    assertThrows(
                                    PersistenceException.class,
                                    () -> nullSafe.convertToEntityAttribute(stored))
                            .getMessage());
        }
    }
}
