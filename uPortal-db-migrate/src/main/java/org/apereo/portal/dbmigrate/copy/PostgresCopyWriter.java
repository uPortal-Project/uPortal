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
package org.apereo.portal.dbmigrate.copy;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;
import org.apereo.portal.dbmigrate.plan.ColumnMapping;
import org.apereo.portal.dbmigrate.plan.TableMapping;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.types.PostgresCopyText;
import org.postgresql.PGConnection;
import org.postgresql.copy.CopyIn;
import org.springframework.batch.infrastructure.item.Chunk;
import org.springframework.batch.infrastructure.item.ItemWriter;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Loads each chunk with COPY, PostgreSQL's bulk loader, in the chunk's own transaction. Only this
 * class needs the driver's classes, and it is used only for a PostgreSQL target.
 */
final class PostgresCopyWriter implements ItemWriter<Object[]> {

    private final String sql;
    private final List<ColumnMapping> columns;
    private final JdbcTemplate target;
    private final ItemWriter<Object[]> insert;

    /**
     * @param insert for a chunk with a value that has no form in COPY
     */
    PostgresCopyWriter(
            TableMapping m, Dialect d, JdbcTemplate target, ItemWriter<Object[]> insert) {
        this.columns = m.columns();
        this.target = target;
        this.insert = insert;
        this.sql =
                "COPY "
                        + d.qualify(m.target().name())
                        + columns.stream()
                                .map(c -> d.quote(c.target().name()))
                                .collect(Collectors.joining(", ", " (", ")"))
                        + " FROM STDIN";
    }

    /** Whether COPY may load the table: every column, and no rule, which COPY would ignore. */
    static boolean supports(TableMapping m, Dialect d, JdbcTemplate target) {
        return m.columns().stream()
                        .allMatch(
                                c ->
                                        PostgresCopyText.supports(
                                                c.pair().target(), c.pair().logical()))
                && Boolean.FALSE.equals(
                        target.queryForObject(
                                "SELECT EXISTS (SELECT 1 FROM pg_rewrite WHERE ev_class ="
                                        + " CAST(? AS regclass))",
                                Boolean.class,
                                d.qualify(m.target().name())));
    }

    @Override
    public void write(Chunk<? extends Object[]> chunk) throws Exception {
        StringBuilder text = new StringBuilder();
        for (Object[] row : chunk) {
            for (int i = 0; i < row.length; i++) {
                if (!PostgresCopyText.supports(row[i])) {
                    insert.write(chunk);
                    return;
                }
                if (i > 0) {
                    text.append('\t');
                }
                PostgresCopyText.append(text, row[i], columns.get(i).pair().logical());
            }
            text.append('\n');
        }
        byte[] bytes = text.toString().getBytes(StandardCharsets.UTF_8);
        target.execute(
                (ConnectionCallback<Void>)
                        c -> {
                            CopyIn copy = c.unwrap(PGConnection.class).getCopyAPI().copyIn(sql);
                            try {
                                copy.writeToCopy(bytes, 0, bytes.length);
                                long rows = copy.endCopy();
                                if (rows != chunk.size()) {
                                    throw new SQLException(
                                            rows + " of " + chunk.size() + " rows arrived");
                                }
                            } catch (SQLException e) {
                                if (copy.isActive()) {
                                    try {
                                        copy.cancelCopy();
                                    } catch (SQLException lost) {
                                        e.addSuppressed(lost); // with its connection
                                    }
                                }
                                throw e;
                            }
                            return null;
                        });
    }
}
