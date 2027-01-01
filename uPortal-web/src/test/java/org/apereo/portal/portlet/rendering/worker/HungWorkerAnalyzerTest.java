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
package org.apereo.portal.portlet.rendering.worker;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadPoolExecutor;
import org.apereo.portal.events.PortalEvent;
import org.apereo.portal.events.PortletHungCompleteEvent;
import org.apereo.portal.events.PortletHungEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** How many threads a portlet may keep before the portal stops running it. */
public class HungWorkerAnalyzerTest {

    private final HungWorkerAnalyzer analyzer = new HungWorkerAnalyzer();
    private final ThreadPoolExecutor pool = mock(ThreadPoolExecutor.class);

    @BeforeEach
    public void setUp() {
        when(pool.getMaximumPoolSize()).thenReturn(100);
        analyzer.setPortletThreadPool(pool);
        analyzer.setPercentPermittedErrantByFname(.1);
    }

    @Test
    public void countsPerPortletAndInAll() {
        hangs("mail", 2);
        hangs("news", 1);
        ends("mail");

        final Map<String, Integer> expected = new HashMap<>();
        expected.put("mail", 1);
        expected.put("news", 1);
        assertEquals(expected, analyzer.getHungPortletCounts());
        assertEquals(2, analyzer.getHungPortletCountTotal());
    }

    @Test
    public void aPortletRunsUntilItReachesTheLimit() {
        hangs("mail", 9);
        submit("mail");

        hangs("mail", 1);

        final IllegalStateException e =
                assertThrows(IllegalStateException.class, () -> submit("mail"));
        assertTrue(e.getMessage().contains("mail that has 10 hung threads"), e.getMessage());
        // The others aren't to blame
        submit("news");

        ends("mail");
        submit("mail");
    }

    /** The limit is a part of the free threads, so it gets lower when the portal is busy. */
    @Test
    public void aBusyPortalAllowsLess() {
        hangs("mail", 2);
        submit("mail");

        when(pool.getActiveCount()).thenReturn(80);

        assertThrows(IllegalStateException.class, () -> submit("mail"));
    }

    @Test
    public void aSiteCanSwitchTheLimitOff() {
        analyzer.setPercentPermittedErrantByFname(0);
        hangs("mail", 99);

        submit("mail");
    }

    @Test
    @SuppressWarnings("deprecation")
    public void theOldSettingIsANumberOfThreads() throws Exception {
        analyzer.setNumberPermittedErrantByFname(5);
        analyzer.afterPropertiesSet();
        assertEquals(.05, analyzer.getPercentPermittedErrantByFname(), 0);

        analyzer.setNumberPermittedErrantByFname(0);
        analyzer.afterPropertiesSet();
        assertEquals(0, analyzer.getPercentPermittedErrantByFname(), 0);
    }

    @Test
    public void otherEventsDontCount() {
        analyzer.onApplicationEvent(mock(PortalEvent.class));

        assertEquals(0, analyzer.getHungPortletCountTotal());
    }

    private void submit(String fname) {
        final IPortletExecutionContext context = mock(IPortletExecutionContext.class);
        when(context.getPortletFname()).thenReturn(fname);
        analyzer.preSubmit(null, null, context);
    }

    private void hangs(String fname, int times) {
        for (int i = 0; i < times; i++) {
            final PortletHungEvent event = mock(PortletHungEvent.class);
            doReturn(worker(fname)).when(event).getWorker();
            analyzer.onApplicationEvent(event);
        }
    }

    private void ends(String fname) {
        final PortletHungCompleteEvent event = mock(PortletHungCompleteEvent.class);
        doReturn(worker(fname)).when(event).getWorker();
        analyzer.onApplicationEvent(event);
    }

    private static IPortletExecutionWorker<?> worker(String fname) {
        final IPortletExecutionWorker<?> worker = mock(IPortletExecutionWorker.class);
        when(worker.getPortletFname()).thenReturn(fname);
        return worker;
    }
}
