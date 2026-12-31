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
package org.apereo.portal.groups;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.naming.CompositeName;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.apereo.portal.utils.SourceFailures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.support.GenericApplicationContext;

/** How many groups a question about a deep membership reads as the tree of groups grows. */
public class GroupMemberImplDeepMemberTest {

    private static final int SECTIONS_PER_COURSE = 3;

    private final GenericApplicationContext context = new GenericApplicationContext();
    private MockedStatic<EntityTypesLocator> entityTypes;
    private MockedStatic<ApplicationContextLocator> appContext;
    private MockedStatic<GroupService> groupService;

    private final Map<String, List<IEntityGroup>> parents = new HashMap<>();
    private final Map<String, List<IGroupMember>> members = new HashMap<>();
    private final IIndividualGroupService store = mock(IIndividualGroupService.class);
    private int reads;

    /** The source throws when it is asked for the parents of these. */
    private final Set<String> withoutParents = new HashSet<>();

    /** The source gives no parents of these, and notes that it didn't answer. */
    private final Set<String> away = new HashSet<>();

    @BeforeEach
    public void setUp() throws Exception {
        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(any())).thenReturn(1);
        entityTypes = mockStatic(EntityTypesLocator.class);
        entityTypes.when(EntityTypesLocator::getEntityTypes).thenReturn(types);

        context.getBeanFactory().registerSingleton("cacheManager", new ConcurrentMapCacheManager());
        context.refresh();
        appContext = mockStatic(ApplicationContextLocator.class);
        appContext.when(ApplicationContextLocator::getApplicationContext).thenReturn(context);

        final ICompositeGroupService composite = mock(ICompositeGroupService.class);
        when(composite.findParentGroups(any()))
                .thenAnswer(
                        call -> {
                            final IGroupMember member = call.getArgument(0);
                            if (withoutParents.contains(member.getKey())) {
                                throw new IllegalStateException("can't read the parents");
                            }
                            if (away.contains(member.getKey())) {
                                SourceFailures.add("away", new IllegalStateException("refused"));
                                return Collections.emptyIterator();
                            }
                            return read(parents, member).iterator();
                        });
        when(store.getServiceName()).thenReturn(new CompositeName("local"));
        when(store.findMembers(any()))
                .thenAnswer(call -> read(members, call.getArgument(0)).iterator());
        groupService = mockStatic(GroupService.class);
        groupService.when(GroupService::getCompositeGroupService).thenReturn(composite);
    }

    @AfterEach
    public void tearDown() {
        groupService.close();
        appContext.close();
        entityTypes.close();
        context.close();
    }

    @Test
    public void readsNoMoreGroupsInALargeTree() {
        assertEquals(readsForAnswers(10), readsForAnswers(1000));
    }

    /** Grouper lists people by the subject's name, and finds their groups by the login name. */
    @Test
    public void believesTheGroupsOfTheMemberNotTheMembersOfTheGroup() {
        final IEntityGroup labs = group("labs");
        final IEntityGroup lab = group("lab");
        add(labs, lab);
        final IGroupMember listedByLogin = new EntityImpl("jdoe", IPerson.class);
        parents.put("jdoe", List.of(lab));
        final IGroupMember listedByName = new EntityImpl("Jane Doe", IPerson.class);
        members.put("lab", List.of(listedByName));

        assertTrue(listedByLogin.isDeepMemberOf(lab));
        assertTrue(listedByLogin.isDeepMemberOf(labs));
        assertFalse(listedByName.isDeepMemberOf(lab));
        assertFalse(listedByName.isDeepMemberOf(labs));
    }

    /** A group to edit is of another class than the same group read as a parent. */
    @Test
    public void knowsAGroupOfAnotherClassByItsKey() {
        final IEntityGroup top = group("top");
        final IEntityGroup middle = group("middle");
        add(top, middle);
        final IGroupMember member = new EntityImpl("member", IPerson.class);
        add(middle, member);
        final EntityGroupImpl sameTop = new EntityGroupImpl("top", IPerson.class) {};
        sameTop.setLocalGroupService(store);

        assertTrue(member.isDeepMemberOf(sameTop));
    }

    @Test
    public void endsWhenGroupsContainEachOther() {
        final IEntityGroup first = group("first");
        final IEntityGroup second = group("second");
        add(first, second);
        add(second, first);
        final IGroupMember member = new EntityImpl("member", IPerson.class);
        add(first, member);

        final IGroupMember other = new EntityImpl("other", IPerson.class);

        assertTrue(member.isDeepMemberOf(second));
        assertFalse(other.isDeepMemberOf(first));
    }

    @Test
    public void findsTheGroupsAboveAGroup() {
        final IEntityGroup top = group("top");
        final IEntityGroup middle = group("middle");
        final IEntityGroup bottom = group("bottom");
        add(top, middle);
        add(middle, bottom);

        assertTrue(bottom.isDeepMemberOf(top));
        assertFalse(top.isDeepMemberOf(bottom));
    }

    @Test
    public void looksDownWhenASourceCantGiveTheGroupsAbove() {
        final IEntityGroup top = group("top");
        final IEntityGroup middle = group("middle");
        add(top, middle);
        final IEntityGroup unrelated = group("unrelated");
        final IGroupMember below = new EntityImpl("below", IPerson.class);
        add(middle, below);
        final IGroupMember other = new EntityImpl("other", IPerson.class);
        add(unrelated, other);
        withoutParents.add(middle.getKey());
        withoutParents.add(unrelated.getKey());

        assertTrue(below.isDeepMemberOf(top));
        assertFalse(below.isDeepMemberOf(unrelated));
        assertFalse(other.isDeepMemberOf(top));
        assertEquals(top.deepContains(below), below.isDeepMemberOf(top));
        assertEquals(top.deepContains(other), other.isDeepMemberOf(top));

        // Nothing of the failed look up was kept
        withoutParents.clear();
        assertEquals(Set.of(top, middle), below.getAncestorGroups());
    }

    /** Otherwise each page reads all groups for as long as any source is away. */
    @Test
    public void doesNotLookDownWhenASourceIsAway() {
        final IEntityGroup top = group("top");
        add(top, group("middle"));
        final IGroupMember member = new EntityImpl("member", IPerson.class);
        away.add(member.getKey());

        assertFalse(member.isDeepMemberOf(top));
        verify(store, never()).findMembers(any());
    }

    /**
     * Asks for a person in one section of another college, and for one in the last section of the
     * college.
     *
     * @return how often it asked for the groups or the members of something
     */
    private int readsForAnswers(int courses) {
        final String size = courses + "-";
        final IEntityGroup college = group(size + "college");
        IEntityGroup lastSection = null;
        for (int c = 0; c < courses; c++) {
            final IEntityGroup course = group(size + "course-" + c);
            add(college, course);
            for (int s = 0; s < SECTIONS_PER_COURSE; s++) {
                lastSection = group(size + "section-" + c + "-" + s);
                add(course, lastSection);
            }
        }
        final IEntityGroup otherCollege = group(size + "other-college");
        final IEntityGroup otherSection = group(size + "other-section");
        add(otherCollege, otherSection);

        final IGroupMember member = new EntityImpl(size + "member", IPerson.class);
        add(lastSection, member);
        final IGroupMember other = new EntityImpl(size + "other", IPerson.class);
        add(otherSection, other);

        reads = 0;
        assertTrue(member.isDeepMemberOf(college));
        assertFalse(other.isDeepMemberOf(college));
        assertTrue(other.isDeepMemberOf(otherCollege));
        return reads;
    }

    private IEntityGroup group(String key) {
        final EntityGroupImpl group = new EntityGroupImpl(key, IPerson.class);
        group.setLocalGroupService(store);
        return group;
    }

    private void add(IEntityGroup group, IGroupMember member) {
        members.computeIfAbsent(group.getKey(), key -> new ArrayList<>()).add(member);
        parents.computeIfAbsent(member.getKey(), key -> new ArrayList<>()).add(group);
    }

    private <T> Collection<T> read(Map<String, List<T>> relation, IGroupMember of) {
        reads++;
        return relation.getOrDefault(of.getKey(), List.of());
    }
}
