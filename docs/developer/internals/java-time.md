# Dates and times

This page is for maintainers who store, compare or aggregate dates and times. It says which
`java.time` type to use, how each one is stored, how the event statistics cut time into intervals,
and how to test all that in another time zone. The decision for `java.time` is [ADR
0007](../adr/0007-replace-joda-time-with-java-time.md). The changed classes are in [the upgrade
guide](../../UPGRADING-6.0.md#joda-time-removed-from-the-database-mappings-and-the-event-aggregation-api).

## Which type

| Meaning | Type | Examples |
| --- | --- | --- |
| A point in time | `Instant` | Event timestamps, cookie dates, the status of the aggregation |
| A time that belongs to a calendar | `ZonedDateTime` in the JVM's zone | Starts and ends of aggregation intervals, ranges of reports |
| A day | `LocalDate` | Terms, the date dimension, report forms |
| A time of day | `LocalTime` | The time dimension |
| A day of each year | `MonthDay` | Quarters |
| A setting such as `P1D` | `Duration`, or `TemporalAmount` if it may have days or months | `purgeDelay`, `maximumLockDuration` |

`MigrationFreezeRulesTest` refuses any use of Joda-Time.

## Storage

| Field | Column | How |
| --- | --- | --- |
| `Instant` | A timestamp without a zone | UTC clock time, through `hibernate.jdbc.time_zone=UTC` |
| `LocalDate` | `DATE` | `LocalDateColumnConverter`: a `java.sql.Date` at the JVM's midnight |
| `LocalTime` | `TIME` (`DATE` on Oracle) | `LocalTimeColumnConverter`: the time of day on 1970-01-01 in UTC |
| `MonthDay` | Text | `MonthDayColumnConverter`: `--MM-dd` |

**The converters for dates and times differ on purpose.** Hibernate binds a `TIME` with the calendar
of `hibernate.jdbc.time_zone` and a `DATE` without it. With `Time.valueOf` in the time converter,
stored times would move by the offset of the JVM's zone. If a later version of Hibernate binds
`DATE` with the UTC calendar, each date is stored a day early in the zones ahead of UTC.
`JavaTimeColumnStorageTest` in `uPortal-core` then fails first, with the name of the converter to
change.

Cut a value from the clock to milliseconds, as the existing code does:
`Instant.now().truncatedTo(ChronoUnit.MILLIS)`. The columns hold microseconds, and the events and
the API have milliseconds.

Code that writes with plain JDBC doesn't get the UTC setting. See [Hibernate in
uPortal](hibernate.md#rules-for-daos).

## Intervals of the statistics

`AggregationInterval.determineStart` and `AggregationIntervalHelperImpl` find the interval of an
event in the JVM's zone:

* Minutes, five minutes and hours are cut in the event's own UTC offset.
* Days and longer intervals start at local midnight. If midnight repeats, the start takes the
  event's offset.
* Terms start at their stored midnight (`AcademicTermDetail.getStartDateTime`).

`ZonedDateTime.truncatedTo` alone isn't enough. It gave another result than uPortal 5.17 in 27 of
532 recorded cases, all in zones that change their clocks at midnight or by a part of an hour
(Pacific/Chatham, Australia/Lord_Howe, America/Havana, Atlantic/Azores). In Chatham the next
interval would be the same one again, and a report would run until memory ends.
`AggregationIntervalJodaParityTest` compares with the recorded results of 5.17 and steps through
such days.

The statistics depend on the JVM's zone, so a portal shouldn't change it. `JvmTimeZoneCheck` warns
at startup about ids such as `EST`, which 5.17 read as another zone.

## Limits

* **The repeated hour in autumn.** Rows of the statistics have a local date and time as their key
  and no UTC offset. In a zone with daylight saving time, events of the second pass through that
  hour are missing from the statistics of hours and minutes. The statistics of the day are right.
  The golden file `aggregation/America_New_York.txt` has the line "HOUR rows sum to 6, DAY row
  counts 8" for it. A fix needs the offset in the natural id of the six aggregation tables, and a
  rule in the copy tool that fills it.
* **Australia/Lord_Howe.** Its clocks go back by half an hour. The hourly interval doesn't get past
  that moment, so the hourly statistics of that day don't finish.
* **Old local times.** 5.17 stored seven columns in the JVM's local time. The copy tool converts
  them, and takes the earlier instant for a time in the repeated hour. See [the upgrade
  guide](../../UPGRADING-6.0.md#timestamps-are-stored-in-utc).

## Test in other zones

`EntityRoundTripGoldenTest` and `AggregationGoldenTest` run in UTC, America/New_York and
Australia/Sydney by themselves (`JvmTimeZone.GOLDEN_ZONES`). Sydney is there because only a zone
ahead of UTC shows a date that is stored a day early.

Run everything else in another zone like this:

```sh
TZ=Australia/Sydney ./gradlew test
```

`TZ` is an input of each test task, so Gradle runs the tests again for each zone. A zone from
`JAVA_TOOL_OPTIONS` isn't, and needs `--rerun`.

Use dates of past years in tests. The rules for a future date can change with an update of the JDK.
