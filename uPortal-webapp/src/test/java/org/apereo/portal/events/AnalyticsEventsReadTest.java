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
package org.apereo.portal.events;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.common.collect.ImmutableSet;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apereo.portal.concurrency.FunctionWithoutResult;
import org.apereo.portal.events.handlers.db.IPortalEventDao;
import org.apereo.portal.security.SystemPerson;
import org.apereo.portal.test.BaseRawEventsJpaDaoTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaRawEventsTestApplicationContext.xml")
public class AnalyticsEventsReadTest extends BaseRawEventsJpaDaoTest {
    @Autowired private IPortalEventDao portalEventDao;

    /**
     * The analytics REST service reads events without a transaction of its own. PostgreSQL stores
     * their data as large objects, and refuses to read those outside a transaction.
     */
    @Test
    public void readsEventsWithoutATransactionOfTheCaller() {
        final PortalEvent event =
                new LoginEvent(
                        new PortalEvent.PortalEventBuilder(
                                this,
                                "example.com",
                                "1234567890123_system_AAAAAAAAAAA",
                                SystemPerson.INSTANCE,
                                null),
                        ImmutableSet.of("Student"),
                        Collections.emptyMap());
        final Instant time = Instant.ofEpochMilli(event.getTimestamp());
        // Some databases store the time of an event less exactly than the portal has it
        final Instant start = time.minusSeconds(1);
        final Instant end = time.plusSeconds(1);
        executeInTransaction(
                () -> {
                    portalEventDao.storePortalEvent(event);
                    return null;
                });
        try {
            final List<Long> read = new ArrayList<>();
            execute(
                    () -> {
                        portalEventDao.getAnalyticsEvents(
                                start,
                                end,
                                -1,
                                null,
                                null,
                                new FunctionWithoutResult<PortalEvent>() {
                                    @Override
                                    protected void applyWithoutResult(PortalEvent input) {
                                        read.add(input.getTimestamp());
                                    }
                                });
                        return null;
                    });
            assertEquals(Collections.singletonList(event.getTimestamp()), read);
        } finally {
            execute(() -> portalEventDao.deletePortalEventsBefore(end));
        }
    }
}
