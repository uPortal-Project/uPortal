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

import org.hibernate.boot.Metadata;
import org.hibernate.boot.model.relational.SqlStringGenerationContext;
import org.hibernate.mapping.Table;
import org.hibernate.tool.schema.internal.StandardTableExporter;
import org.hibernate.tool.schema.spi.Exporter;

/** Uses the COMPRESSED row format, needed for long index support with UTF-8 on MySQL 5. */
public class MySQLCompressedFrozenDialect extends MySQLFrozenDialect {

    private final Exporter<Table> tableExporter = new TableExporter();

    @Override
    public String getTableTypeString() {
        return super.getTableTypeString() + " ROW_FORMAT=COMPRESSED";
    }

    @Override
    public Exporter<Table> getTableExporter() {
        return tableExporter;
    }

    /** Leaves the one-row id tables in the server's row format, as in every existing database. */
    private final class TableExporter extends StandardTableExporter {

        TableExporter() {
            super(MySQLCompressedFrozenDialect.this);
        }

        @Override
        public String[] getSqlCreateStrings(
                Table table, Metadata metadata, SqlStringGenerationContext context) {
            final String[] script = super.getSqlCreateStrings(table, metadata, context);
            if (!table.hasPrimaryKey() && table.getName().endsWith("_SEQ")) {
                script[0] = script[0].replace(getTableTypeString(), "");
            }
            return script;
        }
    }
}
