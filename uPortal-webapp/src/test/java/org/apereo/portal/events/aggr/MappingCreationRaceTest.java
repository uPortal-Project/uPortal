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
package org.apereo.portal.events.aggr;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import org.apereo.portal.events.aggr.groups.AggregatedGroupLookupDao;
import org.apereo.portal.events.aggr.portlets.AggregatedPortletLookupDao;
import org.apereo.portal.events.aggr.tabs.AggregatedTabLookupDao;
import org.apereo.portal.test.BaseAggrEventsJpaDaoTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * Several pages ask for a mapping that doesn't exist yet. All must get the same one. The
 * second-level cache is on, as in the portal: with it, a failed insert of one page can mislead the
 * others.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaAggrEventsCacheTestContext.xml")
public class MappingCreationRaceTest extends BaseAggrEventsJpaDaoTest {
    private static final int ROUNDS = 30;
    private static final int THREADS = 12;

    @Autowired private AggregatedTabLookupDao tabLookupDao;
    @Autowired private AggregatedPortletLookupDao portletLookupDao;
    @Autowired private AggregatedGroupLookupDao groupLookupDao;

    @Test
    public void tab() throws Exception {
        race(round -> execute(() -> tabLookupDao.getTabMapping("race", "tab" + round).getId()));
        assertEquals(
                ROUNDS,
                execute(
                                () ->
                                        (int)
                                                tabLookupDao.getTabMappings().stream()
                                                        .filter(
                                                                m ->
                                                                        m.getFragmentName()
                                                                                .equals("race"))
                                                        .count())
                        .intValue());
    }

    @Test
    public void portlet() throws Exception {
        race(
                round ->
                        execute(
                                () ->
                                        portletLookupDao
                                                .getMappedPortletForFname("race" + round)
                                                .getFname()));
        assertEquals(
                ROUNDS,
                execute(
                                () ->
                                        (int)
                                                portletLookupDao.getPortletMappings().stream()
                                                        .filter(
                                                                m ->
                                                                        m.getFname()
                                                                                .startsWith("race"))
                                                        .count())
                        .intValue());
    }

    @Test
    public void group() throws Exception {
        race(
                round ->
                        execute(
                                () ->
                                        groupLookupDao
                                                .getGroupMapping("race", "group" + round)
                                                .getId()));
    }

    private void race(IntFunction<Object> lookup) throws Exception {
        final ExecutorService threads = Executors.newFixedThreadPool(THREADS);
        try {
            for (int i = 0; i < ROUNDS; i++) {
                final int round = i;
                final CyclicBarrier barrier = new CyclicBarrier(THREADS);
                final Callable<Object> call =
                        () -> {
                            barrier.await(30, TimeUnit.SECONDS);
                            return lookup.apply(round);
                        };
                final List<Future<Object>> answers = new ArrayList<>();
                for (int t = 0; t < THREADS; t++) {
                    answers.add(threads.submit(call));
                }
                final Set<Object> found = new HashSet<>();
                for (final Future<Object> answer : answers) {
                    found.add(answer.get(60, TimeUnit.SECONDS));
                }
                assertEquals(1, found.size(), "round " + round + ": " + found);
            }
        } finally {
            threads.shutdownNow();
        }
    }
}
