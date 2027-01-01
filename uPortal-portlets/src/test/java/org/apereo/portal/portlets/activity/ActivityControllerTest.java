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
package org.apereo.portal.portlets.activity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import javax.portlet.PortletPreferences;
import javax.portlet.PortletRequest;
import org.apereo.portal.events.aggr.concuser.ConcurrentUserAggregation;
import org.apereo.portal.events.aggr.concuser.ConcurrentUserAggregationDao;
import org.apereo.portal.events.aggr.concuser.ConcurrentUserAggregationKey;
import org.apereo.portal.events.aggr.groups.AggregatedGroupMapping;
import org.apereo.portal.events.aggr.login.LoginAggregation;
import org.apereo.portal.events.aggr.login.LoginAggregationDao;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The counts of the users who are in the portal now, from the five-minute aggregations. */
public class ActivityControllerTest {

    private static final ZonedDateTime NEWEST = ZonedDateTime.now().minusMinutes(3);
    private static final ZonedDateTime OLDER = NEWEST.minusMinutes(10);

    private final AggregatedGroupMapping everyone = group("Everyone");
    private final AggregatedGroupMapping students = group("Students");

    /** What the DAO finds, newest first */
    private final List<ConcurrentUserAggregation> aggregations = new ArrayList<>();

    private ConcurrentUserAggregationDao<ConcurrentUserAggregation> concurrentUserDao;
    private PortletRequest request;
    private ActivityController controller;

    @BeforeEach
    @SuppressWarnings("unchecked")
    public void setUp() {
        concurrentUserDao = mock(ConcurrentUserAggregationDao.class);
        final Set<AggregatedGroupMapping> groups = new LinkedHashSet<>();
        Collections.addAll(groups, everyone, students);
        when(concurrentUserDao.getAggregatedGroupMappings()).thenReturn(groups);
        // For all groups at once, or for the group of one key
        when(concurrentUserDao.getAggregations(any(), any(), anySet())).thenReturn(aggregations);
        when(concurrentUserDao.getAggregations(
                        any(), any(), any(ConcurrentUserAggregationKey.class)))
                .thenAnswer(
                        invocation -> {
                            final ConcurrentUserAggregationKey key = invocation.getArgument(2);
                            final List<ConcurrentUserAggregation> found =
                                    new ArrayList<>(aggregations);
                            found.removeIf(a -> a.getAggregatedGroup() != key.getAggregatedGroup());
                            return found;
                        });

        // The default preferences, without the searches
        final PortletPreferences preferences = mock(PortletPreferences.class);
        when(preferences.getValue(anyString(), any()))
                .thenAnswer(invocation -> invocation.getArgument(1));
        when(preferences.getValues(anyString(), any()))
                .thenAnswer(invocation -> invocation.getArgument(1));
        when(preferences.getValue(eq("PortalActivity.ActivityController.showSearches"), any()))
                .thenReturn("false");
        request = mock(PortletRequest.class);
        when(request.getPreferences()).thenReturn(preferences);

        controller = new ActivityController();
        controller.setConcurrentUserAggregationDao(concurrentUserDao);
        controller.setLoginAggregationDao(
                (LoginAggregationDao<LoginAggregation>) mock(LoginAggregationDao.class));
    }

    /** No student was there in the newest interval, so the students' older count is left out. */
    @Test
    public void nowCountsTheUsersOfOneInterval() {
        found(everyone, NEWEST, 6);
        found(everyone, OLDER, 40);
        found(students, OLDER, 30);

        assertNow(6, Collections.singletonMap("Other", 6));
    }

    /**
     * An event counts for the groups of its session. A session whose sign-in wasn't aggregated has
     * only the groups that the user is a direct member of, so the master group can be missing.
     */
    @Test
    public void nowAddsUpTheGroupsWithoutTheMasterGroup() {
        found(students, NEWEST, 2);
        found(everyone, OLDER, 40);
        found(students, OLDER, 30);

        assertNow(2, Collections.singletonMap("Students", 2));
    }

    @Test
    public void nowShowsTheLastCountWhenNobodyCameSince() {
        final ZonedDateTime last = NEWEST.minusMinutes(45);
        found(everyone, last, 5);
        found(students, last, 3);

        final Map<String, Integer> groups = new HashMap<>();
        groups.put("Students", 3);
        groups.put("Other", 2);
        assertNow(5, groups);
    }

    /** The DAO takes the interval from the first key, and fails if there is none. */
    @Test
    public void nowIsZeroBeforeTheFirstAggregation() {
        when(concurrentUserDao.getAggregatedGroupMappings()).thenReturn(Collections.emptySet());
        when(concurrentUserDao.getAggregations(any(), any(), eq(Collections.emptySet())))
                .thenThrow(new NoSuchElementException());

        assertNow(0, Collections.emptyMap());
    }

    private void assertNow(int total, Map<String, Integer> groups) {
        final PortalActivity now =
                (PortalActivity) controller.summary(request).getModel().get("usageNow");
        final Map<String, Integer> shown = new HashMap<>();
        for (PortalGroupActivity group : now.getGroupActivity()) {
            shown.put(group.getGroupName(), group.getTotal());
        }
        assertEquals(groups, shown);
        assertEquals(total, now.getTotal());
    }

    private void found(AggregatedGroupMapping group, ZonedDateTime dateTime, int users) {
        final ConcurrentUserAggregation aggregation = mock(ConcurrentUserAggregation.class);
        when(aggregation.getAggregatedGroup()).thenReturn(group);
        when(aggregation.getDateTime()).thenReturn(dateTime);
        when(aggregation.getConcurrentUsers()).thenReturn(users);
        aggregations.add(aggregation);
    }

    private static AggregatedGroupMapping group(String name) {
        final AggregatedGroupMapping group = mock(AggregatedGroupMapping.class);
        when(group.getGroupName()).thenReturn(name);
        return group;
    }
}
