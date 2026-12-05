# Handoff: code-page-scan-order

## Report

Branch `fix/code-page-scan-order` in uPortal, from `feat/uportal-6` at `9104e88ff`. One fix commit
with its test. Found on the nightly set of uPortal-start's `fix/nightly-failures` branch. The
coordinator opened this topic because `fix/nightly-failures` was already staged.

## Cause

G-migrate oracle-xe-21 to sqlserver-2025 (uPortal-start Integration nightly run 47535788504, job
145724690106, uPortal `3e99142`) failed after "Reading the target schema", before any table was
copied:

```text
ERROR: ConnectionCallback; bad SQL grammar [] / ORA-00960: ambiguous column naming in select list
```

The plan's code page check (`TargetCodePageChecks.scan`, MOD-I202) runs only when a target
column's character set is narrower than Unicode, which today means SQL Server. It reads each
source row's primary key and text value and orders the rows by the key columns' names, so the
example in its error is the row with the lowest key. When the text column is itself the primary
key, such as `UP_SEQUENCE.SEQUENCE_NAME`, the select list has its name twice. Oracle refuses to
order by such a name (ORA-00960). MySQL, MariaDB and HSQLDB accept it. The copy tool never
ran for this pair before this run, because Oracle XE failed to start in the earlier nightly runs.

## Fix

The scan orders by the key columns' positions (`ORDER BY 1, 2`). Every vendor accepts it, and it
can't be ambiguous.

## Evidence

`TargetCodePageChecksTest.aTextColumnInThePrimaryKeyIsReadOnOracle` puts an emoji into
`UP_SEQUENCE.SEQUENCE_NAME` and gives that column a windows-1252 target. Its source refuses an
`ORDER BY` of a name the select list has twice, with Oracle's error. On the old code the check
fails with the same `ConnectionCallback; bad SQL grammar []` as the nightly job. On the new code
the plan has one error, and it gives the row's key. The `uPortal-db-migrate` tests pass on
JDK 21 and 25, and SpotBugs doesn't report a finding.

The proof on Oracle is a later nightly run of G-migrate oracle-xe-21 to sqlserver-2025 with this
change. The test above is the evidence until then.

## Proposed LOG rows

| ID | Row |
| --- | --- |
| MOD-I? | The copy tool's code page check failed on an Oracle source whose text column is also its primary key (`UP_SEQUENCE.SEQUENCE_NAME`), with a SQL Server target. It selected the column twice and ordered by its name, which Oracle refuses (ORA-00960). Found by G-migrate oracle-xe-21 to sqlserver-2025, job 145724690106. **Fixed** (`fix(db-migrate)`): the scan orders by the key columns' positions. `TargetCodePageChecksTest` fails before the fix. Oracle proof waits for the next nightly run |
