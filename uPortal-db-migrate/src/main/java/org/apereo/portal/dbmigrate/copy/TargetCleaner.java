package org.apereo.portal.dbmigrate.copy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.apereo.portal.dbmigrate.Vendor;
import org.apereo.portal.dbmigrate.plan.ColumnMapping;
import org.apereo.portal.dbmigrate.plan.MigrationPlan;
import org.apereo.portal.dbmigrate.plan.TableMapping;
import org.apereo.portal.dbmigrate.plan.TablePart;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.schema.ForeignKey;
import org.apereo.portal.dbmigrate.schema.Names;
import org.apereo.portal.dbmigrate.schema.Table;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@code --clear-target}: deletes the rows of every table the run will load, children first, in one
 * transaction, so a schema created by {@code dataInit} can serve as the empty target. Generator
 * tables and tables the run does not load are left alone.
 */
public final class TargetCleaner {

    private TargetCleaner() {}

    /**
     * Deletes the rows and returns how many were deleted.
     *
     * @param hold called in each transaction before it deletes; it throws to stop
     */
    public static long clear(
            MigrationPlan plan, JdbcTemplate target, TransactionTemplate tx, Runnable hold) {
        List<TablePart> all = new ArrayList<>();
        plan.tables().forEach(m -> all.add(TablePart.whole(m)));
        return clear(plan, all, target, tx, hold);
    }

    /**
     * Deletes the rows of some parts of the plan's tables.
     *
     * @param parts in load order, parents first
     */
    static long clear(
            MigrationPlan plan,
            List<TablePart> parts,
            JdbcTemplate target,
            TransactionTemplate tx,
            Runnable hold) {
        Dialect d = plan.target().dialect();
        List<TablePart> reversed = new ArrayList<>(parts);
        Collections.reverse(reversed);
        Set<String> cleared = new HashSet<>();
        for (TablePart p : reversed) {
            TableMapping m = p.table();
            cleared.add(m.target().key());
            for (ColumnMapping cm : m.columns()) {
                if (cm.pair().target().postgresLargeObject()) {
                    PostgresLargeObjects.unlink(
                            target,
                            tx,
                            d.qualify(m.target().name()),
                            cm.pair().target(),
                            p.targetCondition(d),
                            d,
                            hold);
                }
            }
        }
        Map<String, TableMapping> truncate = truncatable(plan, reversed);
        Long deleted =
                tx.execute(
                        status -> {
                            hold.run();
                            long n = 0;
                            if (!truncate.isEmpty()) {
                                List<String> names = new ArrayList<>();
                                for (TableMapping m : truncate.values()) {
                                    names.add(d.qualify(m.target().name()));
                                    n += Math.max(0, m.targetRows());
                                }
                                target.execute("TRUNCATE TABLE " + String.join(", ", names));
                            }
                            // Self-references and cycles first, or MySQL refuses row by row
                            for (TableMapping m : plan.tables()) {
                                for (ForeignKey fk : m.deferredForeignKeys()) {
                                    if (!cleared.contains(Names.key(fk.referencedTable()))) {
                                        continue;
                                    }
                                    List<String> sets = new ArrayList<>();
                                    for (String col : fk.columns()) {
                                        sets.add(d.quote(col) + " = NULL");
                                    }
                                    target.update(
                                            "UPDATE "
                                                    + d.qualify(m.target().name())
                                                    + " SET "
                                                    + String.join(", ", sets));
                                }
                            }
                            for (TablePart p : reversed) {
                                if (truncate.containsKey(p.table().target().key())) {
                                    continue;
                                }
                                String condition = p.targetCondition(d);
                                n +=
                                        target.update(
                                                "DELETE FROM "
                                                        + d.qualify(p.table().target().name())
                                                        + (condition == null
                                                                ? ""
                                                                : " WHERE " + condition));
                            }
                            return n;
                        });
        return deleted == null ? 0 : deleted;
    }

    /**
     * The tables to empty with one TRUNCATE, by target table key. A DELETE makes PostgreSQL look up
     * each row in every table that references it, which reads that whole table when the foreign key
     * has no index (UP_PERSON_ATTR in 5.17), and leaves dead rows that slow the copy down. TRUNCATE
     * names every table that references one of its tables, so a table that another one outside the
     * copy references isn't among them. The other vendors have no TRUNCATE like it.
     */
    static Map<String, TableMapping> truncatable(MigrationPlan plan, List<TablePart> parts) {
        Map<String, TableMapping> out = new TreeMap<>();
        if (plan.target().vendor() != Vendor.POSTGRESQL || parts.isEmpty()) {
            return out;
        }
        Dialect d = plan.target().dialect();
        for (TablePart p : parts) {
            if (p.targetCondition(d) == null) {
                out.put(p.table().target().key(), p.table());
            }
        }
        for (TableMapping m : plan.tables()) {
            // With a filter, 0 counts only the rows of this run; the portal has others there
            if (m.targetRows() == 0 && m.targetFilter() == null) {
                out.put(m.target().key(), m);
            }
        }
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Table t : plan.target().tables()) {
                if (out.containsKey(t.key())) {
                    continue;
                }
                for (ForeignKey fk : t.foreignKeys()) {
                    changed |= out.remove(Names.key(fk.referencedTable())) != null;
                }
            }
        }
        return out;
    }
}
