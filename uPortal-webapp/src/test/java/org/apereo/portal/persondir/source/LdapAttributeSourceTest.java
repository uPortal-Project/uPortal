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
package org.apereo.portal.persondir.source;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.unboundid.ldap.listener.InMemoryDirectoryServer;
import com.unboundid.ldap.listener.InMemoryDirectoryServerConfig;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.naming.SizeLimitExceededException;
import javax.naming.directory.BasicAttribute;
import javax.naming.directory.BasicAttributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.SearchControls;
import javax.naming.ldap.LdapContext;
import javax.naming.ldap.PagedResultsControl;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributes;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.dao.IncorrectResultSizeDataAccessException;
import org.springframework.ldap.core.AttributesMapper;
import org.springframework.ldap.core.ContextSource;
import org.springframework.ldap.core.LdapTemplate;
import org.springframework.ldap.core.support.LdapContextSource;
import org.springframework.ldap.core.support.SingleContextSource;
import org.springframework.test.util.ReflectionTestUtils;

public class LdapAttributeSourceTest {

    private static InMemoryDirectoryServer directory;
    private static LdapContextSource connections;

    private final LdapAttributeSource source = new LdapAttributeSource();

    @BeforeAll
    public static void startDirectory() throws Exception {
        final InMemoryDirectoryServerConfig config =
                new InMemoryDirectoryServerConfig("dc=example,dc=edu");
        config.setSchema(null);
        config.setMaxSizeLimit(100);
        directory = new InMemoryDirectoryServer(config);
        directory.add("dn: dc=example,dc=edu", "objectClass: domain", "dc: example");
        directory.add("dn: ou=people,dc=example,dc=edu", "objectClass: x", "ou: people");
        directory.add("dn: ou=other,dc=example,dc=edu", "objectClass: x", "ou: other");
        person("people", "amy", "Amy", "Smith", "member", "staff");
        person("people", "zoe", "Zoe", "O'Neil (Lab) \\ North*");
        person("people", "Sam", "Sam", "Smithson");
        person("other", "eve", "Eve", "Smith");
        for (int i = 0; i < 250; i++) {
            person("people", "many" + i, "Pat", "Many" + i);
        }
        directory.startListening();
        connections = new LdapContextSource();
        connections.setUrl("ldap://localhost:" + directory.getListenPort());
        connections.setBase("dc=example,dc=edu");
        connections.setAnonymousReadOnly(true);
        connections.afterPropertiesSet();
    }

    /** The attribute with the user name doesn't have to be in the result mapping. */
    @Test
    public void theUsernameAttributeIsAskedForToo() {
        source.setResultAttributeMapping(Map.of("sn", "sn"));
        source.setUnmappedUsernameAttribute("uid");
        source.afterPropertiesSet();
        assertEquals(Set.of("amy"), search("firstName", "Amy"));
        assertEquals(
                Map.of("sn", List.of("Smith")),
                source.search(Map.of("firstName", List.of("Amy")))
                        .people()
                        .iterator()
                        .next()
                        .getAttributes());
    }

    @Test
    public void anAttributeWithoutValuesIsAnEmptyList() throws Exception {
        final BasicAttributes found = new BasicAttributes("uid", "amy", true);
        found.put(new BasicAttribute("role"));
        final LdapTemplate template = mock(LdapTemplate.class);
        when(template.search(anyString(), anyString(), any(SearchControls.class), anyMapper()))
                .thenAnswer(
                        call ->
                                List.of(
                                        call.<AttributesMapper<?>>getArgument(3)
                                                .mapFromAttributes(found)));
        source.setLdapTemplate(template);
        assertEquals(List.of(), source.getPerson("amy").getAttributeValues("role"));
    }

    private static AttributesMapper<Object> anyMapper() {
        return any();
    }

    private static void person(String unit, String uid, String first, String last, String... roles)
            throws Exception {
        final com.unboundid.ldap.sdk.Entry entry =
                new com.unboundid.ldap.sdk.Entry(
                        "uid=" + uid + ",ou=" + unit + ",dc=example,dc=edu");
        entry.addAttribute("objectClass", "person");
        entry.addAttribute("uid", uid);
        entry.addAttribute("givenName", first);
        entry.addAttribute("sn", last);
        if (roles.length > 0) {
            entry.addAttribute("role", roles);
        }
        directory.add(entry);
    }

    @AfterAll
    public static void stopDirectory() {
        directory.shutDown(true);
    }

    @BeforeEach
    public void setUp() {
        source.setContextSource(connections);
        source.setBaseDN("ou=people");
        source.setQueryType(QueryType.OR);
        source.setQueryAttributeMapping(
                Map.of("username", "uid", "firstName", "givenName", "name", List.of("sn", "uid")));
        source.setResultAttributeMapping(
                Map.of("uid", Set.of("username", "user.login.id"), "sn", "sn", "role", "role"));
        source.afterPropertiesSet();
    }

    @Test
    public void aPersonHasTheMappedAttributesWithAllTheirValues() {
        final PersonAttributes amy = source.getPerson("amy");
        assertEquals("amy", amy.getName());
        assertEquals(
                Map.of(
                        "username", List.of("amy"),
                        "user.login.id", List.of("amy"),
                        "sn", List.of("Smith"),
                        "role", List.of("member", "staff")),
                amy.getAttributes());
        assertNull(source.getPerson("nobody"));
        assertNull(source.getPerson("eve"), "Below another base");
        assertEquals(Set.of("username", "user.login.id", "sn", "role"), source.getAttributeNames());
        assertEquals(Set.of("username", "firstName", "name"), source.getSearchableNames());
    }

    @Test
    public void aLookupTakesTheNameAsItIs() {
        assertNull(source.getPerson("am*"));
        assertNull(source.getPerson("a\\6dy"));
        assertNull(source.getPerson(" "));
        assertEquals("amy", source.getPerson(" amy ").getName(), "Spaces around it don't count");
    }

    @Test
    public void aSearchFindsWholeValuesAndPatterns() {
        assertEquals(Set.of("amy"), search("name", "smith"));
        assertEquals(Set.of("amy", "Sam"), search("name", "Smith*"));
        assertEquals(Set.of("Sam"), search("name", "*son"));
        assertEquals(Set.of("amy", "Sam"), search("username", "*am*"));
        assertEquals(Set.of(), search("name", "Smi"));
        assertEquals(Set.of(), search("role", "staff"), "Not in the mapping");
        assertEquals(Set.of(), search("name", " "));
    }

    @Test
    public void aSearchIsForOneOrForAllOfTheValues() {
        final Map<String, List<Object>> query =
                Map.of("firstName", List.of("Amy"), "name", List.of("Smith*"));
        assertEquals(Set.of("amy", "Sam"), names(source.search(query)));
        source.setQueryAttributeMapping(Map.of("firstName", "givenName", "name", "sn"));
        source.setQueryType(QueryType.AND);
        assertEquals(Set.of("amy"), names(source.search(query)));
    }

    @Test
    public void charactersOfAFilterAreOrdinaryCharacters() {
        for (final String template : new String[] {null, "(&(objectClass=person){0})"}) {
            source.setQueryTemplate(template);
            assertEquals(Set.of("zoe"), search("name", "O'Neil (Lab) \\ N*"));
            assertEquals(Set.of("zoe"), search("name", "*(Lab)*"));
            assertEquals(Set.of(), search("name", "O'Neil (Lab"));
            assertEquals(Set.of(), search("name", "Smith)(uid=*"));
        }
    }

    @Test
    public void theTemplateLimitsWhoIsFound() {
        source.setQueryTemplate("(&(role=staff){0})");
        assertEquals("amy", source.getPerson("amy").getName());
        assertNull(source.getPerson("zoe"));
        assertEquals(Set.of("amy"), search("name", "Smith*"));
    }

    /** Somebody found by an address gets their username from the directory. */
    @Test
    public void theDirectoryCanNameThePerson() {
        source.setQueryAttributeMapping(Map.of("username", "givenName", "name", "sn"));
        source.setUnmappedUsernameAttribute("uid");
        assertEquals("zoe", source.getPerson("Zoe").getName());
        assertEquals(Set.of("amy"), search("name", "Smith"));
    }

    /** As from a table that is joined with another one. */
    @Test
    public void theFirstOfSeveralEntriesForAPersonCounts() {
        source.setBaseDN("");
        source.setQueryAttributeMapping(Map.of("username", "sn"));
        assertEquals("Smith", source.getPerson("Smith").getName());

        source.setUnmappedUsernameAttribute("uid"); // Now they are amy and eve
        assertThrows(IncorrectResultSizeDataAccessException.class, () -> source.getPerson("Smith"));
    }

    @Test
    public void withoutAMappingTheNamesAreThoseOfTheDirectory() {
        final LdapAttributeSource plain = new LdapAttributeSource();
        plain.setContextSource(connections);
        plain.setUnmappedUsernameAttribute("uid");
        plain.afterPropertiesSet();
        final PersonAttributes zoe =
                plain.search(Map.of("givenName", List.of("Zoe"))).people().iterator().next();
        assertEquals("zoe", zoe.getName());
        assertEquals("Zoe", zoe.getAttributeValue("givenName"));
    }

    @Test
    public void theCaseCanBeChanged() {
        source.setCaseInsensitiveResultAttributesAsCollection(Set.of("sn"));
        source.setUsernameCaseCanonicalizationMode(CaseMode.UPPER);
        assertEquals("AMY", source.getPerson("amy").getName());
        assertEquals("smith", source.getPerson("amy").getAttributeValue("sn"));
    }

    /** The user lookup of the administrators searches all attributes for the same text. */
    @Test
    public void aSearchNamesPeopleAsTheDirectoryDoes() {
        source.setBaseDN("");
        final Map<String, List<Object>> smith =
                Map.of("username", List.of("Smith"), "name", List.of("Smith"));
        assertEquals(Set.of("amy", "eve"), names(source.search(smith)));
        // Both parts of the search find this one
        final PeopleFound amy =
                source.search(Map.of("username", List.of("Amy"), "firstName", List.of("Amy")));
        assertEquals(List.of("amy"), amy.people().stream().map(PersonAttributes::getName).toList());
    }

    /** As in a lookup, which asks for nothing else either. */
    @Test
    public void aSearchForAUsernameKeepsIt() {
        assertEquals(Set.of("AMY"), search("username", "AMY"));
        source.setResultAttributeMapping(Map.of("sn", "sn"));
        assertEquals(Set.of("AMY"), search("username", "AMY"));
    }

    /** The directory gives at most 100 entries for a search, or for each page of one. */
    @Test
    public void aSearchReadsPagesUpToItsLimit() {
        final Map<String, List<Object>> everybody = Map.of("name", List.of("Many*"));
        source.setQueryAttributeMapping(Map.of("name", "sn"));
        source.setUnmappedUsernameAttribute("uid");
        source.setPageSize(40);
        for (final int[] limitAndFound : new int[][] {{0, 250}, {250, 250}, {249, 249}, {3, 3}}) {
            source.setMaxSearchResults(limitAndFound[0]);
            final PeopleFound found = source.search(everybody);
            assertEquals(limitAndFound[1], found.people().size());
            assertEquals(limitAndFound[1] == 250, found.complete());
        }
    }

    /** Its next user would get a page in place of all entries. */
    @Test
    public void aSharedConnectionIsLeftWithoutPages() throws Exception {
        final LdapContext shared = (LdapContext) connections.getReadOnlyContext();
        final SingleContextSource one = new SingleContextSource(shared);
        try {
            source.setContextSource(one);
            source.setPageSize(40);
            assertEquals(250, source.search(Map.of("name", List.of("Many*"))).people().size());
            source.setMaxSearchResults(3);
            assertEquals(3, source.search(Map.of("name", List.of("Many*"))).people().size());

            assertFalse(
                    Arrays.stream(shared.getRequestControls())
                            .anyMatch(PagedResultsControl.class::isInstance));
        } finally {
            one.destroy();
        }
    }

    @Test
    public void theLimitOfTheDirectoryMakesASearchIncomplete() {
        source.setQueryAttributeMapping(Map.of("name", "sn"));
        source.setUnmappedUsernameAttribute("uid");
        source.setPageSize(0);
        final PeopleFound found = source.search(Map.of("name", List.of("Many*")));
        assertEquals(100, found.people().size());
        assertFalse(found.complete());
        assertTrue(source.search(Map.of("name", List.of("Smith"))).complete());
    }

    /** It has no pages, so the directory gives its 100 entries at most. */
    @Test
    public void withTheOldPoolASearchStopsAtTheLimitOfTheDirectory() throws Exception {
        final Object pool =
                BeanUtils.instantiateClass(
                        Class.forName(
                                "org.springframework.ldap.pool.factory.PoolingContextSource"));
        ReflectionTestUtils.invokeSetterMethod(
                pool, "contextSource", connections, ContextSource.class);
        source.setContextSource((ContextSource) pool);
        source.setQueryAttributeMapping(Map.of("name", "sn"));
        source.setUnmappedUsernameAttribute("uid");
        source.setPageSize(40);
        for (final int[] limitAndFound : new int[][] {{0, 100}, {3, 3}}) {
            source.setMaxSearchResults(limitAndFound[0]);
            final PeopleFound found = source.search(Map.of("name", List.of("Many*")));
            assertEquals(limitAndFound[1], found.people().size());
            assertFalse(found.complete());
        }
        assertTrue(source.search(Map.of("name", List.of("Smith"))).complete());
        ((DisposableBean) pool).destroy();
    }

    /** The LdapTemplate ignores this error. */
    @Test
    public void aLimitBeforeTheFirstEntryMakesASearchIncomplete() throws Exception {
        final DirContext context = mock(DirContext.class);
        when(context.search(anyString(), anyString(), any(SearchControls.class)))
                .thenThrow(new SizeLimitExceededException());
        final ContextSource full = mock(ContextSource.class);
        when(full.getReadOnlyContext()).thenReturn(context);
        source.setContextSource(full);

        final PeopleFound found = source.search(Map.of("name", List.of("Smith")));

        assertEquals(Set.of(), found.people());
        assertFalse(found.complete());
    }

    @Test
    public void aNullMappingIsNoMapping() {
        source.setQueryAttributeMapping(null);
        source.setResultAttributeMapping(null);
        source.setUnmappedUsernameAttribute("uid");
        assertEquals(Set.of("amy"), search("uid", "amy"));
    }

    @Test
    public void theConnectionsAreRequired() {
        assertThrows(
                IllegalStateException.class, () -> new LdapAttributeSource().afterPropertiesSet());
    }

    private Set<String> search(String attribute, String value) {
        return names(source.search(Map.of(attribute, List.of(value))));
    }

    private static Set<String> names(PeopleFound found) {
        return found.people().stream().map(PersonAttributes::getName).collect(Collectors.toSet());
    }
}
