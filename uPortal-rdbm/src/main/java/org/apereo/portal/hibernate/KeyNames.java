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

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.CRC32;
import org.hibernate.boot.Metadata;
import org.hibernate.mapping.Column;
import org.hibernate.mapping.Table;
import org.hibernate.mapping.UniqueKey;

/**
 * Names keys so that an error of the database shows which one it means: {@code
 * UK_UP_MESSAGE__CODE_LOCALE} is the unique key on CODE and LOCALE of UP_MESSAGE.
 */
final class KeyNames {

    /** PostgreSQL cuts longer names. */
    static final int MAX_LENGTH = 63;

    private static final int HASH_LENGTH = 8;

    private KeyNames() {}

    /** The columns are sorted, so the order of the mapping doesn't change the name. */
    static String name(String prefix, String table, List<String> columns) {
        final String name =
                prefix + table + "__" + String.join("_", columns.stream().sorted().toList());
        if (name.length() <= MAX_LENGTH) {
            return name;
        }
        final CRC32 hash = new CRC32();
        hash.update(name.getBytes(StandardCharsets.UTF_8));
        return "%s_%08x"
                .formatted(name.substring(0, MAX_LENGTH - HASH_LENGTH - 1), hash.getValue());
    }

    /**
     * Names the unique keys that have no name in the mapping. Hibernate doesn't tell the naming
     * strategy the columns of a natural id, and its dialects declare a key without a name if the
     * name isn't explicit or the key comes from a unique column.
     */
    static void nameUniqueKeys(Metadata metadata) {
        for (final Table table : metadata.collectTableMappings()) {
            for (final UniqueKey uniqueKey : table.getUniqueKeys().values()) {
                if (!uniqueKey.isNameExplicit()) {
                    uniqueKey.setName(
                            name(
                                    "UK_",
                                    table.getName(),
                                    uniqueKey.getColumns().stream().map(Column::getName).toList()));
                    uniqueKey.setNameExplicit(true);
                }
            }
            for (final Column column : List.copyOf(table.getColumns())) {
                if (column.isUnique()) {
                    final UniqueKey uniqueKey =
                            table.getOrCreateUniqueKey(
                                    name("UK_", table.getName(), List.of(column.getName())));
                    uniqueKey.addColumn(column);
                    uniqueKey.setNameExplicit(true);
                    column.setUnique(false);
                }
            }
        }
    }
}
