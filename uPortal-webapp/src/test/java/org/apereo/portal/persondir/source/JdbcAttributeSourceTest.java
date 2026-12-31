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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributes;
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
                        "roles", List.of("a", "b")),
                amy.getAttributes(),
                "Without the column that has no value");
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

    private static Set<String> names(PeopleFound found) {
        return found.people().stream().map(PersonAttributes::getName).collect(Collectors.toSet());
    }
}
