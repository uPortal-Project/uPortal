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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.persondir.PortalRootPersonAttributeDao;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

public class JdbcAttributeSourceTest {

    private SingleConnectionDataSource database;

    @BeforeEach
    public void createTables() {
        database = new SingleConnectionDataSource("jdbc:hsqldb:mem:attributes", "sa", "", true);
        final JdbcTemplate jdbc = new JdbcTemplate(database);
        jdbc.execute(
                "CREATE TABLE PEOPLE (NETID VARCHAR(20), SN VARCHAR(20), PHONE VARCHAR(20),"
                        + " ROLES VARCHAR(20) ARRAY)");
        jdbc.execute("INSERT INTO PEOPLE VALUES ('amy', 'Smith', NULL, ARRAY['a', 'b'])");
        jdbc.execute("INSERT INTO PEOPLE VALUES ('Zoe', 'Jones', '0101', NULL)");
        jdbc.execute("CREATE TABLE DETAILS (NETID VARCHAR(20), ATTR VARCHAR(20), VAL VARCHAR(20))");
        jdbc.execute("INSERT INTO DETAILS VALUES ('amy', 'mail', 'amy@example.org')");
        jdbc.execute("INSERT INTO DETAILS VALUES ('amy', 'phone', '0102')");
        jdbc.execute("INSERT INTO DETAILS VALUES ('amy', 'phone', '0103')");
        jdbc.execute("INSERT INTO DETAILS VALUES ('zoe', 'phone', '0104')");
    }

    @AfterEach
    public void dropTables() {
        new JdbcTemplate(database).execute("SHUTDOWN");
        database.destroy();
    }

    private JdbcAttributeSource people() {
        final JdbcAttributeSource source =
                new JdbcAttributeSource(database, "SELECT * FROM PEOPLE WHERE {0}");
        source.setQueryAttributeMapping(Map.of("username", "NETID", "sn", "SN"));
        source.setResultAttributeMapping(
                Map.of("netid", "username", "SN", "sn", "PHONE", "phone", "ROLES", "roles"));
        return source;
    }

    @Test
    public void aRowIsAPerson() {
        final PersonAttributes amy = people().getPerson("amy");
        assertEquals("amy", amy.getName());
        assertEquals(
                Map.of(
                        "username", List.of("amy"),
                        "sn", List.of("Smith"),
                        "phone", List.of(),
                        "roles", List.of("a", "b")),
                amy.getAttributes(),
                "A column without a value is an empty list");
        assertNull(people().getPerson("nobody"));
        assertNull(people().getPerson("a%"));
        assertNull(people().getPerson("am*"));
        assertNull(people().getPerson("' OR 'a'='a"));
    }

    @Test
    public void aSearchTakesTheNamesFromTheRows() {
        assertEquals(Set.of("amy"), names(people().search(Map.of("sn", List.of("Smith")))));
        assertEquals(Set.of("amy", "Zoe"), names(people().search(Map.of("sn", List.of("*")))));
        final Map<String, List<Object>> both =
                Map.of("username", List.of("amy"), "sn", List.of("Jones"));
        assertEquals(Set.of(), names(people().search(both)));
        final JdbcAttributeSource either = people();
        either.setQueryType(QueryType.OR);
        either.setUnmappedUsernameAttribute("NETID");
        assertEquals(Set.of("amy", "Zoe"), names(either.search(both)));
        assertEquals(Set.of(), names(people().search(Map.of("phone", List.of("0101")))));
    }

    /** Without the username in the result, nobody can say who was found by another attribute. */
    @Test
    public void aSearchGivesNobodyTheUsernameOfAnotherPerson() {
        final Map<String, List<Object>> smith =
                Map.of("username", List.of("Smith"), "sn", List.of("Smith"));
        final JdbcAttributeSource source = people();
        source.setQueryType(QueryType.OR);
        assertEquals(Set.of("amy"), names(source.search(smith)));
        source.setResultAttributeMapping(Map.of("SN", "sn"));
        assertEquals(Set.of(), names(source.search(smith)));
        final Map<String, List<Object>> exactly =
                Map.of("username", List.of("amy"), "sn", List.of("amy"));
        assertEquals(Set.of("amy"), names(source.search(exactly)));

        source.setQueryType(QueryType.AND);
        final Map<String, List<Object>> amy =
                Map.of("username", List.of("amy"), "sn", List.of("Smith"));
        assertEquals(Set.of("amy"), names(source.search(amy)));
        source.setQueryAttributeMapping(Map.of("sn", "SN"));
        assertEquals(Set.of(), names(source.search(smith)), "Nobody asked for the username");
    }

    @Test
    public void aSearchKeepsPeopleWithSeveralRowsApart() {
        final JdbcTemplate jdbc = new JdbcTemplate(database);
        jdbc.execute(
                "CREATE TABLE NAMES (USERNAME VARCHAR(20), ATTR VARCHAR(20), VAL VARCHAR(20))");
        jdbc.execute("INSERT INTO NAMES VALUES ('amy', 'sn', 'Smith'), ('eve', 'sn', 'Smith')");
        final NameValueJdbcAttributeSource source =
                new NameValueJdbcAttributeSource(database, "SELECT * FROM NAMES WHERE {0}");
        source.setQueryAttributeMapping(Map.of("username", "USERNAME", "sn", "VAL"));
        source.setNameValueColumnMappings(Map.of("ATTR", "VAL"));
        source.setQueryType(QueryType.OR);
        assertEquals(
                Set.of("amy", "eve"),
                names(source.search(Map.of("username", List.of("Smith"), "sn", List.of("Smith")))));

        final NameValueJdbcAttributeSource nameless =
                new NameValueJdbcAttributeSource(database, "SELECT ATTR, VAL FROM NAMES WHERE {0}");
        nameless.setQueryAttributeMapping(Map.of("username", "USERNAME", "sn", "VAL"));
        nameless.setNameValueColumnMappings(Map.of("ATTR", "VAL"));
        nameless.setQueryType(QueryType.OR);
        final Map<String, List<Object>> query =
                Map.of("username", List.of("amy"), "sn", List.of("Smith"));
        assertEquals(Set.of("amy"), names(nameless.search(query)));
    }

    @Test
    public void columnsCanBeComparedInAnyCase() {
        final JdbcAttributeSource source = people();
        assertNull(source.getPerson("ZOE"));
        source.setCaseInsensitiveQueryAttributesAsCollection(Set.of("username"));
        source.setCaseInsensitiveDataAttributesAsCollection(Set.of("NETID"));
        source.setUnmappedUsernameAttribute("NETID");
        assertEquals("Zoe", source.getPerson("ZOE").getName());
    }

    @Test
    public void severalRowsCanMakeAPerson() {
        final NameValueJdbcAttributeSource source =
                new NameValueJdbcAttributeSource(database, "SELECT * FROM DETAILS WHERE {0}");
        source.setQueryAttributeMapping(Map.of("username", "NETID", "value", "VAL"));
        source.setNameValueColumnMappings(Map.of("ATTR", "VAL"));
        source.setResultAttributeMapping(Map.of("mail", "mail", "phone", "telephoneNumber"));
        assertEquals(
                Map.of(
                        "mail", List.of("amy@example.org"),
                        "telephoneNumber", List.of("0102", "0103")),
                source.getPerson("amy").getAttributes());
        assertNull(source.getPerson("nobody"));

        source.setUnmappedUsernameAttribute("NETID");
        assertEquals(Set.of("amy", "zoe"), names(source.search(Map.of("value", List.of("01*")))));

        source.setNameValueColumnMappings(Map.of("ATTR", "MISSING"));
        assertThrows(IllegalStateException.class, () -> source.getPerson("amy"));
    }

    /** As in uPortal 5: the first source that has the column decides, also without a value. */
    @Test
    public void aLaterSourceDoesNotFillAColumnWithoutAValue() {
        assertNoPhone(people());
    }

    @Test
    public void aLaterSourceDoesNotFillARowWithoutAValue() {
        new JdbcTemplate(database).execute("INSERT INTO DETAILS VALUES ('ben', 'phone', NULL)");
        final NameValueJdbcAttributeSource source = details();
        final PersonAttributes ben = portal(source, laterSource("ben")).getPerson("ben");
        assertEquals("From another source", ben.getAttributeValue("mail"));
        assertFalse(ben.getAttributes().containsKey("phone"));
    }

    private static void assertNoPhone(PersonAttributeSource source) {
        final PersonAttributes amy = portal(source, laterSource("amy")).getPerson("amy");
        assertEquals("From another source", amy.getAttributeValue("mail"));
        assertFalse(amy.getAttributes().containsKey("phone"));
        assertEquals(
                Set.of(false),
                portal(source, laterSource("amy"))
                        .search(Map.of("username", List.of("amy")))
                        .people()
                        .stream()
                        .map(person -> person.getAttributes().containsKey("phone"))
                        .collect(Collectors.toSet()));
    }

    private static PersonAttributeSource laterSource(String username) {
        final PersonAttributes person =
                new SimplePersonAttributes(
                        username,
                        Map.of(
                                "phone", List.of("From another source"),
                                "mail", List.of("From another source")));
        final PersonAttributeSource source = mock(PersonAttributeSource.class);
        when(source.getPerson(username)).thenReturn(person);
        when(source.search(any())).thenReturn(PeopleFound.all(Set.of(person)));
        return source;
    }

    /** The source that the rest of the portal asks. */
    private static PersonAttributeSource portal(PersonAttributeSource... sources) {
        final MergingAttributeSource merging = new MergingAttributeSource();
        merging.setSources(List.of(sources));
        return new PortalRootPersonAttributeDao(merging);
    }

    private NameValueJdbcAttributeSource details() {
        final NameValueJdbcAttributeSource source =
                new NameValueJdbcAttributeSource(database, "SELECT * FROM DETAILS WHERE {0}");
        source.setQueryAttributeMapping(Map.of("username", "NETID", "value", "VAL"));
        source.setNameValueColumnMappings(Map.of("ATTR", "VAL"));
        return source;
    }

    @Test
    public void theConditionOfTheSiteStaysApartFromTheGeneratedOne() {
        final JdbcAttributeSource source =
                new JdbcAttributeSource(
                        database, "SELECT * FROM PEOPLE WHERE SN = 'Smith' AND {0}");
        source.setQueryAttributeMapping(Map.of("username", List.of("NETID", "PHONE"), "sn", "SN"));
        source.setUnmappedUsernameAttribute("NETID");
        source.setQueryType(QueryType.OR);
        assertEquals("amy", source.getPerson("amy").getName());
        assertNull(source.getPerson("0101"));
        assertEquals(Set.of("amy"), names(source.search(Map.of("sn", List.of("*")))));
        assertEquals(
                Set.of("amy"),
                names(source.search(Map.of("username", List.of("a*"), "sn", List.of("Jones")))));
    }

    @Test
    public void aRowWithoutAUsernameIsLeftOut() {
        new JdbcTemplate(database).execute("INSERT INTO DETAILS VALUES (NULL, 'phone', '0105')");
        final NameValueJdbcAttributeSource source = details();
        source.setUnmappedUsernameAttribute("NETID");
        assertEquals(Set.of("amy", "zoe"), names(source.search(Map.of("value", List.of("01*")))));
    }

    private static Set<String> names(PeopleFound found) {
        return found.people().stream().map(PersonAttributes::getName).collect(Collectors.toSet());
    }
}
