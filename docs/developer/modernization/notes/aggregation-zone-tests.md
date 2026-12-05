# Zone tests that failed on a newer JDK (`fix/aggregation-zone-tests`)

Four `uPortal-events` tests failed on the CI runner's Java 25 in runs 47525252420 (job
145690349436) and 47526753599 (job 145694915282), on a branch that doesn't touch that module. The
runner's JDK had newer time zone data, in which Cuba's rules for November 2026 changed. The tests
compared with values recorded for 2026. They now use 2020 dates, recorded again from Joda-Time
2.14.3. The topic changes tests and their recorded files only.

## Cause

The failures, from the test report of job 145690349436 (artifact 15934867429):

| Test | Message |
| --- | --- |
| `AggregationIntervalJodaParityTest.startsAndEndsAsJodaTimeDid` | 58 of 532 differ, all in America/Havana, such as `YEAR` ending at `2027-01-01T00:00:00.000-04:00` where Joda-Time gave `-05:00` |
| `AggregationIntervalJodaParityTest.daysStepForwardThroughHavanasMidnightFallBack` | expected `2026-11-01T00:00:00.000-05:00`, was `-04:00` |
| `AggregationIntervalHelperImplZoneTest.startsAQuarterOnTheMidnightOfTheInstantsOffset` | quarter start expected `2026-11-01T05:00:00Z`, was `04:00:00Z` |
| `AggregationIntervalHelperImplZoneTest.startsATermOnTheMidnightItWasStoredWith` | term start expected `2026-11-01T05:00:00Z`, was `04:00:00Z` |

In each one Havana is at -04:00 on a date after 2026-11-01, where the test expects -05:00.

What changed in the time zone database: release 2026f (2026-10-27) says "Cuba will not fall back
to -05 on 2026-11-01 and instead plans to maintain -04 through 2027-11-07" (the `NEWS` file of
`eggert/tz`, under "Release 2026f"). In its `northamerica` file the rules of 2026e,

```text
Rule	Cuba	2012	max	-	Nov	Sun>=1	0:00s	0	S
Rule	Cuba	2013	max	-	Mar	Sun>=8	0:00s	1:00	D
```

became

```text
Rule	Cuba	2012	2025	-	Nov	Sun>=1	0:00s	0	S
Rule	Cuba	2013	2026	-	Mar	Sun>=8	0:00s	1:00	D
Rule	Cuba	2027	max	-	Nov	Sun>=1	0:00s	0	S
Rule	Cuba	2028	max	-	Mar	Sun>=8	0:00s	1:00	D
```

Which JDK has which data:

| JDK | tzdata | How it was read |
| --- | --- | --- |
| This machine, OpenJDK 21.0.12.1+1 (Ubuntu) | 2026b | `ZoneRulesProvider.getVersions`, and the header of `lib/tzdb.dat` |
| This machine, OpenJDK 11.0.33+9 and 25.0.5.0.3+1 (Ubuntu) | 2026e | the same |
| Runner image `ubuntu26/20261101.186`, Temurin 25.0.5+8, the last green Java 25 job (129951137329, run 42839007230) | 2026e | `src/java.base/share/data/tzdata/VERSION` at the tag `jdk-25.0.5+8` of `openjdk/jdk25u`, which is also `jdk-25.0.5-ga` |
| Runner image `ubuntu26/20261129.15`, "Temurin 25.0.5+2", the failing jobs | 2026f | the same file at `jdk-25.0.5.1+2`, which is also `jdk-25.0.5.1-ga` |

The last row rests on one inference. The job log and the image's readme print the JDK as
`25.0.5+2`, without a fourth version part. Build 2 comes after build 8 only if it belongs to the
later release 25.0.5.1, whose final build is 2. The other LTS versions in the image's readme
changed in the same way between the two images:

| Java | Image `20261101.186` | Image `20261129.15` | OpenJDK tag with tzdata 2026f |
| --- | --- | --- | --- |
| 17 | `17.0.21+9` | `17.0.21+2` | not read |
| 21 | `21.0.13+9` | `21.0.13+2` | `jdk-21.0.13.1-ga` |
| 25 | `25.0.5+8` | `25.0.5+2` | `jdk-25.0.5.1-ga` |

The log doesn't print the tzdata version. The failures are the direct evidence, since they match
the 2026f rules and neither 2026b nor 2026e. From now on the parity test's failure message gives
the JVM's tzdata version.

A local run on a JDK with 2026f data was not possible. The session's permission check refused the
command that would have built a `tzdb.dat` from the JDK's 2026f sources, and no other way was
tried. The Java 25 job of the topic's CI run is the proof.

The next CI run of the integration tip would have failed in the same way. Its Java 21 job would
probably fail too. The Java 21 jobs of both runs were cancelled when the Java 25 job failed, and by
the same reading of the version the new image's Java 21 is 21.0.13.1+2, with tzdata 2026f.

## What changed

All the values compared with Joda-Time were recorded again, from the Joda-Time 2.14.3 jar and the
5.17 code of commit `47d6333e2`. The recording programs first reproduced the old files and values
for 2026 exactly, and then ran for the new dates.

2020 has the calendar that 2026 has from March on. Each of the five zones changed its clocks in
2020 on the same month and day as in 2026, and Cuba's fall-back was on the first of a month in
both years. So every case keeps its time of day, offset, weekday and day of the month, and only
the year differs. A first try with 2025 lost the cases where a month or a quarter starts on
Cuba's repeated midnight, because the 2025 fall-back was on 2025-11-02.

| Test | Choice | Why |
| --- | --- | --- |
| `AggregationIntervalJodaParityTest.startsAndEndsAsJodaTimeDid` | The 532 lines of `joda-interval-results.txt` moved back 2191 days (313 weeks), recorded from Joda-Time for 2020 | The test compares with 5.17, so the expected values must come from Joda-Time. Values computed from the JVM's own rules would compare `java.time` with itself |
| The step tests in the same class (Chatham twice, Lord Howe, Havana, Azores) | 2020 dates. Joda-Time gives the same counts (300, 276, 294, 1, 1) and the same second midnights | the same |
| `AggregationIntervalHelperImplZoneTest`, three tests | 2020 dates, and 2021 for the quarter's and the term's end. Joda-Time's `QuarterDetailImpl` and `DateMidnight` expressions give the same values with the year changed | the same |
| `TermDateZoneTest`, six cases (uPortal-io-types) | 2020 dates. The Havana case for 2026-11-01 would fail on tzdata 2026f, but the CI job stopped before that module's tests | the same |
| `TemporalAmountEditorTest` with `joda-period-results.txt` (uPortal-spring) | The 360 lines recorded again with every start instant in 2020. The results lie between 2019 and 2021 | It didn't fail. 72 of its lines had results in 2027 to 2029 in America/New_York or Europe/London, which a rule change in either country would break |

With the old floors seeded into `AggregationInterval` (a day's start from `atStartOfDay`, and five
minutes floored in the zone), the moved tests fail as the 2026 ones did: all 9 tests of the two
events classes, and the Havana and Azores cases of `TermDateZoneTest`. The fault was reverted and
not committed.

### Tests checked and left as they are

These use real zones on 2026 dates. Every such date is before 2026-12-05, and tzdata 2026b to 2026f
agree on it, so the rules are settled:

* `LocalTimeToUtcTransformTest`, `HsqldbLocalTimeConversionTest`, `ValueCodecTest`, `Fixture` and
  `RuleSetTest` in uPortal-db-migrate (America/New_York, Europe/London and America/Chicago, January
  to November 2026).
* `EdgeValues` and the round trip goldens in uPortal-webapp (New York and London, March to
  November 2026). Their 2038 and 9999 values are instants, equal in the three zones' files.
* `JavaTimeColumnStorageTest`, `JpaLocalAccountDaoImplTest`, `PortalEventSessionPurgerImplTest`,
  `AnalyticsPortalEventsControllerTest`, `StatisticsPortletControllerTest` and
  `PortalEventDimensionPopulatorTermTest`.
* The aggregation goldens in uPortal-webapp (New York and Sydney). Their events end on 2026-03-08.
  The year 2026 in them ends at 2027-01-01 local midnight, which is 26 days away. The goldens are
  re-recorded only for a bug, and they stay.

The other tests with a year from 2026 on use UTC, fixed offsets or plain dates.

## Product behaviour

The interval code is not at fault. It followed the rules it was given, and the tests had recorded
the older rules. The work turned up a point for UPGRADING-6.0 and a small difference from 5.17.

**Stored term dates and a later rule change.** `UP_ACADEMIC_TERM_DETAIL` stores a term's start and
end as instants: the JVM zone's midnight under the rules the portal had at the import. 5.17 did
the same. The failed term test shows what happens when the rules for such a date change later. A
Havana term from 2026-11-01, stored under the old rules as 05:00 UTC, is 01:00 local under 2026f.
The term keeps its date. `getStartDateTime` floors to the new midnight, 04:00 UTC, and
`compareTo` still uses the stored instant. Events in that one hour count as before the term at its
start, and as inside it at its end. Where a change moves the stored instant to an hour before the
new midnight, the term's date reads as the day before. 5.17 reads terms the same way, and its
rules changed only with a new Joda-Time. Between Joda-Time 2.14.3 (tzdata 2026c) and a JDK with
2026f, the rules changed for the Northwest Territories (2026d), Manitoba (2026e) and Cuba (2026f).
Each of the three now stays an hour ahead in winter. A term date stored there is an hour after
the new midnight and keeps its day.

Proposed addition to the third point of "The JVM's time zone" in `docs/UPGRADING-6.0.md`:

> A term's start and end are stored as instants, the JVM zone's midnight under the rules the
> portal had when the term was imported. When the rules for such a date change later, the stored
> instant is an hour away from that day's midnight. If it is an hour after midnight, the term keeps
> its dates, and the events of that hour count as outside the term at its start and inside it at
> its end. If it is an hour before midnight, the term's date reads as the day before. Import the
> event aggregation file again after such a change. Compared with 5.17's Joda-Time 2.14.3, a JDK
> with tzdata 2026f has new rules from November 2026 for Cuba, Manitoba and Canada's Northwest
> Territories.

The advice to import the file again was not tried against a portal.

**A quarter that starts on a repeated midnight.** For a quarter that starts on 2025-11-02 in
Havana, Joda-Time gave the first midnight (04:00 UTC) as the start for the instant
2025-12-01T00:30-05:00 and the second (05:00 UTC) for 2025-12-02T00:30-05:00. `java.time` gives the
second for both. Joda-Time set the month and then the day, and kept the offset of the step
between, so its answer depended on the instant's day of the month. The difference needs a quarter
that starts on a fall-back day that isn't the first of its month, in a zone that repeats midnight,
and an instant between 00:00 and 01:00. 6.0 is the consistent one, and nothing was changed.

## Checks

* `:uPortal-events:test`, `TermDateZoneTest` and `TemporalAmountEditorTest` with `spotlessCheck`,
  on JDK 21 (tzdata 2026b) and JDK 25 (tzdata 2026e), each in UTC, America/New_York and
  Australia/Sydney: all six runs passed, 37 tests each.
* `spotbugsMain` was not run, because the topic doesn't change main code.
* CI: the topic's push runs are listed below once they finish.

## Proposed LOG rows

| ID | Area | Finding | Status |
| --- | --- | --- | --- |
| MOD-I? | Tests | Zone tests compared with values recorded for dates still to come, and a JDK update changed the rules for them. tzdata 2026f (2026-10-27) keeps Cuba on -04:00 from 2026-11-01 to 2027-11-07. Temurin 25.0.5.1+2 on runner image `ubuntu26/20261129.15` has it, and `AggregationIntervalJodaParityTest` (2 tests) and `AggregationIntervalHelperImplZoneTest` (2 tests) failed on Java 25 in CI runs 47525252420 and 47526753599. `TermDateZoneTest` would have failed next. | **Fixed**: the tests and `joda-interval-results.txt` use 2020 dates, recorded again from Joda-Time 2.14.3 and the code of `47d6333e2`. `joda-period-results.txt` moved to 2020 too, since it had results up to 2029. Rule for new tests: compare a real zone with recorded values only on dates years in the past. (`notes/aggregation-zone-tests.md`) |
| MOD-I? | Time zones | A term's start and end are stored as instants, the JVM zone's midnight under the rules at the import, as in 5.17. When the rules for such a date change later, the stored instant is an hour off midnight. An hour after it, the term keeps its dates and one hour of events falls on the other side of each boundary. An hour before it, the term's date reads as the day before. Between Joda-Time 2.14.3 (2026c) and tzdata 2026f this applies to Cuba, Manitoba and the Northwest Territories, all an hour after midnight. | **Open**: add the proposed paragraph to UPGRADING-6.0, next to MOD-I420's. (`notes/aggregation-zone-tests.md`) |
| MOD-I? | Events | For a quarter that starts on a fall-back day whose midnight repeats and that isn't the first of its month, Joda-Time gave the first midnight for an instant between 00:00 and 01:00 on the first of a later month, and the second midnight for other instants. `java.time` gives the second for all (Havana, a quarter from 2025-11-02). | **Accepted**: 6.0 is consistent, and no site is known to have such quarters. (`notes/aggregation-zone-tests.md`) |
