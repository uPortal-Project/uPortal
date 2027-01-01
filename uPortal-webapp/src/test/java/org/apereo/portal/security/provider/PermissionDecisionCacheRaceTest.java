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
package org.apereo.portal.security.provider;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.apereo.portal.cache.invalidation.CacheRegion;
import org.apereo.portal.cache.invalidation.InvalidatingCache;
import org.apereo.portal.cache.invalidation.InvalidatingCacheManager;
import org.apereo.portal.cache.invalidation.ReplicationMode;
import org.apereo.portal.cache.invalidation.TwoLinkedServers;
import org.apereo.portal.concurrency.caching.MapBackedEntityCache;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.permission.IPermissionActivity;
import org.apereo.portal.permission.IPermissionOwner;
import org.apereo.portal.permission.dao.IPermissionOwnerDao;
import org.apereo.portal.permission.target.IPermissionTarget;
import org.apereo.portal.permission.target.IPermissionTarget.TargetType;
import org.apereo.portal.permission.target.IPermissionTargetProvider;
import org.apereo.portal.permission.target.IPermissionTargetProviderRegistry;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPermissionSet;
import org.apereo.portal.security.IPermissionStore;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.utils.cache.MapCacheProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.cache.Cache;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * A permission check that runs while a permission changes must not leave the old decision in the
 * caches, on the node that made the change or on another one.
 *
 * <p>Two nodes share one permission store. Each node has the caches of cache-regions.properties
 * ({@link TwoLinkedServers}), and the real {@link AuthorizationImpl} and {@link
 * AnyUnblockedGrantPermissionPolicy}. Node A makes the change. The test delivers what node A sends
 * to node B one removal at a time, in the order node A sent it. The decision caches send removals
 * only, so these removals are all node B learns of the change.
 *
 * <p>Each test runs for a grant and for a revocation of the student's SUBSCRIBE permission on a
 * portlet, as uPortal-start's cluster test makes them. The student's permission set (the {@code
 * IPermissionSet} cache) is cached through {@link MapBackedEntityCache} over the node's cache, as
 * the portal's entity caching service does; the test binds it to the node instead of the portal's
 * static lookup.
 */
@ParameterizedClass(name = "{0}")
@MethodSource("changes")
public class PermissionDecisionCacheRaceTest {

    private static final long WAIT_SECONDS = 30;

    private static final String OWNER = IPermission.PORTAL_SUBSCRIBE;
    private static final String ACTIVITY = IPermission.PORTLET_SUBSCRIBER_ACTIVITY;
    private static final String TARGET = IPermission.PORTLET_PREFIX + "42";
    private static final String TARGET_PROVIDER = "portlets";
    private static final String STUDENT = "student";
    private static final String STUDENT_PRINCIPAL = "2." + STUDENT;

    /** An activity the database doesn't define: only administrators may do it. */
    private static final String UNDEFINED_ACTIVITY = "UNDEFINED";

    /** The change node A makes. */
    private enum Change {
        GRANT,
        REVOKE
    }

    public static Collection<Object[]> changes() {
        return Arrays.asList(new Object[][] {{Change.GRANT}, {Change.REVOKE}});
    }

    private final Change change;
    private final boolean before;
    private final boolean after;

    private final PermissionStore store = new PermissionStore();
    private final IAuthorizationPrincipal student =
            principal(STUDENT, STUDENT_PRINCIPAL, IPerson.class);
    private final IPermission grant = grant(OWNER, STUDENT_PRINCIPAL, ACTIVITY, TARGET);
    private final IAuthorizationPrincipal group = principal("class", "3.class", IEntityGroup.class);

    /** The group that {@link #group} is in. */
    private final IAuthorizationPrincipal parent =
            principal("school", "3.school", IEntityGroup.class);

    private final IAuthorizationPrincipal member = principal("member", "2.member", IPerson.class);
    private final IAuthorizationPrincipal otherMember =
            principal("other", "2.other", IPerson.class);
    private final TwoLinkedServers nodes = new TwoLinkedServers();
    private Node a;
    private Node b;

    public PermissionDecisionCacheRaceTest(Change change) {
        this.change = change;
        this.before = change == Change.REVOKE;
        this.after = change == Change.GRANT;
    }

    private static IAuthorizationPrincipal principal(String key, String string, Class<?> type) {
        final IAuthorizationPrincipal principal = mock(IAuthorizationPrincipal.class, string);
        when(principal.getKey()).thenReturn(key);
        when(principal.getType()).thenReturn((Class) type);
        when(principal.getPrincipalString()).thenReturn(string);
        when(principal.isGroup()).thenReturn(type == IEntityGroup.class);
        return principal;
    }

    private static IPermission grant(
            String owner, String principal, String activity, String target) {
        final IPermission grant = new PermissionImpl(owner);
        grant.setActivity(activity);
        grant.setPrincipal(principal);
        grant.setTarget(target);
        grant.setType(IPermission.PERMISSION_TYPE_GRANT);
        return grant;
    }

    @BeforeEach
    public void setUp() {
        if (change == Change.REVOKE) {
            store.add(grant);
        }

        a = new Node(nodes.a());
        b = new Node(nodes.b());
        for (String cache :
                new String[] {
                    DecisionCacheMarker.CACHE_NAME,
                    AuthorizationImpl.PRINCIPAL_HAS_PERMISSION_CACHE_NAME,
                    AnyUnblockedGrantPermissionPolicy.HAS_UNBLOCKED_GRANT_CACHE_NAME,
                    IPermissionSet.class.getName()
                }) {
            assertEquals(
                    ReplicationMode.REMOVALS,
                    nodes.a().getCache(cache).getRegion().getReplication(),
                    cache + " sends its removals only");
        }
    }

    @AfterEach
    public void tearDown() {
        store.inSelect.release();
        for (Node node : new Node[] {a, b}) {
            if (node != null) {
                node.releaseAll();
            }
        }
        nodes.close();
    }

    /** One portal node: its caches, its AuthorizationImpl and its permission policy. */
    private final class Node {
        private final InvalidatingCacheManager caches;
        private final AuthorizationImpl authorization;
        private final DecisionCache decisions;
        private final DecisionCache grants;
        private final Hold inSetPut = new Hold();
        private final Hold afterSetPut = new Hold();
        private final Deque<Runnable> inLoops = new ArrayDeque<>();
        private String loopCache;

        Node(InvalidatingCacheManager cacheManager) {
            caches = cacheManager;
            final MapBackedEntityCache permissionSets =
                    new MapBackedEntityCache(
                            new MapCacheProvider<>(
                                    cacheManager.getCache(IPermissionSet.class.getName())),
                            IPermissionSet.class);

            final IPermissionOwnerDao owners = owners();
            final IPermissionTargetProviderRegistry targets = targets();
            final AnyUnblockedGrantPermissionPolicy policy =
                    new AnyUnblockedGrantPermissionPolicy();
            policy.setCacheManager(cacheManager);
            ReflectionTestUtils.setField(policy, "permissionOwnerDao", owners);
            ReflectionTestUtils.setField(policy, "targetProviderRegistry", targets);

            final IGroupMember noGroups = mock(IGroupMember.class);
            when(noGroups.getParentGroups()).thenReturn(Collections.emptySet());
            final IEntityGroup parentGroup = mock(IEntityGroup.class);
            when(parentGroup.getParentGroups()).thenReturn(Collections.emptySet());
            final IEntityGroup entityGroup = mock(IEntityGroup.class);
            when(entityGroup.getParentGroups()).thenReturn(Collections.singleton(parentGroup));
            final IGroupMember inGroup = mock(IGroupMember.class);
            when(inGroup.getParentGroups()).thenReturn(Collections.singleton(entityGroup));
            authorization =
                    new AuthorizationImpl() {
                        // The portal looks these up through static locators

                        @Override
                        public String getPrincipalString(IAuthorizationPrincipal principal) {
                            return principal.getPrincipalString();
                        }

                        @Override
                        public IAuthorizationPrincipal getPrincipal(IPermission permission) {
                            for (IAuthorizationPrincipal changed :
                                    new IAuthorizationPrincipal[] {student, group, parent}) {
                                if (changed.getPrincipalString()
                                        .equals(permission.getPrincipal())) {
                                    return changed;
                                }
                            }
                            throw new AssertionError(permission.getPrincipal());
                        }

                        @Override
                        public IGroupMember getGroupMember(IAuthorizationPrincipal principal) {
                            if (principal == group) {
                                return entityGroup;
                            }
                            if (principal == parent) {
                                return parentGroup;
                            }
                            return principal == student ? noGroups : inGroup;
                        }

                        @Override
                        public IAuthorizationPrincipal newPrincipal(IGroupMember groupMember) {
                            if (groupMember == parentGroup) {
                                return parent;
                            }
                            assertSame(entityGroup, groupMember);
                            return group;
                        }

                        @Override
                        protected IPermissionSet cacheGet(IAuthorizationPrincipal principal) {
                            return (IPermissionSet)
                                    permissionSets.get(principal.getPrincipalString());
                        }

                        @Override
                        protected void cacheAdd(IPermissionSet permissionSet) {
                            inSetPut.here();
                            permissionSets.add(permissionSet);
                            afterSetPut.here();
                        }
                    };
            authorization.setCacheManager(cacheManager);
            decisions =
                    new DecisionCache(
                            cacheManager.getCache(
                                    AuthorizationImpl.PRINCIPAL_HAS_PERMISSION_CACHE_NAME),
                            this);
            authorization.setDoesPrincipalHavePermissionCache(decisions);
            grants =
                    new DecisionCache(
                            cacheManager.getCache(
                                    AnyUnblockedGrantPermissionPolicy
                                            .HAS_UNBLOCKED_GRANT_CACHE_NAME),
                            this);
            authorization.setHasUnblockedGrantCache(grants);
            policy.setHasUnblockedGrantCache(grants);
            authorization.setPermissionStore(store);
            authorization.setCachePermissions(true);
            authorization.setDefaultPermissionPolicy(policy);
            authorization.setPermissionOwner(owners);
            authorization.setNonEntityPermissionTargetProviders(
                    Collections.singleton(TARGET_PROVIDER));
            ReflectionTestUtils.setField(authorization, "permissionOwnerDao", owners);
            ReflectionTestUtils.setField(authorization, "targetProviderRegistry", targets);
        }

        /** What a request of the student's session asks: may the student subscribe? */
        boolean check() {
            return check(student, ACTIVITY);
        }

        boolean check(IAuthorizationPrincipal principal, String activity) {
            return authorization.doesPrincipalHavePermission(principal, OWNER, activity, TARGET);
        }

        void releaseAll() {
            for (Hold hold :
                    Arrays.asList(
                            decisions.inPut,
                            decisions.afterPut,
                            grants.inPut,
                            grants.afterPut,
                            inSetPut,
                            afterSetPut)) {
                hold.release();
            }
        }

        /**
         * Runs a check inside the loop of the next "remove all" of the cache on this node, and the
         * second one inside the loop after that, if the node empties the cache twice.
         */
        void inNextLoopsOf(String cache, Runnable... checks) {
            loopCache = cache;
            inLoops.addAll(Arrays.asList(checks));
        }

        /**
         * Empties a cache. A provider removes the entries one key after the other, and checks go on
         * meanwhile: a check inside the loop still finds the entries whose turn has not come, and
         * the loop doesn't come back for an entry the check puts.
         */
        void removeAll(String cache) {
            final InvalidatingCache target = caches.getCache(cache);
            if (!hasLoopOf(cache)) {
                target.clear();
                return;
            }
            final Runnable check = inLoops.remove();
            final Map<Object, Object> entries = target.getNativeCache().asMap();
            final List<Object> keys = new ArrayList<>(entries.keySet());
            check.run();
            keys.forEach(entries::remove);
            if (this == a) {
                nodes.sendClear(cache);
            }
        }

        private boolean hasLoopOf(String cache) {
            return !inLoops.isEmpty() && cache.equals(loopCache);
        }
    }

    /** What the messages of node A do on node B. */
    private void deliverToB(TwoLinkedServers.Message message) {
        if (message.isClear() && b.hasLoopOf(message.getRegion())) {
            b.removeAll(message.getRegion());
        } else {
            message.deliver();
        }
    }

    private static IPermissionOwnerDao owners() {
        final IPermissionOwnerDao owners = mock(IPermissionOwnerDao.class);
        final Map<String, IPermissionOwner> ownerMocks = new ConcurrentHashMap<>();
        final Map<String, IPermissionActivity> activityMocks = new ConcurrentHashMap<>();
        when(owners.getPermissionOwner(anyString()))
                .thenAnswer(
                        call ->
                                ownerMocks.computeIfAbsent(
                                        call.getArgument(0),
                                        fname -> {
                                            final IPermissionOwner owner =
                                                    mock(IPermissionOwner.class);
                                            when(owner.getFname()).thenReturn(fname);
                                            return owner;
                                        }));
        when(owners.getPermissionActivity(anyString(), anyString()))
                .thenAnswer(
                        call ->
                                call.getArgument(1).equals(UNDEFINED_ACTIVITY)
                                        ? null
                                        : activityMocks.computeIfAbsent(
                                                call.getArgument(0) + "/" + call.getArgument(1),
                                                key -> {
                                                    final IPermissionActivity activity =
                                                            mock(IPermissionActivity.class);
                                                    when(activity.getFname())
                                                            .thenReturn(
                                                                    (String) call.getArgument(1));
                                                    when(activity.getTargetProviderKey())
                                                            .thenReturn(TARGET_PROVIDER);
                                                    return activity;
                                                }));
        return owners;
    }

    private static IPermissionTargetProviderRegistry targets() {
        final Map<String, IPermissionTarget> targetMocks = new ConcurrentHashMap<>();
        final IPermissionTargetProvider provider = mock(IPermissionTargetProvider.class);
        when(provider.getTarget(anyString()))
                .thenAnswer(
                        call ->
                                targetMocks.computeIfAbsent(
                                        call.getArgument(0),
                                        key -> {
                                            final IPermissionTarget target =
                                                    mock(IPermissionTarget.class);
                                            when(target.getKey()).thenReturn(key);
                                            when(target.getTargetType())
                                                    .thenReturn(
                                                            IPermission.ALL_TARGET.equals(key)
                                                                    ? TargetType.PERSON
                                                                    : TargetType.PORTLET);
                                            return target;
                                        }));
        final IPermissionTargetProviderRegistry registry =
                mock(IPermissionTargetProviderRegistry.class);
        when(registry.getTargetProvider(any())).thenReturn(provider);
        return registry;
    }

    /** Node A makes the change, as the permissions API does. */
    private void change() {
        change(grant);
    }

    private void change(IPermission permission) {
        if (change == Change.GRANT) {
            a.authorization.addPermissions(new IPermission[] {permission});
        } else {
            a.authorization.removePermissions(new IPermission[] {permission});
        }
    }

    /**
     * The existing session on node B checked the permission before the change. The removals node A
     * sends reach node B one after the other, and the session's requests go on meanwhile.
     */
    @Test
    public void aCheckBetweenTheReplicatedRemovalsDoesNotKeepTheOldDecision() {
        assertEquals(before, b.check(), "node B before the change");

        change();
        final List<TwoLinkedServers.Message> removals = nodes.drain();
        assertFalse(removals.isEmpty(), "node A replicated the change");
        final List<String> seen = new ArrayList<>();
        for (TwoLinkedServers.Message removal : removals) {
            deliverToB(removal);
            seen.add(removal + " -> " + b.check());
        }

        assertEquals(after, b.check(), "node B after the removals and checks " + seen);
        assertCachedAgain(b, "node B");
    }

    /**
     * After a change the node caches its decisions again: the check after the first one that saw
     * the change is answered from PRINCIPAL_HAS_PERMISSION.
     */
    private void assertCachedAgain(Node node, String nodeName) {
        final int puts = node.decisions.puts.get();
        assertEquals(after, node.check());
        assertEquals(
                puts,
                node.decisions.puts.get(),
                nodeName + " answered the next check from PRINCIPAL_HAS_PERMISSION");
    }

    /**
     * Runs a check on the node in its own thread until the hold stops it, makes the change on node
     * A and applies the removals node A sends to node B, then lets the check go on.
     *
     * @return what the held check decided
     */
    private Boolean checkHeldDuringTheChange(Node node, Hold hold) throws InterruptedException {
        final AtomicReference<Boolean> decided = new AtomicReference<>();
        final AtomicReference<RuntimeException> failed = new AtomicReference<>();
        final Thread check =
                new Thread(
                        () -> {
                            try {
                                decided.set(node.check());
                            } catch (RuntimeException e) {
                                failed.set(e);
                                hold.reached.countDown();
                            }
                        },
                        "permission-check");
        hold.holdNextOf(check);
        check.start();
        assertTrue(
                hold.reached.await(WAIT_SECONDS, TimeUnit.SECONDS), "the check reached the hold");
        assertNull(failed.get(), "the check failed");

        change();
        for (TwoLinkedServers.Message removal : nodes.drain()) {
            deliverToB(removal);
        }
        hold.release();
        check.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
        assertFalse(check.isAlive(), "the check finished");
        assertNull(failed.get(), "the check failed");
        return decided.get();
    }

    /**
     * A check reads the student's permissions from the store, then waits while node A changes them
     * and both nodes clear their caches, then goes on. Its decision may be the old one, but the
     * next check on the same node must see the change.
     */
    private void aCheckThatReadThePermissionsBeforeTheChange(Node node, String nodeName)
            throws InterruptedException {
        final Boolean held = checkHeldDuringTheChange(node, store.inSelect);

        assertEquals(
                after,
                node.check(),
                "the next check on " + nodeName + " (the held check decided " + held + ")");
        assertCachedAgain(node, nodeName);
    }

    @Test
    public void aCheckOnTheChangingNodeThatReadThePermissionsBeforeTheChangeIsNotCached()
            throws InterruptedException {
        aCheckThatReadThePermissionsBeforeTheChange(a, "node A");
    }

    @Test
    public void aCheckOnTheOtherNodeThatReadThePermissionsBeforeTheChangeIsNotCached()
            throws InterruptedException {
        aCheckThatReadThePermissionsBeforeTheChange(b, "node B");
    }

    /**
     * A check computes the old decision, then waits inside its put into PRINCIPAL_HAS_PERMISSION
     * while node A changes the permission and both nodes clear their caches. Its put comes after
     * the clear, and no later check may use what it stored.
     */
    private void aCheckHeldInItsPutDuringTheChange(Node node, String nodeName)
            throws InterruptedException {
        final Boolean held = checkHeldDuringTheChange(node, node.decisions.inPut);

        assertEquals(before, held, "what the held check decided, before the change");
        assertEquals(after, node.check(), "the next check on " + nodeName);
        assertCachedAgain(node, nodeName);
    }

    @Test
    public void aCheckOnTheChangingNodeHeldInItsPutDoesNotKeepItsDecision()
            throws InterruptedException {
        aCheckHeldInItsPutDuringTheChange(a, "node A");
    }

    @Test
    public void aCheckOnTheOtherNodeHeldInItsPutDoesNotKeepItsDecision()
            throws InterruptedException {
        aCheckHeldInItsPutDuringTheChange(b, "node B");
    }

    /**
     * A member asks for the first time while the node empties HAS_UNBLOCKED_GRANT. The loop hasn't
     * removed the old answer of the member's group yet, and doesn't remove the answer the member
     * gets. The member's next check must see the change of the group's permission.
     */
    private void aMembersCheckInTheLoopOverTheGrants(Node node, String nodeName) {
        final IPermission groupGrant = grant(OWNER, group.getPrincipalString(), ACTIVITY, TARGET);
        if (change == Change.REVOKE) {
            store.add(groupGrant);
        }
        assertEquals(before, node.check(otherMember, ACTIVITY), "another member before");

        final AtomicReference<Boolean> inLoop = new AtomicReference<>();
        node.inNextLoopsOf(
                AnyUnblockedGrantPermissionPolicy.HAS_UNBLOCKED_GRANT_CACHE_NAME,
                () -> inLoop.set(node.check(member, ACTIVITY)));
        change(groupGrant);
        for (TwoLinkedServers.Message removal : nodes.drain()) {
            deliverToB(removal);
        }

        assertNotNull(inLoop.get(), "the check ran in the loop");
        assertEquals(after, node.check(member, ACTIVITY), "the member's next check on " + nodeName);
    }

    @Test
    public void aMembersCheckInTheLoopOverTheGrantsOfTheChangingNodeIsNotKept() {
        aMembersCheckInTheLoopOverTheGrants(a, "node A");
    }

    @Test
    public void aMembersCheckInTheLoopOverTheGrantsOfTheOtherNodeIsNotKept() {
        aMembersCheckInTheLoopOverTheGrants(b, "node B");
    }

    /**
     * The student asks for an activity the database doesn't define while the node empties
     * PRINCIPAL_HAS_PERMISSION. AuthorizationImpl answers with the administrator decision, whose
     * old entry the loop hasn't removed yet. The next check must see whether the student is an
     * administrator now.
     */
    private void aCheckOfAnUndefinedActivityInTheLoopOverTheDecisions(Node node, String nodeName) {
        final IPermission administrator =
                grant(
                        IPermission.PORTAL_SYSTEM,
                        STUDENT_PRINCIPAL,
                        IPermission.ALL_PERMISSIONS_ACTIVITY,
                        IPermission.ALL_TARGET);
        store.delete(grant);
        if (change == Change.REVOKE) {
            store.add(administrator);
        }
        assertEquals(
                before,
                node.authorization.doesPrincipalHavePermission(
                        student,
                        IPermission.PORTAL_SYSTEM,
                        IPermission.ALL_PERMISSIONS_ACTIVITY,
                        IPermission.ALL_TARGET),
                "administrator before");

        final AtomicReference<Boolean> inLoop = new AtomicReference<>();
        node.inNextLoopsOf(
                AuthorizationImpl.PRINCIPAL_HAS_PERMISSION_CACHE_NAME,
                () -> inLoop.set(node.check(student, UNDEFINED_ACTIVITY)));
        change(administrator);
        for (TwoLinkedServers.Message removal : nodes.drain()) {
            deliverToB(removal);
        }

        assertNotNull(inLoop.get(), "the check ran in the loop");
        assertEquals(
                after, node.check(student, UNDEFINED_ACTIVITY), "the next check on " + nodeName);
    }

    /** As above, but the check waits inside its put until the whole change is over. */
    private void aCheckOfAnUndefinedActivityStoredAfterTheLoops(Node node, String nodeName)
            throws InterruptedException {
        final IPermission administrator =
                grant(
                        IPermission.PORTAL_SYSTEM,
                        STUDENT_PRINCIPAL,
                        IPermission.ALL_PERMISSIONS_ACTIVITY,
                        IPermission.ALL_TARGET);
        store.delete(grant);
        if (change == Change.REVOKE) {
            store.add(administrator);
        }
        assertEquals(
                before,
                node.authorization.doesPrincipalHavePermission(
                        student,
                        IPermission.PORTAL_SYSTEM,
                        IPermission.ALL_PERMISSIONS_ACTIVITY,
                        IPermission.ALL_TARGET),
                "administrator before");

        final AtomicReference<Boolean> decided = new AtomicReference<>();
        final Thread check =
                new Thread(
                        () -> decided.set(node.check(student, UNDEFINED_ACTIVITY)),
                        "permission-check");
        final Hold inPut = node.decisions.inPut;
        inPut.holdNextOf(check);
        node.inNextLoopsOf(
                AuthorizationImpl.PRINCIPAL_HAS_PERMISSION_CACHE_NAME,
                () -> {
                    check.start();
                    inPut.awaitReached();
                });
        change(administrator);
        for (TwoLinkedServers.Message removal : nodes.drain()) {
            deliverToB(removal);
        }
        inPut.release();
        check.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));

        assertNotNull(decided.get(), "the held check finished");
        assertEquals(
                after, node.check(student, UNDEFINED_ACTIVITY), "the next check on " + nodeName);
    }

    @Test
    public void aCheckOfAnUndefinedActivityStoredAfterTheLoopsOfTheChangingNodeIsNotKept()
            throws InterruptedException {
        aCheckOfAnUndefinedActivityStoredAfterTheLoops(a, "node A");
    }

    @Test
    public void aCheckOfAnUndefinedActivityStoredAfterTheLoopsOfTheOtherNodeIsNotKept()
            throws InterruptedException {
        aCheckOfAnUndefinedActivityStoredAfterTheLoops(b, "node B");
    }

    @Test
    public void aCheckOfAnUndefinedActivityInTheLoopOverTheDecisionsOfTheChangingNodeIsNotKept() {
        aCheckOfAnUndefinedActivityInTheLoopOverTheDecisions(a, "node A");
    }

    @Test
    public void aCheckOfAnUndefinedActivityInTheLoopOverTheDecisionsOfTheOtherNodeIsNotKept() {
        aCheckOfAnUndefinedActivityInTheLoopOverTheDecisions(b, "node B");
    }

    private void changeOnBothNodes(IPermission permission) {
        change(permission);
        for (TwoLinkedServers.Message removal : nodes.drain()) {
            deliverToB(removal);
        }
    }

    /** A grant to the group's own group. For a revocation it is in the store already. */
    private IPermission grantToParent() {
        final IPermission permission = grant(OWNER, parent.getPrincipalString(), ACTIVITY, TARGET);
        if (change == Change.REVOKE) {
            store.add(permission);
        }
        return permission;
    }

    /**
     * Holds a check in its put, makes the change, lets the put happen and holds the check again
     * right after it. Another check runs at that moment, and then the first one goes on.
     */
    private Boolean askRightAfterALatePut(
            Hold inPut,
            Hold afterPut,
            Runnable lateCheck,
            IPermission permission,
            Callable<Boolean> otherCheck)
            throws Exception {
        final AtomicReference<Throwable> failed = new AtomicReference<>();
        final Thread late = new Thread(lateCheck, "late-check");
        late.setUncaughtExceptionHandler((thread, e) -> failed.set(e));
        inPut.holdNextOf(late);
        afterPut.holdNextOf(late);
        late.start();
        inPut.awaitReached();
        changeOnBothNodes(permission);
        inPut.release();
        afterPut.awaitReached();
        final Boolean answer = otherCheck.call();
        afterPut.release();
        late.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
        assertFalse(late.isAlive(), "the late check finished");
        assertNull(failed.get(), "the late check failed");
        return answer;
    }

    /**
     * A group's answer that is stored after the change must not become the source of a member's
     * answer.
     */
    private void aLateAnswerOfAGroupIsNotUsed(Node node, String nodeName) throws Exception {
        final IPermission permission = grantToParent();
        node.grants.heldKey = Arrays.asList(group.getKey(), TARGET);

        final Boolean first =
                askRightAfterALatePut(
                        node.grants.inPut,
                        node.grants.afterPut,
                        () -> node.check(group, ACTIVITY),
                        permission,
                        () -> node.check(member, ACTIVITY));

        assertEquals(after, first, "the member's first check on " + nodeName);
        assertEquals(after, node.check(member, ACTIVITY), "the member's next check on " + nodeName);
        assertEquals(after, node.check(group, ACTIVITY), "the group's next check on " + nodeName);
    }

    @Test
    public void aLateAnswerOfAGroupIsNotUsedOnTheChangingNode() throws Exception {
        aLateAnswerOfAGroupIsNotUsed(a, "node A");
    }

    @Test
    public void aLateAnswerOfAGroupIsNotUsedOnTheOtherNode() throws Exception {
        aLateAnswerOfAGroupIsNotUsed(b, "node B");
    }

    /** The same for the student's permission set, the source of all of the student's answers. */
    private void aLatePermissionSetIsNotUsed(Node node, String nodeName) throws Exception {
        // Another object, because the late check has the lock of the first one
        final IAuthorizationPrincipal sameStudent =
                principal(STUDENT, STUDENT_PRINCIPAL, IPerson.class);

        final Boolean first =
                askRightAfterALatePut(
                        node.inSetPut,
                        node.afterSetPut,
                        node::check,
                        grant,
                        () -> node.check(sameStudent, ACTIVITY));

        assertEquals(after, first, "the first check on " + nodeName);
        assertEquals(after, node.check(), "the next check on " + nodeName);
        assertCachedAgain(node, nodeName);
    }

    @Test
    public void aLatePermissionSetIsNotUsedOnTheChangingNode() throws Exception {
        aLatePermissionSetIsNotUsed(a, "node A");
    }

    @Test
    public void aLatePermissionSetIsNotUsedOnTheOtherNode() throws Exception {
        aLatePermissionSetIsNotUsed(b, "node B");
    }

    /**
     * The group asks while the node empties HAS_UNBLOCKED_GRANT, which still has the old answer of
     * the group's own group. The member asks later, or in a second loop if there is one.
     */
    private void anAnswerOfAGroupFromTheLoopIsNotUsed(Node node, String nodeName) {
        final IPermission permission = grantToParent();
        assertEquals(before, node.check(parent, ACTIVITY), "the parent group before");

        node.inNextLoopsOf(
                AnyUnblockedGrantPermissionPolicy.HAS_UNBLOCKED_GRANT_CACHE_NAME,
                () -> node.check(group, ACTIVITY),
                () -> node.check(member, ACTIVITY));
        changeOnBothNodes(permission);

        assertEquals(after, node.check(member, ACTIVITY), "the member's next check on " + nodeName);
        assertEquals(after, node.check(group, ACTIVITY), "the group's next check on " + nodeName);
    }

    @Test
    public void anAnswerOfAGroupFromTheLoopOfTheChangingNodeIsNotUsed() {
        anAnswerOfAGroupFromTheLoopIsNotUsed(a, "node A");
    }

    @Test
    public void anAnswerOfAGroupFromTheLoopOfTheOtherNodeIsNotUsed() {
        anAnswerOfAGroupFromTheLoopIsNotUsed(b, "node B");
    }

    /**
     * Node B missed the removals during a network split. MergeViewCacheClearer then empties its
     * caches one after the other, in no fixed order, and the student asks after each of them.
     */
    @Test
    public void theCachesCanBeEmptiedInAnyOrder() {
        final List<String> caches =
                Arrays.asList(
                        DecisionCacheMarker.CACHE_NAME,
                        IPermissionSet.class.getName(),
                        AnyUnblockedGrantPermissionPolicy.HAS_UNBLOCKED_GRANT_CACHE_NAME,
                        AuthorizationImpl.PRINCIPAL_HAS_PERMISSION_CACHE_NAME);
        final List<List<String>> wrong = new ArrayList<>();
        for (List<String> order : orders(caches)) {
            store.delete(grant);
            if (change == Change.REVOKE) {
                store.add(grant);
            }
            for (String cache : caches) {
                b.removeAll(cache);
            }
            assertEquals(before, b.check(), "before");

            change();
            nodes.drain(); // lost in the split
            for (String cache : order) {
                b.removeAll(cache);
                b.check();
            }
            if (b.check() != after) {
                wrong.add(order);
            }
        }
        assertEquals(Collections.emptyList(), wrong, "orders that keep the old decision");
    }

    private static List<List<String>> orders(List<String> names) {
        if (names.isEmpty()) {
            return Collections.singletonList(Collections.emptyList());
        }
        final List<List<String>> orders = new ArrayList<>();
        for (String first : names) {
            final List<String> others = new ArrayList<>(names);
            others.remove(first);
            for (List<String> rest : orders(others)) {
                final List<String> order = new ArrayList<>();
                order.add(first);
                order.addAll(rest);
                orders.add(order);
            }
        }
        return orders;
    }

    /** When the marker expires, every cached answer has to be computed again. */
    @Test
    public void theMarkerDoesNotExpire() {
        final CacheRegion marker = nodes.a().getCache(DecisionCacheMarker.CACHE_NAME).getRegion();
        assertNull(marker.getTimeToLive());
        assertNull(marker.getTimeToIdle());
    }

    /** Holds one chosen thread at a point of the code, until the test releases it. */
    private static final class Hold {
        private final AtomicReference<Thread> thread = new AtomicReference<>();
        private volatile CountDownLatch reached = new CountDownLatch(1);
        private volatile CountDownLatch release = new CountDownLatch(1);

        void holdNextOf(Thread chosen) {
            reached = new CountDownLatch(1);
            release = new CountDownLatch(1);
            thread.set(chosen);
        }

        void release() {
            release.countDown();
        }

        void awaitReached() {
            try {
                assertTrue(reached.await(WAIT_SECONDS, TimeUnit.SECONDS), "reached the hold");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        /** Called at the point: the chosen thread waits here the first time it passes. */
        void here() {
            if (thread.compareAndSet(Thread.currentThread(), null)) {
                reached.countDown();
                try {
                    release.await(WAIT_SECONDS, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    /**
     * A decision cache as the code under test sees it: counts the puts, can hold a thread inside a
     * put, before or after the value reaches the cache, and empties the cache through its node.
     */
    private static final class DecisionCache implements Cache {
        private final Cache cache;
        private final Node node;
        private final Hold inPut = new Hold();
        private final Hold afterPut = new Hold();
        private final AtomicInteger puts = new AtomicInteger();

        /** What the key of a put has to contain for a hold. */
        private volatile List<String> heldKey = Collections.emptyList();

        DecisionCache(Cache cache, Node node) {
            this.cache = cache;
            this.node = node;
        }

        @Override
        public String getName() {
            return cache.getName();
        }

        @Override
        public Object getNativeCache() {
            return cache.getNativeCache();
        }

        @Override
        public ValueWrapper get(Object key) {
            return cache.get(key);
        }

        @Override
        public <T> T get(Object key, Class<T> type) {
            return cache.get(key, type);
        }

        @Override
        public <T> T get(Object key, Callable<T> valueLoader) {
            return cache.get(key, valueLoader);
        }

        @Override
        public void put(Object key, Object value) {
            final boolean held = heldKey.stream().allMatch(key.toString()::contains);
            if (held) {
                inPut.here();
            }
            cache.put(key, value);
            puts.incrementAndGet();
            if (held) {
                afterPut.here();
            }
        }

        @Override
        public ValueWrapper putIfAbsent(Object key, Object value) {
            return cache.putIfAbsent(key, value);
        }

        @Override
        public void evict(Object key) {
            cache.evict(key);
        }

        @Override
        public void clear() {
            node.removeAll(cache.getName());
        }
    }

    /**
     * The shared database. A chosen thread is held in its next select, after it read the rows,
     * until the test releases it.
     */
    private static final class PermissionStore implements IPermissionStore {
        private final List<IPermission> rows = new CopyOnWriteArrayList<>();
        private final Hold inSelect = new Hold();

        @Override
        public IPermission[] select(
                String owner, String principal, String activity, String target, String type) {
            final List<IPermission> selected = new ArrayList<>();
            for (IPermission row : rows) {
                if ((owner == null || owner.equals(row.getOwner()))
                        && (principal == null || principal.equals(row.getPrincipal()))
                        && (activity == null || activity.equals(row.getActivity()))
                        && (target == null || target.equals(row.getTarget()))
                        && (type == null || type.equals(row.getType()))) {
                    selected.add(row);
                }
            }
            inSelect.here();
            return selected.toArray(new IPermission[0]);
        }

        @Override
        public void add(IPermission[] perms) {
            rows.addAll(Arrays.asList(perms));
        }

        @Override
        public void add(IPermission perm) {
            rows.add(perm);
        }

        @Override
        public void delete(IPermission[] perms) {
            rows.removeAll(Arrays.asList(perms));
        }

        @Override
        public void delete(IPermission perm) {
            rows.remove(perm);
        }

        @Override
        public IPermission newInstance(String owner) {
            return new PermissionImpl(owner);
        }

        @Override
        public void update(IPermission[] perms) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void update(IPermission perm) {
            throw new UnsupportedOperationException();
        }
    }
}
