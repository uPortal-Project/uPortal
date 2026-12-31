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
package org.apereo.portal.groups.smartldap;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.concurrent.ConcurrentException;
import org.apache.commons.lang3.concurrent.LazyInitializer;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.groups.ComponentGroupServiceDescriptor;
import org.apereo.portal.groups.EntityGroupImpl;
import org.apereo.portal.groups.EntityImpl;
import org.apereo.portal.groups.EntityTestingGroupImpl;
import org.apereo.portal.groups.GroupsException;
import org.apereo.portal.groups.IEntity;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IEntityGroupStore;
import org.apereo.portal.groups.IEntityGroupStoreFactory;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.groups.ILockableEntityGroup;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.PersonFactory;
import org.apereo.portal.utils.SourceFailures;
import org.apereo.portal.utils.SourceGate;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ldap.core.AttributesMapper;
import org.springframework.ldap.core.ContextMapper;
import org.springframework.ldap.core.ContextSource;
import org.springframework.ldap.support.LdapEncoder;

public final class SmartLdapGroupStore implements IEntityGroupStore {

    // Instance Members.
    private String memberOfAttributeName = "memberOf"; // default

    public void setMemberOfAttributeName(String memberOfAttributeName) {
        this.memberOfAttributeName = memberOfAttributeName;
    }

    /** Where the groups of a person come from. */
    enum PersonGroupsFrom {
        /** The person attribute {@code memberOfAttributeName} lists them. */
        MEMBER_OF,
        /** Each group lists its members. For a directory whose people have no memberOf. */
        MEMBERS
    }

    private PersonGroupsFrom personGroupsFrom = PersonGroupsFrom.MEMBER_OF; // default

    /**
     * @param personGroupsFrom <code>memberOf</code> or <code>members</code>
     */
    public void setPersonGroupsFrom(String personGroupsFrom) {
        switch (personGroupsFrom) {
            case "memberOf":
                this.personGroupsFrom = PersonGroupsFrom.MEMBER_OF;
                break;
            case "members":
                this.personGroupsFrom = PersonGroupsFrom.MEMBERS;
                break;
            default:
                throw new IllegalArgumentException(
                        "personGroupsFrom is '"
                                + personGroupsFrom
                                + "', and must be 'memberOf' or 'members'");
        }
    }

    private String personDnAttributeName = "distinguishedName"; // default

    /** The person attribute with the person's DN, for groups that list their members by DN. */
    public void setPersonDnAttributeName(String personDnAttributeName) {
        this.personDnAttributeName = personDnAttributeName;
    }

    private String personFilter = ""; // default

    /**
     * Finds the DN of a person without the attribute above, such as <code>(uid={0})</code>, where
     * <code>{0}</code> stands for the user name. Without a filter, there is no such search.
     */
    public void setPersonFilter(String personFilter) {
        if (StringUtils.isNotBlank(personFilter) && !personFilter.contains("{0}")) {
            throw new IllegalArgumentException(
                    "personFilter is '" + personFilter + "', and needs {0} for the user name");
        }
        this.personFilter = personFilter;
    }

    private String personBaseDn = ""; // default

    public void setPersonBaseDn(String personBaseDn) {
        this.personBaseDn = personBaseDn;
    }

    private volatile long personFailurePauseSeconds = 10; // default

    /**
     * How long nobody searches the directory for a person whose DN is known after it couldn't be
     * reached. Zero turns this off.
     */
    public void setPersonFailurePauseSeconds(long personFailurePauseSeconds) {
        this.personFailurePauseSeconds = personFailurePauseSeconds;
        this.personGate = newPersonGate();
    }

    private volatile SourceGate personGate = newPersonGate();

    private SourceGate newPersonGate() {
        return new SourceGate(
                "SmartLdap",
                Duration.ofSeconds(personFailurePauseSeconds),
                () -> nanoTime.getAsLong(),
                LoggerFactory.getLogger(SmartLdapGroupStore.class));
    }

    private static final int MAX_KNOWN_DNS = 10_000;

    /** A login can get a new owner, so nobody is known for longer than this. */
    private static final long KNOWN_DN_NANOS = TimeUnit.DAYS.toNanos(1);

    /**
     * The DNs that the directory gave last, for the time when it can't be reached. "bob" and "BOB"
     * share an entry, so if the directory no longer has one of them, neither is known. Only the
     * login that was searched gets the DN, because some directories tell the two apart.
     */
    private final Map<String, KnownDn> knownDns =
            Collections.synchronizedMap(
                    new LinkedHashMap<String, KnownDn>(16, 0.75f, true) {
                        @Override
                        protected boolean removeEldestEntry(Map.Entry<String, KnownDn> eldest) {
                            return size() > MAX_KNOWN_DNS;
                        }
                    });

    private static final class KnownDn {
        private final String username;
        private final String dn; // Null if the last search didn't find the person
        private final long searchedAt;

        private KnownDn(String username, String dn, long searchedAt) {
            this.username = username;
            this.dn = dn;
            this.searchedAt = searchedAt;
        }

        /** This, unless the other comes from a search that started later. */
        private KnownDn orNewer(KnownDn other) {
            return other.searchedAt - searchedAt > 0 ? other : this;
        }
    }

    /**
     * @param dn null if the directory doesn't have the person
     * @param searchedAt when the search started, so a slow old answer doesn't replace a newer one
     */
    private void remember(String username, String dn, long searchedAt) {
        final String key = username.toLowerCase(Locale.ROOT);
        final KnownDn found = new KnownDn(username, dn, searchedAt);
        if (dn == null) {
            knownDns.computeIfPresent(key, (k, known) -> found.orNewer(known));
        } else {
            knownDns.merge(key, found, (known, same) -> found.orNewer(known));
        }
    }

    private String getKnownDn(String username) {
        final KnownDn known = knownDns.get(username.toLowerCase(Locale.ROOT));
        return known != null
                        && known.username.equals(username)
                        && nanoTime.getAsLong() - known.searchedAt < KNOWN_DN_NANOS
                ? known.dn
                : null;
    }

    private final AtomicBoolean unknownDnLogged = new AtomicBoolean();

    private String baseGroupDn = null;

    public void setBaseGroupDn(String baseGroupDn) {
        this.baseGroupDn = baseGroupDn;
    }

    private String childGroupKeyRegex = null;

    public void setChildGroupKeyRegex(String childGroupKeyRegex) {
        this.childGroupKeyRegex = childGroupKeyRegex;
    }

    private String groupTreeSeparator = ":";

    public void setGroupTreeSeparator(String groupTreeSeparator) {
        this.groupTreeSeparator = groupTreeSeparator;
    }

    private String filter = "(objectCategory=group)"; // default

    public void setFilter(String filter) {
        this.filter = filter;
    }

    private ContextSource ldapContext =
            null; // default;  must be set if used -- validated in refreshTree()

    public void setLdapContext(ContextSource ldapContext) {
        this.ldapContext = ldapContext;
    }

    /**
     * How many groups to ask the directory for at a time. Active Directory gives at most 1000 in
     * one answer. Zero or less asks for all groups at once.
     */
    private volatile int pageSize = 500; // default

    public void setPageSize(int pageSize) {
        this.pageSize = pageSize;
    }

    private volatile boolean resolveMemberGroups = false; // default

    public void setResolveMemberGroups(boolean resolveMemberGroups) {
        this.resolveMemberGroups = resolveMemberGroups;
    }

    private List<String> resolveDnList =
            Collections.emptyList(); // default;  used with resolveMemberGroups

    public void setResolveDn(String resolveDn) {
        this.resolveDnList = Collections.singletonList(resolveDn);
    }

    public void setResolveDnList(List<String> resolveDnList) {
        this.resolveDnList = Collections.unmodifiableList(resolveDnList);
    }

    private AttributesMapper attributesMapper;

    public void setAttributesMapper(AttributesMapper attributesMapper) {
        this.attributesMapper = attributesMapper;
    }

    private ContextMapper contextMapper;

    public void setContextMapper(ContextMapper contextMapper) {
        this.contextMapper = contextMapper;
    }

    @Autowired(required = false)
    private IChildKeyModifier childKeyModifier;

    /**
     * Period after which SmartLdap will drop and rebuild the groups tree. A value of zero or less
     * (negative) disables this feature.
     */
    private long groupsTreeRefreshIntervalSeconds = 900; // default

    public void setGroupsTreeRefreshIntervalSeconds(long groupsTreeRefreshIntervalSeconds) {
        this.groupsTreeRefreshIntervalSeconds = groupsTreeRefreshIntervalSeconds;
    }

    /** Timestamp (milliseconds) of the last tree refresh. */
    private volatile long lastTreeRefreshTime = 0;

    /**
     * How long, in seconds, after a build that fails and leaves no tree before another request may
     * start a build. Without it, a directory that never answers makes every request wait for a
     * fresh build and its timeout. Zero or less turns the pause off.
     */
    private volatile long groupsTreeFailurePauseSeconds = 10; // default

    public void setGroupsTreeFailurePauseSeconds(long groupsTreeFailurePauseSeconds) {
        this.groupsTreeFailurePauseSeconds = groupsTreeFailurePauseSeconds;
    }

    /** Monotonic clock, as a field so a test can control the pause without really waiting. */
    private volatile LongSupplier nanoTime = System::nanoTime;

    /* package-private, for testing */ void setNanoTime(LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
    }

    // These four are guarded by 'this'.
    /** A build worker is running now, so no other may start. */
    private boolean treeBuilding;

    /** At least one build has finished, so the next build with no tree is no longer the first. */
    private boolean treeAttempted;

    /** When a new build may start after a failure that left no tree ({@link #nanoTime} reading). */
    private long retryTreeAtNanos;

    /**
     * The worker of the first build, so callers that arrive while it runs wait for that same one.
     */
    private Thread firstBuildWorker;

    @Resource(name = "personAttributeDao")
    private IPersonAttributeDao personAttributeDao;

    private final Logger log = LoggerFactory.getLogger(getClass());

    /**
     * Set it to true to show peoples that are members of groups. Warning must be tested before
     * production if set to true !
     */
    private boolean displayPersonMembers = false;

    public void setDisplayPersonMembers(boolean displayPersonMembers) {
        this.displayPersonMembers = displayPersonMembers;
    }

    /*
     * Indexed Collections.
     */

    /**
     * Single-object abstraction that contains all knowledge of SmartLdap groups:
     *
     * <ul>
     *   <li>Map of all groups keyed by 'key' (DN). Includes ROOT_GROUP.
     *   <li>Map of all parent relationships keyed by the 'key' (DN) of the child; the values are
     *       lists of the 'keys' (DNs) of its parents. Includes ROOT_GROUP.
     *   <li>Map of all child relationships keyed by the 'key' (DN) of the parent; the values are
     *       lists of the 'keys' (DNs) of its children. Includes ROOT_GROUP.
     *   <li>Map of all 'keys' (DNs) of SmartLdap managed groups indexed by group name in upper
     *       case. Includes ROOT_GROUP.
     * </ul>
     */
    private volatile GroupsTree groupsTree;

    /*
     * Public API.
     */

    public static final String UNSUPPORTED_MESSAGE =
            "The SmartLdap implementation of JA-SIG Groups and Permissions (GaP) "
                    + "does not support this operation.";

    public static final String ROOT_KEY = "SmartLdap ROOT";
    public static final String ROOT_DESC = "A root group provided for the SmartLdapGroupStore.";

    private static final LazyInitializer<IEntityGroup> rootGroupInitializer =
            new LazyInitializer<IEntityGroup>() {
                @Override
                protected IEntityGroup initialize() {
                    IEntityGroup result = new EntityTestingGroupImpl(ROOT_KEY, IPerson.class);
                    result.setCreatorID("System");
                    result.setName(ROOT_KEY);
                    result.setDescription(ROOT_DESC);
                    return result;
                }
            };

    @Override
    public boolean contains(IEntityGroup group, IGroupMember member) throws GroupsException {
        log.warn("Unsupported method accessed:  SmartLdapGroupStore.contains");
        throw new UnsupportedOperationException(UNSUPPORTED_MESSAGE);
    }

    @Override
    public void delete(IEntityGroup group) throws GroupsException {
        log.warn("Unsupported method accessed:  SmartLdapGroupStore.delete");
        throw new UnsupportedOperationException(UNSUPPORTED_MESSAGE);
    }

    /**
     * Returns an instance of the <code>IEntityGroup</code> from the data store.
     *
     * @return org.apereo.portal.groups.IEntityGroup
     * @param key java.lang.String
     */
    @Override
    public IEntityGroup find(String key) throws GroupsException {

        if (isTreeMissing()) {
            return null;
        }

        log.debug("Invoking find() for key:  {}", key);

        // All of our groups (incl. ROOT_GROUP)
        // are indexed in the 'groups' map by key...
        return groupsTree.getGroups().get(key);
    }

    /**
     * Returns an <code>Iterator</code> over the <code>Collection</code> of <code>IEntityGroups
     * </code> that the <code>IGroupMember</code> belongs to.
     *
     * @return java.util.Iterator
     * @param gm org.apereo.portal.groups.IEntityGroup
     */
    @Override
    public Iterator findParentGroups(IGroupMember gm) throws GroupsException {
        if (isTreeMissing()) {
            return Collections.emptyIterator();
        }
        log.debug("Invoking findParentGroups() for group member: {}", gm.getKey());
        Set<IEntityGroup> result = new HashSet<>();
        final IEntityGroup root = getRootGroup();
        if (gm.isGroup()) {
            IEntityGroup group = (IEntityGroup) gm;
            log.debug(
                    "Group member {} is group {}, {}",
                    gm.getKey(),
                    group.getLocalKey(),
                    group.getName());
            getParentGroups(group.getLocalKey(), result);
        } else if (!gm.isGroup() && gm.getLeafType().equals(root.getLeafType())) {
            if ((groupsTree != null) && (groupsTree.getGroups() != null)) {
                Object[] groupKeys =
                        personGroupsFrom == PersonGroupsFrom.MEMBERS
                                ? getKeysOfGroupsWithMember(gm)
                                : getPersonGroupMemberKeys(gm);
                for (Object o : groupKeys) {
                    final String key = groupsTree.getGroupKey((String) o);
                    if (key == null) {
                        // Usual: a directory has more groups than the portal reads
                        log.debug("Group {} of member {} isn't in the tree", o, gm.getKey());
                        continue;
                    }
                    result.add(groupsTree.getGroups().get(key));
                    result.addAll(getParentGroups(key, new HashSet<>()));
                }
            } else if (log.isDebugEnabled()) {
                log.debug("Unable to find groups for member: [{}]", gm.getKey());
            }
        }
        return result.iterator();
    }

    // gm should already be determined to be reference to person
    private Object[] getPersonGroupMemberKeys(IGroupMember gm) {
        Object[] keys = null;
        EntityIdentifier ei = gm.getUnderlyingEntityIdentifier();
        IPersonAttributes attr = personAttributeDao.getPerson(ei.getKey(), null);
        if (attr != null && attr.getAttributes() != null && !attr.getAttributes().isEmpty()) {
            IPerson p = PersonFactory.createPerson();
            p.setAttributes(attr.getAttributes());
            keys = p.getAttributeValues(memberOfAttributeName);
            log.debug("Groups for person {} is: {}", p.getUserName(), Arrays.toString(keys));
        }
        return keys != null ? keys : new Object[] {};
    }

    /** The groups that list the person, by user name or by DN. */
    private Object[] getKeysOfGroupsWithMember(IGroupMember gm) {
        final String username = gm.getUnderlyingEntityIdentifier().getKey();
        final PersonIndex index = groupsTree.getPersonIndex();
        final Set<String> keys = new HashSet<>(index.getGroupsByName(username));
        if (index.hasDns()) {
            final String dn = findPersonDn(username);
            if (dn != null) {
                keys.addAll(index.getGroupsByDn(dn));
            }
        }
        log.debug("Groups with the member {}: {}", username, keys);
        return keys.toArray();
    }

    /** The person's DN from the attribute or the directory, or null. */
    private String findPersonDn(String username) {
        final IPersonAttributes person = personAttributeDao.getPerson(username, null);
        final List<Object> values =
                person == null ? null : person.getAttributeValues(personDnAttributeName);
        if (values != null && values.size() == 1 && values.get(0) != null) {
            return values.get(0).toString();
        }
        if (StringUtils.isBlank(personFilter)) {
            if (unknownDnLogged.compareAndSet(false, true)) {
                log.warn(
                        "SmartLDAP can't tell which groups '{}' and maybe others are in. The groups"
                                + " list their members by DN, and this person has no single value of"
                                + " the attribute '{}'. Set personFilter"
                                + " (ldap.smartLdap.personFilter), for example to (uid={0}).",
                        username, personDnAttributeName);
            }
            return null;
        }
        final String filter = personFilter.replace("{0}", LdapEncoder.filterEncode(username));
        final long searchedAt = nanoTime.getAsLong();
        final List<String> dns;
        try (SourceGate.Question question = personGate.ask()) {
            if (question == null) {
                final String knownDn = getKnownDn(username);
                if (knownDn != null) {
                    SourceFailures.repeat(Collections.singleton("SmartLdap"));
                    return knownDn;
                }
            }
            try {
                dns = new SmartLdapSearch(ldapContext, pageSize).findDns(personBaseDn, filter);
                if (question != null) {
                    question.answered();
                }
            } catch (RuntimeException e) {
                // Not the same as a person without a DN
                if (question != null && question.failed(e)) {
                    SourceFailures.repeat(Collections.singleton("SmartLdap")); // The gate logged it
                } else {
                    SourceFailures.add("SmartLdap", e);
                }
                final boolean answered = question == null || question.isAnswered();
                return answered || personFailurePauseSeconds <= 0 ? null : getKnownDn(username);
            }
        }
        if (dns.size() == 1) {
            remember(username, dns.get(0), searchedAt);
            return dns.get(0);
        }
        remember(username, null, searchedAt);
        if (dns.size() > 1) {
            log.warn(
                    "SmartLDAP gives no groups to '{}', because more than one entry matches {}",
                    username,
                    filter);
        }
        return null;
    }

    private Set<IEntityGroup> getParentGroups(String key, Set<IEntityGroup> groups) {
        // groups is an ongoing collection to avoid recursion
        log.debug("Getting parents of group: {}", key);
        IEntityGroup group = groupsTree.getGroups().get(key);
        if (group == null) {
            log.warn("SmartLdap group not found for key: {}", key);
            return groups;
        }
        List<String> parentKeys = groupsTree.getParents().get(key);
        parentKeys = parentKeys != null ? parentKeys : Collections.emptyList();
        log.debug("Parent keys for {}: {}", key, String.join(",", parentKeys));
        for (String parentKey : parentKeys) {
            IEntityGroup parent = groupsTree.getGroups().get(parentKey);
            if (parent == null) {
                log.warn("Group tree inconsistent -- missing parent: {}", parentKey);
            } else if (groups.contains(parent)) {
                log.warn(
                        "Parent found multiple times, could be recursion group tree! key: {}, parent key: {}",
                        key,
                        parentKey);
            } else {
                groups.add(parent);
                getParentGroups(parentKey, groups);
            }
        }
        return groups;
    }

    /**
     * Returns an <code>Iterator</code> over the <code>Collection</code> of <code>IEntities</code>
     * that are members of this <code>IEntityGroup</code>.
     *
     * @return java.util.Iterator
     * @param group org.apereo.portal.groups.IEntityGroup
     */
    @Override
    public Iterator findEntitiesForGroup(IEntityGroup group) throws GroupsException {

        if (isTreeMissing()) {
            return Collections.emptyIterator();
        }

        log.debug("Invoking findEntitiesForGroup() for group:  {}", group.getLocalKey());

        // We only deal w/ group-group relationships here...
        // return findMemberGroups(group);

        List<IEntity> result = new ArrayList<IEntity>();
        if (displayPersonMembers) {
            List<String> list = groupsTree.getPersonChildren().get(group.getLocalKey());
            if (list != null) {
                // should only reach this code if its a SmartLdap managed group...
                for (String s : list) {
                    result.add(new EntityImpl(s, IPerson.class));
                }
            }
        }
        return result.iterator();
    }

    @Override
    public ILockableEntityGroup findLockable(String key) throws GroupsException {
        log.warn("Unsupported method accessed:  SmartLdapGroupStore.findLockable");
        throw new UnsupportedOperationException(UNSUPPORTED_MESSAGE);
    }

    /**
     * Returns a <code>String[]</code> containing the keys of <code>IEntityGroups</code> that are
     * members of this <code>IEntityGroup</code>. In a composite group system, a group may contain a
     * member group from a different service. This is called a foreign membership, and is only
     * possible in an internally-managed service. A group store in such a service can return the key
     * of a foreign member group, but not the group itself, which can only be returned by its local
     * store.
     *
     * @return String[]
     * @param group org.apereo.portal.groups.IEntityGroup
     */
    @Override
    public String[] findMemberGroupKeys(IEntityGroup group) throws GroupsException {

        if (isTreeMissing()) {
            return new String[0];
        }

        log.debug("Invoking findMemberGroupKeys() for group:  {}", group.getLocalKey());

        List<String> result = new ArrayList<>();
        for (Iterator it = findMemberGroups(group); it.hasNext(); ) {
            IEntityGroup g = (IEntityGroup) it.next();
            // Return composite keys here...
            result.add(g.getKey());
        }

        return result.toArray(new String[result.size()]);
    }

    /**
     * Returns an <code>Iterator</code> over the <code>Collection</code> of <code>IEntityGroups
     * </code> that are members of this <code>IEntityGroup</code>.
     *
     * @return java.util.Iterator
     * @param group org.apereo.portal.groups.IEntityGroup
     */
    @Override
    public Iterator findMemberGroups(IEntityGroup group) throws GroupsException {

        if (isTreeMissing()) {
            return Collections.emptyIterator();
        }

        log.debug("Invoking findMemberGroups() for group:  {}", group.getLocalKey());

        List<IEntityGroup> result = new ArrayList<>();

        List<String> list = groupsTree.getChildren().get(group.getLocalKey());
        if (list != null) {
            // should only reach this code if its a SmartLdap managed group...
            for (String s : list) {
                result.add(groupsTree.getGroups().get(s));
            }
        }

        return result.iterator();
    }

    /**
     * Return an UnsupportedOperationException !
     *
     * @param entityType
     * @return
     * @throws GroupsException
     */
    @Override
    public IEntityGroup newInstance(Class entityType) throws GroupsException {
        log.warn("Unsupported method accessed:  SmartLdapGroupStore.newInstance");
        throw new UnsupportedOperationException(UNSUPPORTED_MESSAGE);
    }

    // Treats case sensitive and case insensitive searching the same.
    @Override
    public EntityIdentifier[] searchForGroups(String query, SearchMethod method, Class leaftype)
            throws GroupsException {

        if (isTreeMissing()) {
            return new EntityIdentifier[0];
        }

        log.debug(
                "Invoking searchForGroups():  query={}, method={}, leaftype=",
                query,
                method,
                leaftype.getName());

        // We only match the IPerson leaf type...
        final IEntityGroup root = getRootGroup();
        if (!leaftype.equals(root.getLeafType())) {
            return new EntityIdentifier[0];
        }

        // The key of a group is also its name. It says exactly which group is meant, and the name
        // attribute may not.
        final Set<EntityIdentifier> result = new LinkedHashSet<>();
        final String keyOfQuery = groupsTree.getGroupKey(query);
        if (keyOfQuery != null) {
            result.add(new EntityIdentifier(keyOfQuery, IEntityGroup.class));
            if (method == SearchMethod.DISCRETE || method == SearchMethod.DISCRETE_CI) {
                return result.toArray(new EntityIdentifier[0]);
            }
        }

        // We need to escape regex special characters that appear in the query string...
        final String[][] specials =
                new String[][] {
                    /* backslash must come first! */
                    new String[] {"\\", "\\\\"},
                    new String[] {"[", "\\["},
                    /* closing ']' isn't needed b/c it's a normal character w/o a preceding '[' */
                    new String[] {"{", "\\{"},
                    /* closing '}' isn't needed b/c it's a normal character w/o a preceding '{' */
                    new String[] {"^", "\\^"},
                    new String[] {"$", "\\$"},
                    new String[] {".", "\\."},
                    new String[] {"|", "\\|"},
                    new String[] {"?", "\\?"},
                    new String[] {"*", "\\*"},
                    new String[] {"+", "\\+"},
                    new String[] {"(", "\\("},
                    new String[] {")", "\\)"}
                };
        for (String[] s : specials) {
            query = query.replace(s[0], s[1]);
        }

        // Establish the regex pattern to match on...
        String regex;
        switch (method) {
            case DISCRETE:
            case DISCRETE_CI:
                regex = query.toUpperCase(Locale.ROOT);
                break;
            case STARTS_WITH:
            case STARTS_WITH_CI:
                regex = query.toUpperCase(Locale.ROOT) + ".*";
                break;
            case ENDS_WITH:
            case ENDS_WITH_CI:
                regex = ".*" + query.toUpperCase(Locale.ROOT);
                break;
            case CONTAINS:
            case CONTAINS_CI:
                regex = ".*" + query.toUpperCase(Locale.ROOT) + ".*";
                break;
            default:
                String msg = "Unsupported search method:  " + method;
                throw new GroupsException(msg);
        }

        for (Map.Entry<String, List<String>> y : groupsTree.getKeysByUpperCaseName().entrySet()) {
            if (y.getKey().matches(regex)) {
                List<String> keys = y.getValue();
                for (String k : keys) {
                    result.add(new EntityIdentifier(k, IEntityGroup.class));
                }
            }
        }

        return result.toArray(new EntityIdentifier[result.size()]);
    }

    @Override
    public void update(IEntityGroup group) throws GroupsException {
        log.warn("Unsupported method accessed:  SmartLdapGroupStore.update");
        throw new UnsupportedOperationException(UNSUPPORTED_MESSAGE);
    }

    @Override
    public void updateMembers(IEntityGroup group) throws GroupsException {
        log.warn("Unsupported method accessed:  SmartLdapGroupStore.updateMembers");
        throw new UnsupportedOperationException(UNSUPPORTED_MESSAGE);
    }

    /** Reads the groups that the filter finds. */
    private List<Object> searchForRecords(String baseDn, String filter) {
        final SmartLdapSearch.EntryMapper mapper =
                attributesMapper != null
                        ? entry -> attributesMapper.mapFromAttributes(entry.getAttributes())
                        : contextMapper::mapFromContext;
        return new SmartLdapSearch(ldapContext, pageSize).search(baseDn, filter, mapper);
    }

    public LdapRecord detectAndEliminateGroupReferences(
            LdapRecord record, List<String> groupChain) {

        LdapRecord result = record; // default

        List<String> keysOfChildren = record.getKeysOfChildren();
        List<String> filteredChildren = new ArrayList<>();
        Set<String> dnsOfChain =
                groupChain.stream().map(DnSpelling::normalize).collect(Collectors.toSet());
        for (String key : keysOfChildren) {
            if (dnsOfChain.isEmpty() || !dnsOfChain.contains(DnSpelling.normalize(key))) {
                filteredChildren.add(key);
            } else {
                // Circular reference detected!
                log.warn(
                        "Circular reference detected and removed for the following groups:  '{}' and '{}'",
                        key,
                        record.getGroup().getLocalKey());
            }
        }
        if (filteredChildren.size() < keysOfChildren.size()) {
            result = record.withKeysOfChildren(filteredChildren);
        }

        return result;
    }

    public boolean hasUndiscoveredChildrenWithinDn(
            LdapRecord record, String referenceDn, Set<LdapRecord> groupsSet) {

        boolean result = false; // default
        final Predicate<String> isWithinDn = DnSpelling.contains(referenceDn);

        for (String childKey : record.getKeysOfChildren()) {
            log.debug(
                    "Comparing childKey {} against Dn {} while baseDn is {}",
                    childKey,
                    referenceDn,
                    baseGroupDn);
            if (isWithinDn.test(childKey)) {
                // Make sure the one we found isn't already in the groupsSet;
                // NOTE!... this test takes advantage of the implementation of
                // equals() on LdapRecord, which states that 2 records with the
                // same group key, or another spelling of it, are equal.
                IEntityGroup group = new EntityGroupImpl(childKey, IPerson.class);
                List<String> list = Collections.emptyList();
                LdapRecord proxy = new LdapRecord(group, list);
                if (!groupsSet.contains(proxy)) {
                    result = true;
                    break;
                } else {
                    log.debug("Child group is already in collection:  {}", childKey);
                }
            }
        }

        log.debug(
                "Query for children of parent group '{}':  {}",
                record.getGroup().getLocalKey(),
                result);

        return result;
    }

    /*
     * Implementation.
     */

    @PostConstruct
    private void postConstruct() {
        Factory.setInstance(this);
    }

    private IEntityGroup getRootGroup() {
        try {
            return rootGroupInitializer.get();
        } catch (ConcurrentException ce) {
            throw new RuntimeException("Failed to obtain the SmartLdap root group", ce);
        }
    }

    /** Refreshes the tree if it's time. It is missing if the first build failed. */
    private boolean isTreeMissing() {
        if (isTreeRefreshRequired()) {
            refreshTree();
        }
        if (groupsTree != null) {
            return false;
        }
        SourceFailures.add("SmartLdap", new IllegalStateException("The groups tree isn't built"));
        return true;
    }

    private boolean isTreeRefreshRequired() {

        if (groupsTree == null) {
            // No tree yet. Build on the first use. After a build that left no tree, wait out the
            // pause before another build, and never while one is already running.
            return noTreeAttemptAllowed();
        }

        if (groupsTreeRefreshIntervalSeconds <= 0) {
            // SmartLdap refresh feature may be disabled by setting
            // groupsTreeRefreshIntervalSeconds to zero or negative.
            return false;
        }

        // The 'lastTreeRefreshTime' member variable is volatile.  As of JDK 5,
        // this fact should make reads of this variable dependable in a multi-
        // threaded environment.
        final long treeExpiresTimestamp =
                lastTreeRefreshTime + (groupsTreeRefreshIntervalSeconds * 1000L);
        return System.currentTimeMillis() > treeExpiresTimestamp;
    }

    /**
     * Whether a caller with no tree should go to {@link #refreshTree}. The failure pause lives
     * here.
     */
    private synchronized boolean noTreeAttemptAllowed() {
        if (!treeAttempted) {
            // The first build has not finished. The caller either starts it or waits for the one
            // already running; either way it goes to refreshTree.
            return true;
        }
        if (treeBuilding) {
            // A background retry is running; one build at a time, even past the pause.
            return false;
        }
        // The first build failed and left no tree; wait out the pause before another.
        return nanoTime.getAsLong() - retryTreeAtNanos >= 0;
    }

    /** Rebuilds the groups tree in a worker thread when one is due. */
    private void refreshTree() {
        // Decide and start or pick up the worker under the lock, then join it without the lock, so
        // the worker can take the lock to store its result. The first build makes its callers wait;
        // a later one runs in the background.
        final Thread toJoin = startOrJoinFirstBuild();
        if (toJoin != null) {
            try {
                log.info("Joining the SmartLdap Refresh Worker Thread");
                toJoin.join();
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw new RuntimeException(ie);
            }
        }
    }

    /**
     * Returns the worker to wait for, or null to go on without the tree. While the first build runs
     * every caller gets that same worker, so they all have the tree when it finishes, or share its
     * one timeout when it fails. A build after a failed first one runs in the background.
     */
    private synchronized Thread startOrJoinFirstBuild() {

        // The first build is running: wait for that same one rather than start another.
        if (!treeAttempted && treeBuilding && firstBuildWorker != null) {
            return firstBuildWorker;
        }

        if (!isTreeRefreshRequired()) {
            // The groupsTree was already re-built, or a worker is already building, or the pause
            // after a failure has not passed.
            return null;
        }

        log.info("Refreshing groups tree for SmartLdap");

        final boolean noTree = groupsTree == null;
        // The first build with no tree makes its callers wait; a build after a failed first one, or
        // a refresh of an existing tree, runs in the background.
        final boolean firstBuild = noTree && !treeAttempted;

        final Thread refresh =
                new Thread("SmartLdap Refresh Worker") {
                    @Override
                    public void run() {
                        GroupsTree built = null;
                        try {
                            built = buildGroupsTree();
                        } catch (Throwable t) {
                            log.error("SmartLdapGroupStore failed to build the groups tree", t);
                        } finally {
                            // Clear the markers whatever happened, an Error included, or no build
                            // would ever start again.
                            finishRefresh(built, noTree);
                        }
                    }
                };
        refresh.setDaemon(true);
        // The markers are set after the start: if the thread can't start, a later request can try
        // again. The worker needs the lock to finish, so it can't clear them before they are set.
        refresh.start();
        if (noTree) {
            treeBuilding = true;
        }
        if (firstBuild) {
            firstBuildWorker = refresh;
        }

        if (!noTree) {
            // An existing tree is refreshed in the background, as before: never join, and keep the
            // refresh interval ticking from now.
            lastTreeRefreshTime = System.currentTimeMillis();
            return null;
        }
        return firstBuild ? refresh : null;
    }

    /** Stores a build's result and, on a failure with no tree, starts the pause. */
    private synchronized void finishRefresh(GroupsTree built, boolean noTree) {
        if (built != null) {
            groupsTree = built;
        }
        if (noTree) {
            // Even if the build failed, don't try again for another
            // groupsTreeRefreshIntervalSeconds.
            lastTreeRefreshTime = System.currentTimeMillis();
            if (built == null) {
                retryTreeAtNanos =
                        nanoTime.getAsLong() + (groupsTreeFailurePauseSeconds * 1_000_000_000L);
            }
            treeAttempted = true;
            treeBuilding = false;
            firstBuildWorker = null;
        }
    }

    /** The key of the group in the tree, also for another spelling of its DN, or null. */
    private static String findGroupKey(
            String key, Map<String, IEntityGroup> groups, Map<String, String> keysByDn) {
        return groups.containsKey(key) ? key : keysByDn.get(DnSpelling.normalize(key));
    }

    private String getContainingFolder(final String groupName) {
        final int index = groupName.lastIndexOf(this.groupTreeSeparator);
        return (index > 0) ? groupName.substring(0, index) : "";
    }

    private GroupsTree buildGroupsTree() {

        long timestamp = System.currentTimeMillis();

        // Prepare the new local indices...
        Map<String, IEntityGroup> newGroups =
                Collections.synchronizedMap(new HashMap<String, IEntityGroup>());
        Map<String, List<String>> newParents =
                Collections.synchronizedMap(new HashMap<String, List<String>>());
        Map<String, List<String>> newChildren =
                Collections.synchronizedMap(new HashMap<String, List<String>>());
        Map<String, List<String>> newKeysByUpperCaseName =
                Collections.synchronizedMap(new HashMap<String, List<String>>());
        Map<String, List<String>> newChildrenPersons =
                Collections.synchronizedMap(new HashMap<String, List<String>>());

        // Gather IEntityGroup objects from LDAP...
        if (StringUtils.isBlank(baseGroupDn)) {
            throw new IllegalStateException(
                    "SmartLDAP doesn't know where the groups are. Set ldap.smartLdap.baseGroupDn"
                            + " (baseGroupDn).");
        }
        if (ldapContext == null) {
            throw new IllegalStateException("ldapContext property not set");
        }
        if (groupTreeSeparator == null) {
            throw new IllegalStateException("groupTreeSeparator property not set");
        }
        if (attributesMapper != null) {
            if (contextMapper != null) {
                log.warn(
                        "Both attributesMapper and contextMapper are set -- attributesMapper will be used");
            }
        } else if (contextMapper == null) {
            throw new IllegalStateException(
                    "Either an AttributesMapper or a ContextMapper must be specified");
        }
        final RecordReader reader = new RecordReader();
        reader.read(baseGroupDn, filter, Collections.emptyList());
        final Set<LdapRecord> set = reader.records;

        log.info("init() found {} records", set.size());

        // Do a first loop to build the main catalog (newGroups)...
        for (LdapRecord r : set) {

            // newGroups (me)...
            IEntityGroup g = r.getGroup();
            log.debug("Adding LDAP group {}", g.getLocalKey());
            newGroups.put(g.getLocalKey(), g);
        }

        final Map<String, String> newKeysByDn = new HashMap<>();
        for (String key : newGroups.keySet()) {
            newKeysByDn.put(DnSpelling.normalize(key), key);
        }

        final PersonIndex newPersonIndex = new PersonIndex();

        // Do a second loop to build local indices...
        for (LdapRecord r : set) {

            IEntityGroup g = r.getGroup();
            log.debug("Adding relationships for {} ...", g.getLocalKey());

            // newParents (I am a parent for all my children)...
            for (String childKey : r.getKeysOfChildren()) {
                log.debug("Parent-processing child {} for group {}", childKey, g.getLocalKey());

                // NB:  We're only interested in relationships between
                // objects in the main catalog (i.e. newGroups);
                // discard everything else...
                // childkey case of DN
                if (childKeyModifier != null) {
                    childKey = childKeyModifier.convertLdapKey(childKey);
                }
                childKey = findGroupKey(childKey, newGroups, newKeysByDn);
                if (childKey != null) {
                    log.debug("Found child {} in new groups", childKey);

                    List<String> parentsList = newParents.get(childKey);
                    if (parentsList == null) {
                        log.debug("First parent for {}", childKey);
                        // first parent for this child...
                        parentsList = Collections.synchronizedList(new ArrayList<String>());
                        newParents.put(childKey, parentsList);
                    }
                    log.debug("Adding {} to parent list for {}", g.getLocalKey(), childKey);
                    parentsList.add(g.getLocalKey());
                }
            }

            // new_children...
            List<String> childrenList = Collections.synchronizedList(new ArrayList<String>());
            List<String> childrenPersonList = Collections.synchronizedList(new ArrayList<String>());
            for (String childKey : r.getKeysOfChildren()) {
                log.debug("Child-processing child {} for group {}", childKey, g.getLocalKey());
                // NB:  We're only interested in relationships between
                // objects in the main catalog (i.e. newGroups);
                // discard everything else...
                if (childKeyModifier != null) {
                    childKey = childKeyModifier.convertLdapKey(childKey);
                }
                final String childGroupKey = findGroupKey(childKey, newGroups, newKeysByDn);
                if (childGroupKey != null) {
                    log.debug(
                            "Found child {} in new groups ... adding to children list",
                            childGroupKey);
                    childrenList.add(childGroupKey);
                } else if (displayPersonMembers) {
                    childrenPersonList.add(childKey);
                }
            }
            if (personGroupsFrom == PersonGroupsFrom.MEMBERS) {
                newPersonIndex.add(g.getLocalKey(), r.getMembers());
            }
            newChildren.put(g.getLocalKey(), childrenList);
            newChildrenPersons.put(g.getLocalKey(), childrenPersonList);

            // newKeysByUpperCaseName...
            List<String> groupsWithMyName =
                    newKeysByUpperCaseName.get(g.getName().toUpperCase(Locale.ROOT));
            if (groupsWithMyName == null) {
                // I am the first group with my name (pretty likely)...
                groupsWithMyName = Collections.synchronizedList(new ArrayList<String>());
                newKeysByUpperCaseName.put(g.getName().toUpperCase(Locale.ROOT), groupsWithMyName);
            }
            groupsWithMyName.add(g.getLocalKey());

            // The name attribute is for searches. It isn't unique, so the group's name is its key.
            g.setName(g.getLocalKey());
        }

        // The key can say in which Grouper folder a group is. The reader made the folders.
        for (String key : newGroups.keySet()) {
            final String folder = getContainingFolder(key);
            if (!newGroups.containsKey(folder)) {
                continue;
            }
            final List<String> parentsList =
                    newParents.computeIfAbsent(
                            key, k -> Collections.synchronizedList(new ArrayList<String>()));
            if (!parentsList.contains(folder)) {
                parentsList.add(folder);
                newChildren.get(folder).add(key);
            }
        }

        /*
         * Now load the ROOT_GROUP into the collections...
         */

        // newGroups (me)...
        final IEntityGroup root = getRootGroup();
        newGroups.put(root.getLocalKey(), root);

        // newParents (I am a parent for all groups that have no other parent)...
        List<String> childrenOfRoot =
                Collections.synchronizedList(new ArrayList<String>()); // for later...
        for (String possibleChildKey : newGroups.keySet()) {
            if (!possibleChildKey.equals(root.getLocalKey())
                    && !newParents.containsKey(possibleChildKey)) {
                List<String> p = Collections.synchronizedList(new ArrayList<String>());
                p.add(root.getLocalKey());
                newParents.put(possibleChildKey, p);
                childrenOfRoot.add(possibleChildKey); // for later...
            }
        }

        // newChildren...
        newChildren.put(root.getLocalKey(), childrenOfRoot);

        // newKeysByUpperCaseName...
        List<String> groupsWithMyName =
                newKeysByUpperCaseName.get(root.getName().toUpperCase(Locale.ROOT));
        if (groupsWithMyName == null) {
            // I am the first group with my name (pretty likely)...
            groupsWithMyName = Collections.synchronizedList(new ArrayList<String>());
            newKeysByUpperCaseName.put(root.getName().toUpperCase(Locale.ROOT), groupsWithMyName);
        }
        groupsWithMyName.add(root.getLocalKey());

        final long benchmark = System.currentTimeMillis() - timestamp;
        log.info("Refresh of groups tree completed in {} milliseconds", benchmark);
        log.info("Total number of LDAP queries:  {}", reader.queries);
        final String msg =
                "init() :: final size of each collection is as follows..."
                        + "\n\tgroups={}"
                        + "\n\tparents={}"
                        + "\n\tchildren={}"
                        + "\n\tkeysByUpperCaseName={}";
        log.info(
                msg,
                newGroups.size(),
                newParents.size(),
                newChildren.size(),
                newKeysByUpperCaseName.size());

        if (log.isTraceEnabled()) {

            StringBuilder sbuilder = new StringBuilder();

            // newGroups...
            sbuilder.setLength(0);
            sbuilder.append("Here are the keys of the newGroups collection:");
            for (String s : newGroups.keySet()) {
                sbuilder.append("\n\t").append(s);
            }
            log.trace(sbuilder.toString());

            // newParents...
            sbuilder.setLength(0);
            sbuilder.append("Here are the parents of each child in the newParents collection:");
            for (Map.Entry<String, List<String>> y : newParents.entrySet()) {
                sbuilder.append("\n\tchild=").append(y.getKey());
                for (String s : y.getValue()) {
                    sbuilder.append("\n\t\tparent=").append(s);
                }
            }
            log.trace(sbuilder.toString());

            // newChildren...
            sbuilder.setLength(0);
            sbuilder.append("Here are the children of each parent in the newChildren collection:");
            for (Map.Entry<String, List<String>> y : newChildren.entrySet()) {
                sbuilder.append("\n\tparent=").append(y.getKey());
                for (String s : y.getValue()) {
                    sbuilder.append("\n\t\tchild=").append(s);
                }
            }
            log.trace(sbuilder.toString());

            // newKeysByUpperCaseName...
            sbuilder.append(
                    "Here are the groups that have each name in the newKeysByUpperCaseName collection:");
            for (Map.Entry<String, List<String>> y : newKeysByUpperCaseName.entrySet()) {
                sbuilder.append("\n\tname=").append(y.getKey());
                for (String s : y.getValue()) {
                    sbuilder.append("\n\t\tgroup=").append(s);
                }
            }
            log.trace(sbuilder.toString());
        }

        return new GroupsTree(
                newGroups,
                newParents,
                newChildren,
                newChildrenPersons,
                newKeysByUpperCaseName,
                newKeysByDn,
                newPersonIndex);
    }

    /*
     * Nested Types.
     */

    public static final class Factory implements IEntityGroupStoreFactory {

        private static IEntityGroupStore instance;

        private static void setInstance(IEntityGroupStore smartLdapGroupStore) {
            instance = smartLdapGroupStore;
        }

        /*
         * Public API.
         */
        @Override
        public IEntityGroupStore newGroupStore() throws GroupsException {
            return instance;
        }

        @Override
        public IEntityGroupStore newGroupStore(ComponentGroupServiceDescriptor svcDescriptor)
                throws GroupsException {
            return instance;
        }
    }

    private static final class GroupsTree {

        // Instance Members.
        private final Map<String, IEntityGroup> groups;
        private final Map<String, List<String>> parents;
        private final Map<String, List<String>> children;
        private final Map<String, List<String>> personChildren;
        private final Map<String, List<String>> keysByUpperCaseName;
        private final Map<String, String> keysByDn;
        private final PersonIndex personIndex;

        /*
         * Public API.
         */

        public GroupsTree(
                Map<String, IEntityGroup> groups,
                Map<String, List<String>> parents,
                Map<String, List<String>> children,
                Map<String, List<String>> personChildren,
                Map<String, List<String>> keysByUpperCaseName,
                Map<String, String> keysByDn,
                PersonIndex personIndex) {

            // Assertions.
            if (groups == null) {
                String msg = "Argument 'groups' cannot be null.";
                throw new IllegalArgumentException(msg);
            }
            if (parents == null) {
                String msg = "Argument 'parents' cannot be null.";
                throw new IllegalArgumentException(msg);
            }
            if (children == null) {
                String msg = "Argument 'children' cannot be null.";
                throw new IllegalArgumentException(msg);
            }
            if (personChildren == null) {
                String msg = "Argument 'personChildren' cannot be null.";
                throw new IllegalArgumentException(msg);
            }
            if (keysByUpperCaseName == null) {
                String msg = "Argument 'keysByUpperCaseName' cannot be null.";
                throw new IllegalArgumentException(msg);
            }

            // Instance Members.
            this.groups = groups;
            this.parents = parents;
            this.children = children;
            this.personChildren = personChildren;
            this.keysByUpperCaseName = keysByUpperCaseName;
            this.keysByDn = keysByDn;
            this.personIndex = personIndex;
        }

        public PersonIndex getPersonIndex() {
            return personIndex;
        }

        /** The key of the group in this tree, also for another spelling of its DN, or null. */
        public String getGroupKey(String key) {
            return findGroupKey(key, groups, keysByDn);
        }

        public Map<String, IEntityGroup> getGroups() {
            return groups;
        }

        public Map<String, List<String>> getParents() {
            return parents;
        }

        public Map<String, List<String>> getChildren() {
            return children;
        }

        public Map<String, List<String>> getPersonChildren() {
            return personChildren;
        }

        public Map<String, List<String>> getKeysByUpperCaseName() {
            return keysByUpperCaseName;
        }
    }

    /**
     * The groups of each member. A user name is only compared with members that are no DN, so that
     * nobody gets the groups of another person with a name that looks like that person's DN.
     */
    private static final class PersonIndex {

        private final Map<String, List<String>> groupsByDn = new HashMap<>();
        private final Map<String, List<String>> groupsByName = new HashMap<>();

        void add(String groupKey, List<String> members) {
            for (String member : members) {
                final String dn = DnSpelling.normalizeDn(member);
                if (dn != null) {
                    groupsByDn.computeIfAbsent(dn, k -> new ArrayList<>(2)).add(groupKey);
                } else {
                    groupsByName.computeIfAbsent(member, k -> new ArrayList<>(2)).add(groupKey);
                }
            }
        }

        boolean hasDns() {
            return !groupsByDn.isEmpty();
        }

        List<String> getGroupsByDn(String dn) {
            return groupsByDn.getOrDefault(DnSpelling.normalize(dn), Collections.emptyList());
        }

        List<String> getGroupsByName(String name) {
            return groupsByName.getOrDefault(name, Collections.emptyList());
        }
    }

    /** Reads the groups of the directory, with the groups in them, for one build of the tree. */
    private final class RecordReader {
        private final Set<LdapRecord> records = new HashSet<>();

        private final Pattern childKeyPattern =
                StringUtils.isEmpty(childGroupKeyRegex)
                        ? null
                        : Pattern.compile(childGroupKeyRegex);
        private int queries = 0;

        /**
         * @param groupChain the keys of the groups that led here, from the outermost
         */
        private void read(String baseDn, String groupFilter, List<String> groupChain) {
            queries++;
            // The keys of what is in each folder of Grouper, by the name of the folder
            final Map<String, List<String>> folders = new LinkedHashMap<>();
            for (final Object found : searchForRecords(baseDn, groupFilter)) {
                // The directory may allow circular references, and the group store doesn't
                final LdapRecord record =
                        detectAndEliminateGroupReferences((LdapRecord) found, groupChain);
                if (!records.add(withChildGroupKeys(record))) {
                    // Its tree of descendants was read the first time
                    continue;
                }
                addToFolders(record.getGroup(), folders);
                if (resolveMemberGroups) {
                    final List<String> newChain = new ArrayList<>(groupChain);
                    newChain.add(record.getGroup().getLocalKey());
                    for (final String dn : resolveDnList) {
                        if (hasUndiscoveredChildrenWithinDn(record, dn, records)) {
                            read(dn, memberFilter(record), newChain);
                        }
                    }
                }
            }
            addFolders(folders);
        }

        private String memberFilter(LdapRecord record) {
            return "(&"
                    + filter
                    + '('
                    + memberOfAttributeName
                    + '='
                    + LdapEncoder.filterEncode(record.getGroup().getLocalKey())
                    + "))";
        }

        /** With childGroupKeyRegex, only the children that match, by the key in their DN. */
        private LdapRecord withChildGroupKeys(LdapRecord record) {
            if (childKeyPattern == null) {
                return record;
            }
            return record.withKeysOfChildren(
                    record.getKeysOfChildren().stream()
                            .map(childKeyPattern::matcher)
                            .filter(Matcher::matches)
                            .map(matcher -> matcher.group(1))
                            .collect(Collectors.toList()));
        }

        /** Puts the group in the folder that its name begins with, and that folder in its own. */
        private void addToFolders(IEntityGroup group, Map<String, List<String>> folders) {
            String name = group.getName();
            String key = group.getLocalKey();
            boolean known = false;
            for (int end = name.lastIndexOf(groupTreeSeparator);
                    end > 0 && !known;
                    end = name.lastIndexOf(groupTreeSeparator)) {
                name = name.substring(0, end);
                known = folders.containsKey(name);
                folders.computeIfAbsent(name, folder -> new ArrayList<>()).add(key);
                key = name;
            }
        }

        private void addFolders(Map<String, List<String>> folders) {
            folders.forEach(
                    (name, keys) -> {
                        final IEntityGroup folder = new EntityTestingGroupImpl(name, IPerson.class);
                        folder.setCreatorID("System");
                        folder.setName(name);
                        folder.setDescription("Group associated to a folder in grouper.");
                        records.add(new LdapRecord(folder, keys));
                    });
        }
    }
}
