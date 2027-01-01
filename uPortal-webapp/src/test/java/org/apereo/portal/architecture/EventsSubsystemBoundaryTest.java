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
package org.apereo.portal.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.freeze.FreezingArchRule.freeze;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Keeps the events subsystem substitutable.
 *
 * <p>The portal emits events through {@code IPortalEventFactory} and its six sub-interfaces. What
 * happens next -- aggregation, the JPA dimension model, Tin Can conversion, the event DAOs -- is
 * the subsystem's own business, and nothing outside it should reach in.
 *
 * <p>That boundary is what gives {@code NoOpPortalEventFactory} its meaning. A stub only proves
 * something if every route into the subsystem goes through the interface it replaces; a caller that
 * reaches past the facade keeps talking to the real implementation and quietly invalidates the
 * experiment.
 *
 * <p>The rule is frozen, like those in {@link MigrationFreezeRulesTest}: the uses that exist today
 * are recorded in {@code src/test/resources/archunit_store}, and any <em>new</em> one fails the
 * build. Most of the recorded set is the analytics admin UI in {@code org.apereo.portal.portlets},
 * which ADR 0012 replaces rather than refactors, so the store should shrink on its own.
 */
public class EventsSubsystemBoundaryTest {

    /**
     * The interior of the events subsystem. Callers use IPortalEventFactory and the event types.
     */
    private static final String[] EVENTS_INTERNALS = {
        "org.apereo.portal.events.aggr..",
        "org.apereo.portal.events.handlers..",
        "org.apereo.portal.events.tincan..",
        "org.apereo.portal.events.analytics.."
    };

    /**
     * One class from each module that reaches into the subsystem today, so a classpath change
     * cannot silently shrink what this rule checks.
     */
    private static final List<String> REQUIRED_CLASSES =
            Arrays.asList(
                    "org.apereo.portal.events.aggr.PortalRawEventsAggregatorImpl", // events
                    "org.apereo.portal.rendering.AnalyticsIncorporationComponent", // web
                    "org.apereo.portal.io.xml.eventaggr.EventAggregationConfigurationImporterExporter",
                    "org.apereo.portal.portlets.statistics.BaseStatisticsReportController"); // portlets

    private static JavaClasses portalClasses;

    @BeforeAll
    public static void importPortalClasses() {
        portalClasses =
                new ClassFileImporter()
                        .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                        .importPackages("org.apereo.portal");
    }

    @Test
    public void importsTheClassesTheRuleMustCheck() {
        final List<String> missing =
                REQUIRED_CLASSES.stream()
                        .filter(name -> !portalClasses.contain(name))
                        .collect(Collectors.toList());
        assertTrue(
                missing.isEmpty(),
                "Classes the boundary rule must check were not imported: " + missing);
    }

    @Test
    public void eventsInternalsAreNotReachedFromOutside() {
        final ArchRule rule =
                noClasses()
                        .that()
                        .resideOutsideOfPackage("org.apereo.portal.events..")
                        .should()
                        .dependOnClassesThat()
                        .resideInAnyPackage(EVENTS_INTERNALS)
                        .because(
                                "event aggregation is internal to the events subsystem; emit through"
                                        + " IPortalEventFactory so the subsystem can be stubbed out");
        freeze(rule).check(portalClasses);
    }
}
