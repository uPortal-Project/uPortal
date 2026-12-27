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
package org.apereo.portal.utils.hibernate7.dialects;

import java.util.Set;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.model.relational.SqlStringGenerationContext;
import org.hibernate.dialect.Dialect;
import org.hibernate.dialect.unique.AlterTableUniqueDelegate;
import org.hibernate.dialect.unique.AlterTableUniqueIndexDelegate;
import org.hibernate.dialect.unique.UniqueDelegate;
import org.hibernate.mapping.UniqueKey;

/**
 * Unique keys of SQL Server, which accepts one NULL in a unique key. The columns below are NULL in
 * many rows, so their key is a unique index that leaves the NULLs out. Hibernate would do that for
 * each key with a column that can be NULL, UP_USER's name included, and then a script of a site
 * can't change the table while QUOTED_IDENTIFIER is off, as in sqlcmd.
 */
final class SQLServerUniqueKeys extends AlterTableUniqueDelegate {

    private static final Set<String> OFTEN_NULL =
            Set.of(
                    "UP_LOGIN_EVENT_AGGR.UNIQUE_STRINGS_ID",
                    "UP_CONCURRENT_USER_AGGR.UNIQUE_STRINGS_ID",
                    "UP_SS_DESC_LAY_ATTR_ELMS.ELEMENT_NAME");

    private final UniqueDelegate withoutNulls;

    SQLServerUniqueKeys(Dialect dialect) {
        super(dialect);
        withoutNulls = new AlterTableUniqueIndexDelegate(dialect);
    }

    @Override
    public String getAlterTableToAddUniqueKeyCommand(
            UniqueKey uniqueKey, Metadata metadata, SqlStringGenerationContext context) {
        return isOftenNull(uniqueKey)
                ? withoutNulls.getAlterTableToAddUniqueKeyCommand(uniqueKey, metadata, context)
                : super.getAlterTableToAddUniqueKeyCommand(uniqueKey, metadata, context);
    }

    @Override
    public String getAlterTableToDropUniqueKeyCommand(
            UniqueKey uniqueKey, Metadata metadata, SqlStringGenerationContext context) {
        return isOftenNull(uniqueKey)
                ? withoutNulls.getAlterTableToDropUniqueKeyCommand(uniqueKey, metadata, context)
                : super.getAlterTableToDropUniqueKeyCommand(uniqueKey, metadata, context);
    }

    private static boolean isOftenNull(UniqueKey uniqueKey) {
        final String table = uniqueKey.getTable().getName();
        return uniqueKey.getColumns().stream()
                .anyMatch(c -> OFTEN_NULL.contains(table + "." + c.getName()));
    }
}
