package org.apereo.portal.dbmigrate;

import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.io.PrintStream;
import java.io.Reader;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.apereo.portal.dbmigrate.convert.WebComponentConverter;
import org.apereo.portal.dbmigrate.copy.CopyJob;
import org.apereo.portal.dbmigrate.copy.DataSources;
import org.apereo.portal.dbmigrate.copy.GeneratorPositioner;
import org.apereo.portal.dbmigrate.copy.MigrationRecord;
import org.apereo.portal.dbmigrate.copy.PostgresForeignKeys;
import org.apereo.portal.dbmigrate.copy.PostgresLargeObjects;
import org.apereo.portal.dbmigrate.copy.ResumedCopy;
import org.apereo.portal.dbmigrate.copy.TableCopier;
import org.apereo.portal.dbmigrate.copy.TargetCleaner;
import org.apereo.portal.dbmigrate.plan.ColumnMapping;
import org.apereo.portal.dbmigrate.plan.MigrationPlan;
import org.apereo.portal.dbmigrate.plan.Planner;
import org.apereo.portal.dbmigrate.plan.RawEvents;
import org.apereo.portal.dbmigrate.plan.SchemaProfile;
import org.apereo.portal.dbmigrate.plan.TableMapping;
import org.apereo.portal.dbmigrate.plan.TablePart;
import org.apereo.portal.dbmigrate.plan.TargetCodePageChecks;
import org.apereo.portal.dbmigrate.plan.TargetConstraintChecks;
import org.apereo.portal.dbmigrate.plan.TargetSettingChecks;
import org.apereo.portal.dbmigrate.report.MigrationReport;
import org.apereo.portal.dbmigrate.rules.RuleSet;
import org.apereo.portal.dbmigrate.schema.Dialect;
import org.apereo.portal.dbmigrate.schema.Names;
import org.apereo.portal.dbmigrate.schema.SchemaModel;
import org.apereo.portal.dbmigrate.schema.SchemaReader;
import org.apereo.portal.dbmigrate.schema.Table;
import org.apereo.portal.dbmigrate.types.ColumnType;
import org.apereo.portal.dbmigrate.verify.TableVerifier;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.ExitStatus;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.listener.StepExecutionListener;
import org.springframework.batch.core.step.StepExecution;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The copy migration: plan, (optionally) clear the target, copy every table in foreign-key order as
 * a Spring Batch job, position the ID generators, verify. The source is only ever read. All
 * database access goes through Spring JDBC on two HikariCP pools.
 */
public final class DbMigrate {

    /** Exit status: everything copied and verified. */
    public static final int OK = 0;

    /** Exit status: a copy, verification or generator check failed. */
    public static final int FAILED = 1;

    /** Exit status: the plan has errors (nothing was written) or the arguments are wrong. */
    public static final int PLAN_ERROR = 2;

    private final MigrationOptions options;

    /** The source columns the profiles convert (upper-case TABLE.COLUMN); null when none */
    private Set<String> conversionColumns;

    private final PrintStream out;
    private final MigrationReport report = new MigrationReport();
    private final AtomicLong maxUsedHeap = new AtomicLong();

    public DbMigrate(MigrationOptions options, PrintStream out) {
        this.options = options;
        this.out = out;
    }

    public MigrationReport report() {
        return report;
    }

    public int run() {
        report.mode = options.mode().name();
        ScheduledExecutorService memory =
                Executors.newSingleThreadScheduledExecutor(daemon("db-migrate-memory"));
        MemoryMXBean heap = ManagementFactory.getMemoryMXBean();
        var unused =
                memory.scheduleAtFixedRate(
                        () ->
                                maxUsedHeap.accumulateAndGet(
                                        heap.getHeapMemoryUsage().getUsed(), Math::max),
                        0,
                        200,
                        TimeUnit.MILLISECONDS);
        int status;
        try {
            status = execute();
        } catch (Exception e) {
            report.errors.add(DataSources.describe(e));
            status = FAILED;
        } finally {
            memory.shutdownNow();
            report.memory.put("maxUsedHeapMiB", maxUsedHeap.get() / (1024 * 1024));
            report.memory.put("maxHeapMiB", Runtime.getRuntime().maxMemory() / (1024 * 1024));
            report.finished = Instant.now();
        }
        if (status == OK && !report.success()) {
            status = FAILED;
        }
        out.println();
        out.print(report.summary());
        if (options.report() != null) {
            try {
                report.write(options.report());
                out.println("Report written to " + options.report().toAbsolutePath());
            } catch (IOException e) {
                out.println("Could not write the report: " + e);
                status = FAILED;
            }
        }
        return status;
    }

    private int execute() throws Exception {
        options(report.options);
        SchemaProfile sourceProfile = SchemaProfile.load(options.sourceProfile());
        SchemaProfile targetProfile = SchemaProfile.load(options.targetProfile());
        RuleSet userRules = RuleSet.empty();
        for (Path p : options.ruleFiles()) {
            try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                userRules.add(r, p.toString());
            }
        }
        // A copy into a newer profile can convert values on the way (from-<source>.rules)
        RuleSet conversions =
                targetProfile.conversionsFrom(
                        sourceProfile.name(),
                        options.sourceZone() == null ? "UTC" : options.sourceZone().getId());
        conversionColumns = conversions == null ? null : conversions.transformedColumns();
        RuleSet rules =
                conversions != null && options.sourceZone() != null
                        ? conversions.merge(userRules)
                        : userRules;
        // These two need no zone. With a zone, the rules can be the conversions themselves
        if (conversions != null) {
            List.copyOf(conversions.excludes()).forEach(rules::exclude);
        }
        if (conversions != null && conversions.convertsPortlets()) {
            rules.convertPortlets();
        }
        // Rules for the target's own generators (e.g. portlet tables) also position them
        targetProfile.generators().addRules(rules);
        options.excludes().forEach(rules::exclude);
        if (options.skipRawEvents()) {
            rules.exclude(MigrationOptions.RAW_EVENTS_TABLE);
        }

        // Per side: a copy reader or writer per parallel table, a verification reader, metadata
        int poolSize = options.threads() * 2 + 2;
        HikariDataSource sourceDs = null;
        HikariDataSource targetDs = null;
        try {
            sourceDs =
                    DataSources.pool(
                            options.source(),
                            DataSources.detect(options.source()),
                            false,
                            poolSize);
            targetDs =
                    DataSources.pool(
                            options.target(), DataSources.detect(options.target()), true, poolSize);
            return execute(sourceProfile, targetProfile, rules, sourceDs, targetDs);
        } finally {
            DataSources.close(sourceDs);
            DataSources.close(targetDs);
        }
    }

    private int execute(
            SchemaProfile sourceProfile,
            SchemaProfile targetProfile,
            RuleSet rules,
            HikariDataSource sourceDs,
            HikariDataSource targetDs)
            throws Exception {
        log("Reading the source schema: " + options.source());
        SchemaModel source = SchemaReader.read(sourceDs, options.source().schema());
        log("Reading the target schema: " + options.target());
        SchemaModel target = SchemaReader.read(targetDs, options.target().schema());
        describe(report.source, options.source(), source);
        describe(report.target, options.target(), target);

        MigrationPlan plan =
                new Planner(
                                sourceProfile,
                                targetProfile,
                                rules,
                                options.rawEvents() == RawEvents.Selection.OLDER
                                        ? List.of(RawEvents.TABLE)
                                        : options.includes())
                        .plan(source, target);
        JdbcTemplate sourceJdbc = new JdbcTemplate(sourceDs);
        JdbcTemplate targetJdbc = new JdbcTemplate(targetDs);
        boolean older = options.rawEvents() == RawEvents.Selection.OLDER;
        MigrationRecord.Copy copy =
                older ? MigrationRecord.Copy.OLDER_RAW_EVENTS : MigrationRecord.Copy.FIRST;
        MigrationRecord record = MigrationRecord.read(target, targetJdbc);
        LocalDateTime before = older ? splitOfTheFirstCopy(plan, record) : null;
        LocalDateTime split =
                older && before == null
                        ? null
                        : RawEvents.select(
                                plan,
                                options.rawEvents(),
                                before,
                                LocalDateTime.ofInstant(options.clock().instant(), ZoneOffset.UTC),
                                sourceJdbc,
                                targetJdbc);
        refuseUsedTarget(plan, record, before, sourceJdbc, targetJdbc);
        PlatformTransactionManager targetTransactions = CopyJob.transactions(targetDs);
        TransactionTemplate targetTx = new TransactionTemplate(targetTransactions);
        checkWithDatabases(plan, record, rules, sourceJdbc, targetJdbc);
        if ((options.resume() || options.clearTarget())
                && !older
                && plan.tables().stream().anyMatch(m -> m.targetRows() > 0)
                && !RawEvents.showsWhetherAPortalRan(target, targetJdbc)) {
            plan.warn(
                    "The target has rows, but no raw events and no date of the statistics. So this"
                            + " run can't tell whether people have used it, and deletes what"
                            + " differs from the source. A portal can keep its raw events in"
                            + " another database (RawEventsJdbcUrl)");
        }
        planReport(plan);
        if (plan.hasErrors()) {
            log("The plan has errors; nothing was written.");
            return PLAN_ERROR;
        }
        if (options.mode() == MigrationOptions.Mode.DRY_RUN) {
            log("Dry run: nothing was written.");
            return OK;
        }

        Map<String, List<TablePart>> parts = new HashMap<>();
        for (TableMapping m : plan.tables()) {
            parts.put(
                    m.key(), TablePart.split(m, options.partRows(), source.dialect(), sourceJdbc));
        }
        if (options.mode() == MigrationOptions.Mode.COPY) {
            // Someone may take this run for dead and start another one
            Runnable hold = () -> record.hold(copy);
            record.start(copy, plan, split, options.clock().instant(), targetTx);
            if (options.clearTarget()) {
                log("Clearing " + plan.tables().size() + " target tables");
                report.clearedRows = TargetCleaner.clear(plan, targetJdbc, targetTx, hold);
            }
            long start = System.nanoTime();
            Map<String, List<TablePart>> toCopy = parts;
            if (options.resume()) {
                log("Looking for what an earlier run copied");
                ResumedCopy resumed = resume(plan, parts, sourceDs, targetDs, targetTx, hold);
                toCopy = resumed.remaining();
                report.clearedRows = resumed.clearedRows();
            }
            boolean skipForeignKeys = PostgresForeignKeys.canSkip(plan, targetJdbc, targetTx);
            if (target.vendor() == Vendor.POSTGRESQL) {
                log(
                        skipForeignKeys
                                ? "Foreign keys are checked after the copy, all rows at once"
                                : "Foreign keys are checked for each row, which takes about twice"
                                        + " as long as after the copy. That needs a superuser, or"
                                        + " GRANT SET ON PARAMETER session_replication_role, and"
                                        + " tables without triggers, rules and deferrable unique"
                                        + " keys of the site's own");
            }
            try (CopyJob job = new CopyJob()) {
                TableCopier copier =
                        new TableCopier(
                                sourceDs,
                                source.dialect(),
                                targetDs,
                                target.dialect(),
                                targetTransactions,
                                job.repository(),
                                options.batchSize(),
                                options.fetchSize(),
                                progress(parts, hold),
                                skipForeignKeys);
                JobExecution execution = job.run(plan, toCopy, copier, options.threads());
                copyReport(plan, toCopy, execution);
            }
            if (report.success()) {
                checkForeignKeys(plan, targetJdbc);
            }
            report.copyMillis = (System.nanoTime() - start) / 1_000_000;
            if (!report.success()) {
                log("The copy failed; generators are not positioned and nothing is verified.");
                return FAILED;
            }
            hold.run();
            log("Positioning ID generators");
            report.generators.addAll(
                    GeneratorPositioner.run(plan, sourceJdbc, targetJdbc, targetTx, true));
            report.identities.addAll(
                    GeneratorPositioner.resetIdentities(plan, targetJdbc, targetTx));
        } else {
            report.generators.addAll(
                    GeneratorPositioner.run(plan, sourceJdbc, targetJdbc, targetTx, false));
        }
        if (options.mode() == MigrationOptions.Mode.VERIFY_ONLY
                && !older
                && record.hasFirstCopy()
                && !record.mayBeInUse()) {
            // Whoever reads SUCCESS starts the portal, and nothing would then protect its data
            report.errors.add(
                    "The first copy into this target hasn't finished, whatever this check finds. "
                            + FINISH_IT);
        }
        if (options.verify() || options.mode() == MigrationOptions.Mode.VERIFY_ONLY) {
            long start = System.nanoTime();
            verify(plan, parts, sourceDs, targetDs);
            report.verifyMillis = (System.nanoTime() - start) / 1_000_000;
        }
        if (!report.success()) {
            return FAILED;
        }
        if (options.mode() == MigrationOptions.Mode.COPY) {
            record.finish(copy, options.clock().instant(), targetTx);
        }
        return OK;
    }

    // ------------------------------------------------------------------ checks

    /** Where the first copy split the raw events, for the second one; an error when unknown. */
    private LocalDateTime splitOfTheFirstCopy(MigrationPlan plan, MigrationRecord record) {
        LocalDateTime given = options.rawEventsBefore();
        if (!record.hasFirstCopy()) {
            if (given == null) {
                plan.error(
                        "The target has no record of a first copy ("
                                + SchemaModel.RECORD_TABLE
                                + "). --raw-events older belongs after one with --raw-events"
                                + " recent. If that table was deleted, add --raw-events-before with"
                                + " the date that the first copy reported");
            }
            return given;
        }
        if (!record.mayBeInUse()) {
            plan.error("The first copy into this target hasn't finished. " + FINISH_IT);
            return null;
        }
        LocalDateTime recorded = record.rawEventsFrom();
        if (recorded == null) {
            plan.error(
                    "The first copy into this target didn't leave older raw events for a second one"
                            + " (--raw-events recent)");
        } else if (given != null && !given.equals(recorded)) {
            plan.error(
                    "--raw-events-before "
                            + given
                            + " isn't the date of the first copy into this target, "
                            + recorded
                            + ". Leave the option out");
            return null;
        }
        return recorded;
    }

    private static final String FINISH_IT =
            "If nobody has used the target yet, run the first copy again with --resume: it keeps"
                    + " what is complete, checks it and finishes. If people have used it, never run"
                    + " the first copy again, because it would delete what they changed";

    private static final String REHEARSAL =
            ". For a rehearsal, see \"Plan the copy of a large database\" in UPGRADING-6.0.md";

    private static final String NEW_TARGET =
            "use a new target: an empty database, dataInit, and one start and stop of the portal,"
                    + " which creates the tables of the portlets";

    /** Runs that delete rows must not meet a target that people have used. */
    private void refuseUsedTarget(
            MigrationPlan plan,
            MigrationRecord record,
            LocalDateTime before,
            JdbcTemplate source,
            JdbcTemplate target) {
        if (plan.hasErrors() || options.mode() == MigrationOptions.Mode.VERIFY_ONLY) {
            return;
        }
        if (options.rawEvents() == RawEvents.Selection.OLDER) {
            RawEvents.refuseEventsOfTheTarget(
                    plan,
                    before,
                    options.rawEventsBefore() == null
                            ? "Look at those events first"
                            : "Give the date that the first copy reported",
                    source,
                    target);
            return;
        }
        // A dry run that deletes nothing may look at any target
        if (record.mayBeInUse()
                && !options.discardTargetChanges()
                && (options.mode() == MigrationOptions.Mode.COPY || options.clearTarget())) {
            plan.error(
                    "The copy into this target has finished (table "
                            + SchemaModel.RECORD_TABLE
                            + "), and people may have used it since. Another copy would delete what"
                            + " they changed. "
                            + (record.rawEventsFrom() == null
                                    ? ""
                                    : "For the other raw events, use --raw-events older. ")
                            + "To copy everything again, "
                            + NEW_TARGET
                            + REHEARSAL);
            return;
        }
        if (record.hasFirstCopy()
                && !record.firstCopyHasTheTablesOf(plan)
                && !options.discardTargetChanges()
                && (options.mode() == MigrationOptions.Mode.COPY || options.clearTarget())) {
            plan.error(
                    "The first copy into this target hasn't finished, and it had other tables than"
                            + " this run. Finishing this one would leave the others incomplete. Use"
                            + " the same --include, --exclude, --skip-raw-events and --rules as"
                            + " before, or "
                            + NEW_TARGET
                            + REHEARSAL);
            return;
        }
        if (options.resume()) {
            String advice =
                    (record.hasFirstCopy()
                                    ? ""
                                    : "To copy the other raw events, use --raw-events older with"
                                            + " --raw-events-before and the date that the first"
                                            + " copy reported. ")
                            + "If nobody has used the target yet, "
                            + NEW_TARGET
                            + (plan.table(RawEvents.TABLE) == null
                                    ? ". This run doesn't copy UP_RAW_EVENTS: if all it holds in"
                                            + " the target is from the first start, delete those"
                                            + " rows there and run this again"
                                    : "");
            RawEvents.refuseNewerTarget(plan, advice, source, target);
            if (!plan.hasErrors()) {
                RawEvents.refuseEventsOfTheTarget(plan, null, advice, source, target);
            }
            if (!record.hasFirstCopy()) {
                plan.warn(
                        "The target has no record of an earlier copy ("
                                + SchemaModel.RECORD_TABLE
                                + "), so only its raw events and statistics can show that people"
                                + " have used it. This run deletes what differs from the source");
            }
        } else if (options.clearTarget() && !options.discardTargetChanges()) {
            RawEvents.refuseNewerTarget(
                    plan, "To be safe, " + NEW_TARGET + REHEARSAL, source, target);
        }
    }

    /**
     * Checks that need the databases: row counts, an empty target, and on a PostgreSQL source that
     * every large object reference resolves and no undeclared column holds OIDs.
     */
    private void checkWithDatabases(
            MigrationPlan plan,
            MigrationRecord record,
            RuleSet rules,
            JdbcTemplate s,
            JdbcTemplate t) {
        // Refused already, and no flag for full tables would help
        boolean refused = options.rawEvents() != RawEvents.Selection.OLDER && record.mayBeInUse();
        Dialect sd = plan.source().dialect();
        Dialect td = plan.target().dialect();
        if (plan.source().vendor() == Vendor.POSTGRESQL) {
            checkPostgresLobs(plan, s);
        }
        if (rules.convertsPortlets()) {
            WebComponentConverter.apply(plan, s);
        }
        for (TableMapping m : plan.tables()) {
            m.sourceRows(
                    count(s, sd.qualify(m.source().name()), m.sourceFilter())
                            + m.addedRows().size());
            m.targetRows(count(t, td.qualify(m.target().name()), m.targetFilter()));
            if (m.targetRows() > 0
                    && !refused
                    && options.mode() == MigrationOptions.Mode.COPY
                    && !options.clearTarget()
                    && !options.resume()) {
                plan.error(
                        "Target table "
                                + m.target().name()
                                + " already has "
                                + m.targetRows()
                                + " rows, and the target must be empty. Only if nobody has used it"
                                + " yet, pass --clear-target, or --resume to go on with a copy that"
                                + " stopped");
            }
        }
        checkSourceZone(plan, s);
        if (options.mode() != MigrationOptions.Mode.VERIFY_ONLY) {
            // A target constraint the source rows violate fails here, not half-way through
            TargetConstraintChecks.check(plan, s);
            // So does text the target's character set can't hold (MOD-I202)
            TargetCodePageChecks.check(plan, s, t);
            // The portal expects this, not the copy
            TargetSettingChecks.check(plan, t);
        }
    }

    /**
     * A copy from 5.17 into 6.0 converts the columns 5.17 stored as the JVM's local clock time to
     * UTC, with the zone of {@code --source-zone} (MOD-I141). Without that zone, a column that
     * holds a value fails the plan: the copy can't know what the times mean.
     */
    private void checkSourceZone(MigrationPlan plan, JdbcTemplate s) {
        if (conversionColumns == null) {
            if (options.sourceZone() != null) {
                plan.error(
                        "--source-zone applies only to a copy from "
                                + options.sourceProfile()
                                + " into a profile that converts local times"
                                + " (--target-profile 6.0)");
            }
            return;
        }
        if (options.sourceZone() != null) {
            return;
        }
        Dialect sd = plan.source().dialect();
        for (TableMapping m : plan.tables()) {
            for (ColumnMapping cm : m.sourcedColumns()) {
                String column = m.source().name() + "." + cm.source().name();
                if (!conversionColumns.contains(Names.key(column))) {
                    continue;
                }
                long values =
                        count(
                                s,
                                sd.qualify(m.source().name()),
                                sd.quote(cm.source().name()) + " IS NOT NULL");
                if (values > 0) {
                    plan.error(
                            column
                                    + " holds "
                                    + values
                                    + " values written in the local time of the source portal's"
                                    + " JVM;"
                                    + " pass --source-zone with that JVM's zone (for example"
                                    + " --source-zone America/New_York) to convert them to UTC");
                }
            }
        }
    }

    private void checkPostgresLobs(MigrationPlan plan, JdbcTemplate s) {
        Dialect sd = plan.source().dialect();
        for (TableMapping m : plan.tables()) {
            String table = sd.qualify(m.source().name());
            List<String> filters = new ArrayList<>();
            for (ColumnMapping cm : m.sourcedColumns()) {
                ColumnType st = cm.pair().source();
                if (st.postgresLargeObject()) {
                    long dangling =
                            PostgresLargeObjects.count(
                                    s,
                                    PostgresLargeObjects.countDanglingSql(
                                            table, st, m.sourceFilter(), sd));
                    if (dangling > 0) {
                        String what =
                                dangling
                                        + " rows of "
                                        + m.source().name()
                                        + "."
                                        + cm.source().name()
                                        + " reference large objects that no longer exist"
                                        + " (vacuumlo removes them, MOD-I24)";
                        if (options.missingLobPolicy()
                                == MigrationOptions.MissingLobPolicy.SKIP_ROW) {
                            plan.warn(what + "; those rows are skipped (--missing-lob skip-row)");
                            filters.add(
                                    "(" + PostgresLargeObjects.resolvableCondition(st, sd) + ")");
                        } else {
                            plan.error(
                                    what + "; pass --missing-lob skip-row to copy the other rows");
                        }
                    }
                } else if (st.family() == ColumnType.Family.STRING
                        && "text".equals(cm.source().typeName())) {
                    long oids =
                            PostgresLargeObjects.count(
                                    s,
                                    PostgresLargeObjects.countUndeclaredSql(
                                            table, cm.source().name(), sd));
                    if (oids > 0) {
                        plan.error(
                                m.source().name()
                                        + "."
                                        + cm.source().name()
                                        + " holds "
                                        + oids
                                        + " large-object OIDs but is not declared; add the rule"
                                        + " 'lob-oid "
                                        + m.source().name()
                                        + "."
                                        + cm.source().name()
                                        + "' or the data would be copied as numbers");
                    }
                }
            }
            if (!filters.isEmpty()) {
                if (m.sourceFilter() != null) {
                    filters.add(0, "(" + m.sourceFilter() + ")");
                }
                m.sourceFilter(String.join(" AND ", filters));
            }
        }
        report.plan.put(
                "sourceLargeObjects",
                PostgresLargeObjects.count(s, "SELECT count(*) FROM pg_largeobject_metadata"));
    }

    private static long count(JdbcTemplate jdbc, String qualifiedTable, String filter) {
        Long n =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM "
                                + qualifiedTable
                                + (filter == null ? "" : " WHERE " + filter),
                        Long.class);
        return n == null ? 0 : n;
    }

    // ------------------------------------------------------------------ copy

    /** Logs each part when it is copied, because a large copy runs for minutes or hours. */
    private StepExecutionListener progress(Map<String, List<TablePart>> parts, Runnable hold) {
        Map<String, TablePart> byStep = new HashMap<>();
        parts.values().forEach(t -> t.forEach(p -> byStep.put(TableCopier.copyStepName(p), p)));
        return new StepExecutionListener() {
            @Override
            public void beforeStep(StepExecution step) {
                hold.run();
            }

            @Override
            public ExitStatus afterStep(StepExecution step) {
                TablePart p = byStep.get(step.getStepName());
                int of = parts.get(p.table().key()).size();
                log(
                        String.format(
                                Locale.ROOT,
                                "%s %-34s %,12d rows in %,.1f s%s",
                                step.getStatus() == BatchStatus.COMPLETED ? "Copied" : "FAILED",
                                p.table().source().name(),
                                step.getWriteCount(),
                                Duration.between(step.getStartTime(), LocalDateTime.now())
                                                .toMillis()
                                        / 1000.0,
                                of == 1 ? "" : ", part " + (p.number() + 1) + " of " + of));
                return null;
            }
        };
    }

    /** Fills the report from the job's step executions. */
    private void copyReport(
            MigrationPlan plan, Map<String, List<TablePart>> parts, JobExecution execution) {
        Map<String, StepExecution> steps = new HashMap<>();
        if (execution != null) {
            for (StepExecution s : execution.getStepExecutions()) {
                steps.put(s.getStepName(), s);
            }
            report.plan.put("batchJobStatus", execution.getStatus().name());
        }
        int i = 0;
        for (TableMapping m : plan.tables()) {
            MigrationReport.TableEntry entry = report.tables.get(i++);
            List<TablePart> tableParts = parts.get(m.key());
            entry.parts = tableParts.size();
            List<StepExecution> copies = new ArrayList<>();
            for (TablePart part : tableParts) {
                StepExecution copy = steps.get(TableCopier.copyStepName(part));
                if (copy != null) {
                    copies.add(copy);
                }
            }
            // No parts: an earlier run copied the table, and only its deferred keys are loaded
            if (copies.isEmpty() && !tableParts.isEmpty()) {
                entry.error = "not copied: a table it references failed";
                entry.verify = "SKIPPED";
                continue;
            }
            entry.copiedRows = copies.stream().mapToLong(StepExecution::getWriteCount).sum();
            entry.copyMillis = millis(copies);
            entry.batchCommits = copies.stream().mapToLong(StepExecution::getCommitCount).sum();
            StepExecution failed =
                    copies.stream()
                            .filter(c -> c.getStatus() != BatchStatus.COMPLETED)
                            .findFirst()
                            .orElse(null);
            if (failed != null || copies.size() < tableParts.size()) {
                entry.error = failed == null ? "not every part of it was copied" : failure(failed);
                entry.verify = "SKIPPED";
                continue;
            }
            StepExecution deferred = steps.get(TableCopier.deferredStepName(m));
            if (deferred != null) {
                entry.deferredRows = deferred.getWriteCount();
                if (deferred.getStatus() != BatchStatus.COMPLETED) {
                    entry.error = failure(deferred);
                    entry.verify = "SKIPPED";
                } else {
                    log(
                            "Loaded the deferred foreign keys of "
                                    + m
                                    + ": "
                                    + entry.deferredRows
                                    + " rows");
                }
            } else if (!m.deferredForeignKeys().isEmpty()) {
                entry.error = "deferred foreign keys not loaded: an earlier step failed";
                entry.verify = "SKIPPED";
            }
        }
    }

    private void checkForeignKeys(MigrationPlan plan, JdbcTemplate target) {
        Map<TableMapping, String> violations = PostgresForeignKeys.violations(plan, target);
        int i = 0;
        for (TableMapping m : plan.tables()) {
            MigrationReport.TableEntry entry = report.tables.get(i++);
            if (violations.containsKey(m)) {
                entry.error = violations.get(m);
                entry.verify = "SKIPPED";
            }
        }
    }

    /** From the first step's start to the last one's end: the parts of a table run in parallel. */
    private static long millis(List<StepExecution> steps) {
        LocalDateTime start = null;
        LocalDateTime end = null;
        for (StepExecution s : steps) {
            LocalDateTime from = s.getStartTime();
            LocalDateTime to = s.getEndTime();
            if (from == null || to == null) {
                continue;
            }
            start = start == null || from.isBefore(start) ? from : start;
            end = end == null || to.isAfter(end) ? to : end;
        }
        return start == null ? 0 : Duration.between(start, end).toMillis();
    }

    private static String failure(StepExecution s) {
        if (s.getFailureExceptions().isEmpty()) {
            return s.getStatus() + " " + s.getExitStatus().getExitDescription();
        }
        return DataSources.describe(s.getFailureExceptions().get(0));
    }

    private ResumedCopy resume(
            MigrationPlan plan,
            Map<String, List<TablePart>> parts,
            HikariDataSource sourceDs,
            HikariDataSource targetDs,
            TransactionTemplate targetTx,
            Runnable hold) {
        ExecutorService readers = Executors.newCachedThreadPool(daemon("db-migrate-resume-read"));
        try {
            ResumedCopy resumed =
                    ResumedCopy.prepare(
                            plan,
                            parts,
                            verifier(plan, sourceDs, targetDs, readers),
                            new JdbcTemplate(sourceDs),
                            new JdbcTemplate(targetDs),
                            targetTx,
                            hold);
            int i = 0;
            long kept = 0;
            for (TableMapping m : plan.tables()) {
                long rows = resumed.keptRows(m);
                report.tables.get(i++).keptRows = rows;
                kept += rows;
            }
            log(
                    "Kept "
                            + kept
                            + " rows of an earlier run and cleared "
                            + resumed.clearedRows()
                            + " that were incomplete");
            return resumed;
        } finally {
            readers.shutdownNow();
        }
    }

    // ------------------------------------------------------------------ verify

    private TableVerifier verifier(
            MigrationPlan plan,
            HikariDataSource sourceDs,
            HikariDataSource targetDs,
            ExecutorService readers) {
        return new TableVerifier(
                sourceDs,
                plan.source().dialect(),
                targetDs,
                plan.target().dialect(),
                options.fetchSize(),
                readers);
    }

    private void verify(
            MigrationPlan plan,
            Map<String, List<TablePart>> parts,
            HikariDataSource sourceDs,
            HikariDataSource targetDs) {
        ExecutorService pool =
                Executors.newFixedThreadPool(options.threads(), daemon("db-migrate-verify"));
        ExecutorService readers = Executors.newCachedThreadPool(daemon("db-migrate-verify-read"));
        try {
            TableVerifier verifier = verifier(plan, sourceDs, targetDs, readers);
            List<CompletableFuture<Void>> all = new ArrayList<>();
            int i = 0;
            for (TableMapping m : plan.tables()) {
                MigrationReport.TableEntry entry = report.tables.get(i++);
                if (entry.error != null) {
                    continue;
                }
                AtomicLong started = new AtomicLong();
                List<CompletableFuture<TableVerifier.Result>> results = new ArrayList<>();
                for (TablePart part : parts.get(m.key())) {
                    results.add(
                            CompletableFuture.supplyAsync(
                                    () -> {
                                        started.compareAndSet(0, System.nanoTime());
                                        return verifier.verify(part);
                                    },
                                    pool));
                }
                all.add(
                        CompletableFuture.allOf(results.toArray(new CompletableFuture<?>[0]))
                                .handle(
                                        (done, e) -> {
                                            entry.verifyMillis =
                                                    (System.nanoTime() - started.get()) / 1_000_000;
                                            verified(m, entry, results, e);
                                            return null;
                                        }));
            }
            CompletableFuture.allOf(all.toArray(new CompletableFuture<?>[0])).join();
            int ok = 0;
            for (MigrationReport.TableEntry e : report.tables) {
                ok += "OK".equals(e.verify) ? 1 : 0;
            }
            log("Verified " + ok + " of " + report.tables.size() + " tables");
        } finally {
            pool.shutdownNow();
            readers.shutdownNow();
        }
    }

    /** Adds up the parts of a table into its report entry. */
    private void verified(
            TableMapping m,
            MigrationReport.TableEntry entry,
            List<CompletableFuture<TableVerifier.Result>> results,
            Throwable error) {
        if (error != null) {
            entry.verify = "ERROR";
            entry.error =
                    DataSources.describe(
                            error instanceof CompletionException && error.getCause() != null
                                    ? error.getCause()
                                    : error);
            return;
        }
        TableVerifier.Result r = results.get(0).join();
        results.subList(1, results.size()).forEach(part -> r.add(part.join()));
        entry.verifiedSourceRows = r.sourceRows();
        entry.verifiedTargetRows = r.targetRows();
        entry.sourceHash = r.sourceHash();
        entry.targetHash = r.targetHash();
        entry.verify = r.matches() ? "OK" : "MISMATCH";
        if (!r.matches()) {
            log(
                    "MISMATCH "
                            + m
                            + ": rows "
                            + r.sourceRows()
                            + "/"
                            + r.targetRows()
                            + " hash "
                            + r.sourceHash()
                            + "/"
                            + r.targetHash()
                            + (entry.keptRows > 0
                                    ? ". Rows of the earlier run are among them, and --resume keeps"
                                            + " a part with the right number of rows;"
                                            + " repeat this command with --clear-target"
                                            + " instead of --resume"
                                            + (options.rawEvents() == RawEvents.Selection.OLDER
                                                    ? ""
                                                    : ", unless people have used the target")
                                    : ""));
        }
    }

    // ------------------------------------------------------------------ report

    private void planReport(MigrationPlan plan) {
        report.errors.addAll(plan.errors());
        report.warnings.addAll(plan.warnings());
        report.plan.put("tables", plan.tables().size());
        report.plan.put("excludedTables", plan.excludedTables());
        report.plan.put("sourceGeneratorTables", plan.generatorTables().size());
        report.plan.put("targetOnlyTables", plan.targetOnlyTables());
        List<Object> levels = new ArrayList<>();
        if (plan.order() != null) {
            levels.addAll(plan.order().levels());
        }
        report.plan.put("loadOrder", levels);
        List<Object> gens = new ArrayList<>();
        plan.generators().forEach(g -> gens.add(g.toString()));
        report.plan.put("generators", gens);
        long rows = 0;
        for (TableMapping m : plan.tables()) {
            MigrationReport.TableEntry e = report.table(m.source().name(), m.target().name());
            e.sourceRows = m.sourceRows();
            e.targetRowsBefore = m.targetRows();
            e.notes.addAll(m.notes());
            rows += Math.max(0, m.sourceRows());
        }
        report.plan.put("sourceRows", rows);
        log(
                "Plan: "
                        + plan.tables().size()
                        + " tables ("
                        + rows
                        + " rows) in "
                        + (plan.order() == null ? 0 : plan.order().levels().size())
                        + " foreign-key levels, "
                        + plan.generators().size()
                        + " generators, "
                        + plan.excludedTables().size()
                        + " excluded, "
                        + plan.errors().size()
                        + " errors, "
                        + plan.warnings().size()
                        + " warnings");
    }

    private void options(Map<String, Object> m) {
        m.put("batchSize", options.batchSize());
        m.put("fetchSize", options.fetchSize());
        m.put("threads", options.threads());
        m.put("partRows", options.partRows());
        m.put("clearTarget", options.clearTarget());
        m.put("discardTargetChanges", options.discardTargetChanges());
        m.put("resume", options.resume());
        m.put("verify", options.verify());
        m.put("skipRawEvents", options.skipRawEvents());
        m.put("rawEvents", options.rawEvents().name());
        m.put(
                "rawEventsBefore",
                options.rawEventsBefore() == null ? null : options.rawEventsBefore().toString());
        m.put("includes", options.includes());
        m.put("excludes", options.excludes());
        m.put("sourceProfile", options.sourceProfile());
        m.put("targetProfile", options.targetProfile());
        List<String> files = new ArrayList<>();
        options.ruleFiles().forEach(p -> files.add(p.toString()));
        m.put("rules", files);
        m.put("missingLob", options.missingLobPolicy().name());
        m.put("jvmTimeZone", java.util.TimeZone.getDefault().getID());
        m.put("java", System.getProperty("java.version"));
    }

    private static void describe(Map<String, Object> m, ConnectionSpec spec, SchemaModel model) {
        m.put("vendor", model.vendor().displayName());
        m.put("product", model.productName());
        m.put("productVersion", model.productVersion());
        m.put("driver", model.driver());
        m.put("url", spec.safeUrl());
        m.put(
                "schema",
                model.vendor().isMySqlFamily()
                        ? model.dialect().catalog()
                        : model.dialect().schema());
        int sequenceTables = 0;
        for (Table t : model.tables()) {
            sequenceTables += Planner.isSequenceTable(t) ? 1 : 0;
        }
        m.put("tables", model.tables().size());
        m.put("sequences", model.sequences().size());
        m.put("sequenceTables", sequenceTables);
    }

    private void log(String message) {
        synchronized (out) {
            out.println("[db-migrate] " + message);
        }
    }

    private static ThreadFactory daemon(String name) {
        AtomicLong n = new AtomicLong();
        return r -> {
            Thread t = new Thread(r, name + "-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        };
    }
}
