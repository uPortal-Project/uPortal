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

import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.model.relational.SqlStringGenerationContext;
import org.hibernate.dialect.Dialect;
import org.hibernate.mapping.Column;
import org.hibernate.mapping.PrimaryKey;
import org.hibernate.mapping.Table;
import org.hibernate.tool.schema.internal.StandardTableExporter;

/**
 * Tables of SQL Server. A primary key is clustered there unless it says otherwise, and a clustered
 * key has room for 900 bytes. A key that can be longer is not clustered, which allows 1700.
 *
 * <p>If such a key is the id of an owner and a name, the table gets a clustered index on the id.
 * The portal reads the rows of one owner together, and with the index they take 2 or 3 pages in
 * place of 4 to 12 (tests/db/gindex/sqlserver_keys.py in uPortal-start).
 */
final class SQLServerTables extends StandardTableExporter {

    private static final int CLUSTERED_BYTES = 900;

    /** Numbers and times take at most this much. */
    private static final int OTHER_BYTES = 8;

    private static final Pattern TEXT = Pattern.compile("(n?)varchar\\((\\d+)\\)");

    SQLServerTables(Dialect dialect) {
        super(dialect);
    }

    @Override
    public String[] getSqlCreateStrings(
            Table table, Metadata metadata, SqlStringGenerationContext context) {
        final String[] create = super.getSqlCreateStrings(table, metadata, context);
        final PrimaryKey key = table.getPrimaryKey();
        if (key == null
                || isClustered(key)
                || key.getColumns().size() != 2
                || isText(key.getColumn(0))) {
            return create;
        }
        final String owner = key.getColumn(0).getName();
        final String[] withIndex = Arrays.copyOf(create, create.length + 1);
        withIndex[create.length] =
                "create clustered index CX_%s__%s on %s (%s)"
                        .formatted(
                                table.getName(),
                                owner,
                                context.format(table.getQualifiedTableName()),
                                owner);
        return withIndex;
    }

    @Override
    protected String primaryKeyString(PrimaryKey key) {
        final String constraint = super.primaryKeyString(key);
        return isClustered(key)
                ? constraint
                : constraint.replace("primary key", "primary key nonclustered");
    }

    private static boolean isClustered(PrimaryKey key) {
        return key.getColumns().stream().mapToInt(SQLServerTables::bytes).sum() <= CLUSTERED_BYTES;
    }

    private static boolean isText(Column column) {
        return TEXT.matcher(column.getSqlType()).matches();
    }

    private static int bytes(Column column) {
        final Matcher text = TEXT.matcher(column.getSqlType());
        if (!text.matches()) {
            return OTHER_BYTES;
        }
        return Integer.parseInt(text.group(2)) * (text.group(1).isEmpty() ? 1 : 2);
    }
}
