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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apereo.portal.dbmigrate.Vendor;
import org.apereo.portal.dbmigrate.plan.MigrationPlan;
import org.apereo.portal.dbmigrate.plan.TableMapping;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * PostgreSQL checks a foreign key with a query for each row, which took half of the time to load a
 * large database. A session may leave these checks out, without any change to the schema, when it
 * has the right to. Then one query for each key checks all rows at once after the copy.
 */
@SuppressFBWarnings(
        value = "SQL_INJECTION_SPRING_JDBC",
        justification =
                "Table and column names come from the database's own catalog, quoted by its format"
                        + " function or by Dialect.qualify; the other values are parameters.")
public final class PostgresForeignKeys {

    /** For one transaction: triggers don't fire, and those are what checks the keys. */
    private static final String SKIP = "SET LOCAL session_replication_role = replica";

    /**
     * What else would not happen: a trigger of the site's, on the table or on a partition; the
     * check of a unique key that is deferrable, which is a trigger too; and a rule.
     */
    private static final String MORE_THAN_FOREIGN_KEYS =
            "WITH t AS (SELECT CAST(CAST(? AS regclass) AS oid) AS id UNION"
                    + " SELECT CAST(relid AS oid) FROM pg_partition_tree(CAST(? AS regclass)))"
                    + " SELECT EXISTS (SELECT 1 FROM pg_trigger g LEFT JOIN pg_constraint k"
                    + " ON k.oid = g.tgconstraint WHERE g.tgrelid IN (SELECT id FROM t)"
                    + " AND (NOT g.tgisinternal OR k.contype IS DISTINCT FROM 'f'))"
                    + " OR EXISTS (SELECT 1 FROM pg_rewrite WHERE ev_class IN (SELECT id FROM t))";

    /**
     * A count of the rows without a parent for each enforced key of a table. With MATCH FULL, a key
     * must not be null in part either. PostgreSQL 18 has keys that are not enforced.
     */
    private static final String CHECKS =
            "SELECT k.conname, format('SELECT COUNT(*) FROM %s c WHERE (%s AND NOT EXISTS (SELECT 1"
                    + " FROM %s p WHERE %s))%s', CAST(k.conrelid AS regclass),"
                    + " string_agg(format('c.%I IS NOT NULL', c.attname), ' AND '),"
                    + " CAST(k.confrelid AS regclass),"
                    + " string_agg(format('p.%I = c.%I', p.attname, c.attname), ' AND '),"
                    + " CASE k.confmatchtype WHEN 'f' THEN format(' OR num_nulls(%s) BETWEEN 1 AND"
                    + " %s', string_agg(format('c.%I', c.attname), ', '), COUNT(*) - 1) ELSE ''"
                    + " END) FROM pg_constraint k CROSS JOIN LATERAL unnest(k.conkey, k.confkey)"
                    + " AS u(ck, pk) JOIN pg_attribute c ON c.attrelid = k.conrelid AND c.attnum ="
                    + " u.ck JOIN pg_attribute p ON p.attrelid = k.confrelid AND p.attnum = u.pk"
                    + " WHERE k.contype = 'f' AND k.conrelid = CAST(? AS regclass)"
                    + " AND COALESCE(to_jsonb(k) ->> 'conenforced', 'true') = 'true'"
                    + " GROUP BY k.oid, k.conname, k.conrelid, k.confrelid, k.confmatchtype"
                    + " ORDER BY k.conname";

    private PostgresForeignKeys() {}

    /**
     * Whether the copy may leave the checks out: the user has the right to, and nothing else would
     * be left out with them.
     */
    public static boolean canSkip(MigrationPlan plan, JdbcTemplate target, TransactionTemplate tx) {
        if (plan.target().vendor() != Vendor.POSTGRESQL) {
            return false;
        }
        Dialect d = plan.target().dialect();
        for (TableMapping m : plan.tables()) {
            String table = d.qualify(m.target().name());
            if (Boolean.TRUE.equals(
                    target.queryForObject(MORE_THAN_FOREIGN_KEYS, Boolean.class, table, table))) {
                return false;
            }
        }
        try {
            tx.executeWithoutResult(status -> target.execute(SKIP));
            return true;
        } catch (DataAccessException e) {
            return false; // no such right
        }
    }

    /** Leaves the checks out for the current transaction. */
    static void skip(JdbcTemplate target) {
        target.execute(SKIP);
    }

    /**
     * Checks every key of the plan's tables. An earlier run that stopped may have left the checks
     * out too, so this doesn't depend on whether this run did.
     *
     * @return what is wrong, by table
     */
    public static Map<TableMapping, String> violations(MigrationPlan plan, JdbcTemplate target) {
        Map<TableMapping, String> out = new LinkedHashMap<>();
        if (plan.target().vendor() != Vendor.POSTGRESQL) {
            return out;
        }
        Dialect d = plan.target().dialect();
        for (TableMapping m : plan.tables()) {
            List<String[]> checks =
                    target.query(
                            CHECKS,
                            (rs, n) -> new String[] {rs.getString(1), rs.getString(2)},
                            d.qualify(m.target().name()));
            for (String[] check : checks) {
                Long rows = target.queryForObject(check[1], Long.class);
                if (rows != null && rows > 0) {
                    out.merge(
                            m,
                            rows + " rows violate the foreign key " + check[0],
                            (a, b) -> a + "; " + b);
                }
            }
        }
        return out;
    }
}
