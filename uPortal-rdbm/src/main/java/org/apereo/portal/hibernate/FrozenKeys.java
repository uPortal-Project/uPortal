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

import org.hibernate.boot.Metadata;
import org.hibernate.mapping.Collection;
import org.hibernate.mapping.Column;
import org.hibernate.mapping.ManyToOne;
import org.hibernate.mapping.PersistentClass;
import org.hibernate.mapping.PrimaryKey;
import org.hibernate.mapping.Table;

/**
 * Gives the mapped tables the keys and nullable columns of uPortal 5.17 where Hibernate 7 declares
 * others. Only the generated schema uses this. The dialects take care of the rest.
 */
final class FrozenKeys {

    private FrozenKeys() {}

    static void restore(Metadata metadata) {
        for (final PersistentClass entity : metadata.getEntityBindings()) {
            if (entity.isVersioned()) {
                for (final Column column : entity.getVersion().getColumns()) {
                    column.setNullable(true);
                }
            }
        }
        for (final Collection collection : metadata.getCollectionBindings()) {
            if (collection.isSet() && collection.getElement() instanceof ManyToOne) {
                restorePrimaryKey(collection, (ManyToOne) collection.getElement());
            }
        }
    }

    /**
     * Hibernate 7 makes the element of a one-to-many set the primary key of the join table. Before,
     * the primary key had the owner too, and the element had a unique key.
     */
    private static void restorePrimaryKey(Collection collection, ManyToOne element) {
        final Table table = collection.getCollectionTable();
        if (!table.hasPrimaryKey()
                || !table.getPrimaryKey().getColumns().equals(element.getColumns())) {
            return;
        }
        final PrimaryKey primaryKey = new PrimaryKey(table);
        primaryKey.addColumns(collection.getKey());
        primaryKey.addColumns(element);
        table.setPrimaryKey(primaryKey);
        table.createUniqueKey(element.getColumns(), element.getBuildingContext());
    }
}
