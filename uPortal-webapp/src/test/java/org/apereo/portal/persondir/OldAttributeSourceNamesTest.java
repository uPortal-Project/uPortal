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
package org.apereo.portal.persondir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.unboundid.ldap.listener.InMemoryDirectoryServer;
import com.unboundid.ldap.listener.InMemoryDirectoryServerConfig;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.context.persondir.PersonDirectoryConfiguration;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributeDaoFilter;
import org.apereo.services.persondir.IPersonAttributes;
import org.apereo.services.persondir.support.AbstractDefaultAttributePersonAttributeDao;
import org.apereo.services.persondir.support.NamedPersonImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.annotation.Bean;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.ldap.core.support.LdapContextSource;

/** The XML and the Java sources of a site with uPortal 5, unchanged. */
@SuppressWarnings("deprecation")
public class OldAttributeSourceNamesTest {

    private static final String SUPPORT = "org.apereo.services.persondir.support.";

    private final GenericApplicationContext context = new GenericApplicationContext();
    private SingleConnectionDataSource database;
    private InMemoryDirectoryServer directory;

    @BeforeEach
    public void startSources() throws Exception {
        database = new SingleConnectionDataSource("jdbc:hsqldb:mem:oldnames", "sa", "", true);
        final JdbcTemplate jdbc = new JdbcTemplate(database);
        jdbc.execute("CREATE TABLE PEOPLE (NETID VARCHAR(20), LAST_NAME VARCHAR(20))");
        jdbc.execute("INSERT INTO PEOPLE VALUES ('amy', 'Smith')");
        jdbc.execute("CREATE TABLE ATTRS (NETID VARCHAR(20), K VARCHAR(20), V VARCHAR(20))");
        jdbc.execute("INSERT INTO ATTRS VALUES ('amy', 'role', 'staff')");
        jdbc.execute("INSERT INTO ATTRS VALUES ('amy', 'role', 'member')");

        final InMemoryDirectoryServerConfig config =
                new InMemoryDirectoryServerConfig("dc=example,dc=edu");
        config.setSchema(null);
        directory = new InMemoryDirectoryServer(config);
        directory.add("dn: dc=example,dc=edu", "objectClass: domain", "dc: example");
        directory.add(
                "dn: uid=amy,dc=example,dc=edu",
                "objectClass: inetOrgPerson",
                "uid: amy",
                "sn: Smith-Jones",
                "mail: amy@example.edu");
        directory.startListening();
        final LdapContextSource connections = new LdapContextSource();
        connections.setUrl("ldap://localhost:" + directory.getListenPort());
        connections.setAnonymousReadOnly(true);
        connections.afterPropertiesSet();

        context.getBeanFactory().registerSingleton("PersonDB", database);
        context.getBeanFactory().registerSingleton("defaultLdapContext", connections);
        final Bean bean =
                PersonDirectoryConfiguration.class
                        .getMethod("getUsernameAttributeProvider")
                        .getAnnotation(Bean.class);
        context.getBeanFactory()
                .registerSingleton(
                        bean.name()[0],
                        new PersonDirectoryConfiguration().getUsernameAttributeProvider());
    }

    @AfterEach
    public void stopSources() {
        context.close();
        directory.shutDown(true);
        new JdbcTemplate(database).execute("SHUTDOWN");
        database.destroy();
    }

    private void xml(String... beans) {
        final String file =
                "<beans xmlns='http://www.springframework.org/schema/beans'"
                        + " xmlns:xsi='http://www.w3.org/2001/XMLSchema-instance'"
                        + " xsi:schemaLocation='http://www.springframework.org/schema/beans"
                        + " http://www.springframework.org/schema/beans/spring-beans.xsd'>"
                        + String.join("", beans)
                        + "</beans>";
        new XmlBeanDefinitionReader(context)
                .loadBeanDefinitions(new ByteArrayResource(file.getBytes(StandardCharsets.UTF_8)));
        context.refresh();
    }

    private static final String LDAP =
            """
            <bean id="ldap" class="org.apereo.services.persondir.support.ldap.LdapPersonAttributeDao">
              <property name="contextSource" ref="defaultLdapContext"/>
              <property name="usernameAttributeProvider" ref="usernameAttributeProvider"/>
              <property name="baseDN" value="dc=example,dc=edu"/>
              <property name="queryTemplate" value="(&amp;(objectClass=inetOrgPerson){0})"/>
              <property name="queryType" value="OR"/>
              <property name="requireAllQueryAttributes" value="false"/>
              <property name="unmappedUsernameAttribute" value="uid"/>
              <property name="order" value="7"/>
              <property name="searchControls">
                <bean class="javax.naming.directory.SearchControls">
                  <property name="searchScope" value="2"/>
                  <property name="countLimit" value="50"/>
                </bean>
              </property>
              <property name="caseInsensitiveQueryAttributes">
                <map><entry key="username" value="LOWER"/></map>
              </property>
              <property name="caseInsensitiveResultAttributesAsCollection">
                <list><value>mail</value></list>
              </property>
              <property name="usernameCaseCanonicalizationMode" value="LOWER"/>
              <property name="queryAttributeMapping">
                <map><entry key="username" value="uid"/><entry key="sn" value="sn"/></map>
              </property>
              <property name="resultAttributeMapping">
                <map>
                  <entry key="uid"><set><value>uid</value><value>username</value></set></entry>
                  <entry key="mail"><value>mail</value></entry>
                  <entry key="sn"><null/></entry>
                </map>
              </property>
            </bean>
            """;

    private static final String JDBC =
            """
            <bean id="jdbc" class="org.apereo.services.persondir.support.jdbc.SingleRowJdbcPersonAttributeDao">
              <constructor-arg index="0" ref="PersonDB"/>
              <constructor-arg><value>SELECT * FROM PEOPLE WHERE {0}</value></constructor-arg>
              <property name="usernameAttributeProvider" ref="usernameAttributeProvider"/>
              <property name="caseInsensitiveDataAttributes">
                <map><entry key="NETID" value="LOWER"/></map>
              </property>
              <property name="queryAttributeMapping">
                <map><entry key="username" value="NETID"/></map>
              </property>
              <property name="resultAttributeMapping">
                <map>
                  <entry key="NETID"><set><value>username</value></set></entry>
                  <entry key="LAST_NAME"><value>sn</value></entry>
                </map>
              </property>
            </bean>
            """;

    @Test
    public void ldap() {
        xml(LDAP);
        final PersonAttributeSource source = context.getBean(PersonAttributeSource.class);
        final PersonAttributes amy = source.getPerson("AMY");
        assertEquals("amy", amy.getName());
        assertEquals(
                Map.of(
                        "uid", List.of("amy"),
                        "username", List.of("amy"),
                        "mail", List.of("amy@example.edu"),
                        "sn", List.of("Smith-Jones")),
                amy.getAttributes());
        assertEquals(Set.of("amy"), names(source.search(Map.of("sn", List.of("Smith*")))));
        assertEquals(7, source.getOrder());
    }

    /** The pool in the ldapContext.xml of uPortal 5. */
    @Test
    public void ldapWithTheOldPool() {
        xml(
                """
                <bean id="pool" class="org.springframework.ldap.pool.factory.PoolingContextSource">
                  <property name="contextSource" ref="defaultLdapContext"/>
                </bean>
                """,
                LDAP.replace("ref=\"defaultLdapContext\"", "ref=\"pool\""));
        final PersonAttributeSource source = context.getBean(PersonAttributeSource.class);
        assertEquals("amy", source.getPerson("amy").getName());
        assertEquals(Set.of("amy"), names(source.search(Map.of("sn", List.of("Smith*")))));
    }

    @Test
    public void rowForEachPerson() {
        xml(JDBC);
        final PersonAttributeSource source = context.getBean(PersonAttributeSource.class);
        assertEquals("Smith", source.getPerson("amy").getAttributeValue("sn"));
        assertNull(source.getPerson("nobody"));
    }

    @Test
    public void rowForEachAttribute() {
        xml(
                """
                <bean class="org.apereo.services.persondir.support.jdbc.MultiRowJdbcPersonAttributeDao">
                  <constructor-arg ref="PersonDB"/>
                  <constructor-arg value="SELECT K, V FROM ATTRS WHERE {0}"/>
                  <property name="nameValueColumnMappings"><map><entry key="K" value="V"/></map></property>
                  <property name="queryAttributeMapping">
                    <map><entry key="username" value="NETID"/></map>
                  </property>
                </bean>
                """);
        assertEquals(
                List.of("staff", "member"),
                context.getBean(PersonAttributeSource.class)
                        .getPerson("amy")
                        .getAttributeValues("role"));
    }

    private static final String FIXED_VALUES =
            """
              <property name="backingMap">
                <map>
                  <entry key="amy">
                    <map><entry key="campus"><list><value>North</value></list></entry></map>
                  </entry>
                  <entry key="zoe">
                    <map>
                      <entry key="campus"><list><value>South</value></list></entry>
                      <entry key="username"><list><value>zoe</value></list></entry>
                    </map>
                  </entry>
                </map>
              </property>
            </bean>
            """;

    @Test
    public void fixedValues() {
        xml("<bean class='" + SUPPORT + "ComplexStubPersonAttributeDao'>", FIXED_VALUES);
        final PersonAttributeSource source = context.getBean(PersonAttributeSource.class);
        assertEquals("amy", source.getPerson("amy").getName());
        assertEquals("North", source.getPerson("amy").getAttributeValue("campus"));
        assertNull(source.getPerson("nobody"));
        assertEquals(Set.of("zoe"), names(source.search(Map.of("username", List.of("z*")))));
        assertEquals(Set.of(), names(source.search(Map.of("campus", List.of("North")))));
        assertEquals(Set.of("campus", "username"), source.getAttributeNames());
        assertEquals(Set.of("username"), source.getSearchableNames());
    }

    @Test
    public void fixedValuesByAnotherAttribute() {
        xml(
                "<bean class='" + SUPPORT + "ComplexStubPersonAttributeDao'>",
                "<property name='queryAttributeName' value='nick'/>",
                FIXED_VALUES);
        final PersonAttributeSource source = context.getBean(PersonAttributeSource.class);
        assertNull(source.getPerson("zoe"));
        assertEquals(Set.of("zoe"), names(source.search(Map.of("nick", List.of("zoe")))));
    }

    @Test
    public void merging() {
        final Map<String, List<Object>> expected =
                Map.of(
                        "", List.of("Smith-Jones", "Smith"),
                        "merger.NoncollidingAttributeAdder", List.of("Smith-Jones"),
                        "merger.ReplacingAttributeAdder", List.of("Smith"),
                        "merger.MultivaluedAttributeMerger", List.of("Smith-Jones", "Smith"));
        final StringBuilder beans = new StringBuilder();
        for (final String merger : expected.keySet()) {
            beans.append("<bean id='merged").append(merger).append("' class='").append(SUPPORT);
            beans.append("MergingPersonAttributeDaoImpl'>");
            beans.append(
                    "<property name='usernameAttributeProvider' ref='usernameAttributeProvider'/>");
            if (!merger.isEmpty()) {
                beans.append("<property name='merger'><bean class='").append(SUPPORT);
                beans.append(merger).append("'/></property>");
            }
            beans.append("<property name='order' value='4'/>");
            beans.append("<property name='personAttributeDaos'><list>");
            beans.append("<ref bean='ldap'/><ref bean='jdbc'/></list></property></bean>");
        }
        xml(LDAP, JDBC, beans.toString());
        expected.forEach(
                (merger, values) ->
                        assertEquals(
                                values,
                                context.getBean("merged" + merger, PersonAttributeSource.class)
                                        .getPerson("amy")
                                        .getAttributeValues("sn"),
                                merger));
        assertEquals(4, context.getBean("merged", PersonAttributeSource.class).getOrder());
    }

    @Test
    public void anotherUsernameAttributeIsRefused() {
        final BeanCreationException e =
                assertThrows(
                        BeanCreationException.class,
                        () ->
                                xml(
                                        "<bean class='"
                                                + SUPPORT
                                                + "ldap.LdapPersonAttributeDao'>"
                                                + "<property name='usernameAttributeProvider'>"
                                                + "<bean class='"
                                                + SUPPORT
                                                + "SimpleUsernameAttributeProvider'>"
                                                + "<constructor-arg value='uid'/></bean>"
                                                + "</property></bean>"));
        assertTrue(e.toString().contains("can't be 'uid'"), e.toString());
    }

    /** With the base class that uPortal's own sources had. */
    @Test
    public void aJavaSourceWithTheBaseClass() {
        final PersonAttributeSource source = new LockerSource();
        assertEquals("L-17", source.getPerson("amy").getAttributeValue("locker"));
        assertNull(source.getPerson("zoe"));
        assertEquals(Set.of("amy"), names(source.search(Map.of("username", List.of("amy")))));
        assertEquals(Set.of("locker"), source.getAttributeNames());
        assertEquals(Set.of(), source.getSearchableNames(), "Null is an empty answer");
        ((LockerSource) source).setEnabled(false);
        assertNull(source.getPerson("amy"));
    }

    private static class LockerSource extends AbstractDefaultAttributePersonAttributeDao {
        @Override
        public Set<IPersonAttributes> getPeopleWithMultivaluedAttributes(
                Map<String, List<Object>> query, IPersonAttributeDaoFilter filter) {
            final String username = getUsernameAttributeProvider().getUsernameFromQuery(query);
            return "amy".equals(username)
                    ? Collections.singleton(
                            new NamedPersonImpl(username, Map.of("locker", List.of("L-17"))))
                    : null;
        }

        @Override
        public Set<String> getPossibleUserAttributeNames(IPersonAttributeDaoFilter filter) {
            return Set.of("locker");
        }

        @Override
        public Set<String> getAvailableQueryAttributes(IPersonAttributeDaoFilter filter) {
            return null;
        }
    }

    /** With each method of the interface in uPortal 5. */
    @Test
    public void aJavaSourceWithTheInterface() {
        final PersonAttributeSource source = new DirectSource();
        assertEquals("amy", source.getPerson("amy").getName());
        assertEquals(Set.of("amy"), names(source.search(Map.of("sn", List.of("Smith")))));
        assertEquals(3, source.getOrder());
    }

    /** uPortal 5 asks a source for one person with the same method as for a search. */
    @Test
    public void aJavaSourceOnlyNeedsTheMethodThatThePortalAskedBefore() {
        final PersonAttributeSource source =
                new DirectSource() {
                    @Override
                    public IPersonAttributes getPerson(
                            String uid, IPersonAttributeDaoFilter filter) {
                        throw new UnsupportedOperationException();
                    }

                    @Override
                    public Set<IPersonAttributes> getPeopleWithMultivaluedAttributes(
                            Map<String, List<Object>> query, IPersonAttributeDaoFilter filter) {
                        return Map.of("username", List.of("amy")).equals(query)
                                ? super.getPeopleWithMultivaluedAttributes(query, filter)
                                : null;
                    }
                };
        assertEquals("amy", source.getPerson("amy").getName());
        assertNull(source.getPerson("zoe"));
    }

    private static class DirectSource implements IPersonAttributeDao {
        private static final IPersonAttributes AMY = new NamedPersonImpl("amy", Map.of());

        @Override
        public IPersonAttributes getPerson(String uid, IPersonAttributeDaoFilter filter) {
            return AMY;
        }

        @Override
        public Set<IPersonAttributes> getPeople(
                Map<String, Object> query, IPersonAttributeDaoFilter filter) {
            return Set.of(AMY);
        }

        @Override
        public Set<IPersonAttributes> getPeopleWithMultivaluedAttributes(
                Map<String, List<Object>> query, IPersonAttributeDaoFilter filter) {
            return Set.of(AMY);
        }

        @Override
        public Set<String> getPossibleUserAttributeNames(IPersonAttributeDaoFilter filter) {
            return Set.of();
        }

        @Override
        public Set<String> getAvailableQueryAttributes(IPersonAttributeDaoFilter filter) {
            return Set.of();
        }

        @Override
        public Map<String, List<Object>> getMultivaluedUserAttributes(
                Map<String, List<Object>> seed, IPersonAttributeDaoFilter filter) {
            return Map.of();
        }

        @Override
        public Map<String, List<Object>> getMultivaluedUserAttributes(
                String uid, IPersonAttributeDaoFilter filter) {
            return Map.of();
        }

        @Override
        public Map<String, Object> getUserAttributes(
                Map<String, Object> seed, IPersonAttributeDaoFilter filter) {
            return Map.of();
        }

        @Override
        public Map<String, Object> getUserAttributes(String uid, IPersonAttributeDaoFilter filter) {
            return Map.of();
        }

        @Override
        public int getOrder() {
            return 3;
        }

        @Override
        public String[] getId() {
            return new String[] {"direct"};
        }

        @Override
        public boolean isEnabled() {
            return true;
        }

        @Override
        public int compareTo(IPersonAttributeDao other) {
            return 0;
        }
    }

    private static Set<String> names(PeopleFound found) {
        return found.people().stream().map(PersonAttributes::getName).collect(Collectors.toSet());
    }
}
