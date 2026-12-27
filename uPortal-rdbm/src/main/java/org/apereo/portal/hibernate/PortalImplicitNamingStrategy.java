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

import java.util.List;
import org.hibernate.boot.model.naming.Identifier;
import org.hibernate.boot.model.naming.ImplicitForeignKeyNameSource;
import org.hibernate.boot.model.naming.ImplicitNamingStrategyLegacyJpaImpl;
import org.hibernate.boot.model.naming.ImplicitUniqueKeyNameSource;

/**
 * Names foreign and unique keys after their table and columns ({@link KeyNames}). Join tables and
 * join columns keep the names that {@link ImplicitNamingStrategyLegacyJpaImpl} gives them, which
 * are the names in the tables of uPortal 5.
 *
 * <p>Explicit names ({@code @ForeignKey}, named unique constraints) are used as given.
 */
public class PortalImplicitNamingStrategy extends ImplicitNamingStrategyLegacyJpaImpl {
    private static final long serialVersionUID = 1L;

    @Override
    public Identifier determineForeignKeyName(ImplicitForeignKeyNameSource source) {
        final Identifier userProvidedIdentifier = source.getUserProvidedIdentifier();
        if (userProvidedIdentifier != null) {
            return userProvidedIdentifier;
        }
        return toIdentifier(
                KeyNames.name(
                        "FK_", source.getTableName().getText(), text(source.getColumnNames())),
                source.getBuildingContext());
    }

    /**
     * For a natural id, Hibernate passes a fixed text and not the columns. {@link
     * KeyNames#nameUniqueKeys} gives that key its real name.
     */
    @Override
    public Identifier determineUniqueKeyName(ImplicitUniqueKeyNameSource source) {
        final Identifier userProvidedIdentifier = source.getUserProvidedIdentifier();
        if (userProvidedIdentifier != null) {
            return userProvidedIdentifier;
        }
        return toIdentifier(
                KeyNames.name(
                        "UK_", source.getTableName().getText(), text(source.getColumnNames())),
                source.getBuildingContext());
    }

    private static List<String> text(List<Identifier> columns) {
        return columns.stream().map(Identifier::getText).toList();
    }
}
