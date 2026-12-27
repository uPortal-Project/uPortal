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
package org.apereo.portal.hibernate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import org.hibernate.MappingException;
import org.hibernate.boot.Metadata;
import org.hibernate.mapping.Column;
import org.hibernate.mapping.Table;
import org.hibernate.mapping.UniqueKey;
import org.junit.Test;

public class KeyNamesTest {

    @Test
    public void theNameHasTheTableAndTheColumns() {
        assertEquals(
                "UK_UP_MESSAGE__CODE_LOCALE",
                KeyNames.name("UK_", "UP_MESSAGE", List.of("CODE", "LOCALE")));
    }

    @Test
    public void columnOrderDoesNotMatter() {
        assertEquals(
                KeyNames.name("UK_", "T", List.of("A", "B")),
                KeyNames.name("UK_", "T", List.of("B", "A")));
    }

    @Test
    public void aLongNameIsCutAndStaysDistinct() {
        final String table = "T".repeat(50);
        final String first = KeyNames.name("FK_", table, List.of("OWNER_ID_1"));
        final String second = KeyNames.name("FK_", table, List.of("OWNER_ID_2"));

        assertEquals(KeyNames.MAX_LENGTH, first.length());
        assertTrue(first, first.startsWith("FK_" + table + "_"));
        assertNotEquals(first, second);
    }

    @Test
    public void aNameOfTheFullLengthIsKept() {
        final String table = "T".repeat(57);
        assertEquals("FK_" + table + "__C", KeyNames.name("FK_", table, List.of("C")));
    }

    @Test
    public void keysOfTheSameNameAreRefused() {
        final Table first = table("UP_FIRST", "A", "UK_SAME");
        final Table second = table("UP_SECOND", "A", "UK_OTHER");
        KeyNames.nameUniqueKeys(metadata(first, second));

        final MappingException e =
                assertThrows(
                        MappingException.class,
                        () ->
                                KeyNames.nameUniqueKeys(
                                        metadata(first, table("UP_SECOND", "A", "UK_SAME"))));
        assertEquals("Two keys have the name UK_SAME in UP_SECOND", e.getMessage());
    }

    /** The key on A_B and the one on A and B of the same table. */
    @Test
    public void aUniqueColumnDoesNotJoinTheKeyOfOtherColumns() {
        final Table table = new Table("test", "T");
        final Column column = new Column("A_B");
        column.setUnique(true);
        table.addColumn(column);
        final UniqueKey key = table.getOrCreateUniqueKey("UK_T__A_B");
        key.addColumn(new Column("A"));
        key.addColumn(new Column("B"));
        key.setNameExplicit(true);

        assertThrows(MappingException.class, () -> KeyNames.nameUniqueKeys(metadata(table)));
    }

    private static Table table(String name, String columnName, String keyName) {
        final Table table = new Table("test", name);
        final Column column = new Column(columnName);
        table.addColumn(column);
        final UniqueKey key = table.getOrCreateUniqueKey(keyName);
        key.addColumn(column);
        key.setNameExplicit(true);
        return table;
    }

    private static Metadata metadata(Table... tables) {
        final Metadata metadata = mock(Metadata.class);
        when(metadata.collectTableMappings()).thenReturn(List.of(tables));
        return metadata;
    }
}
