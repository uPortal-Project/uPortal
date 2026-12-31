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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.naming.NameAlreadyBoundException;
import javax.naming.NamingException;
import javax.naming.directory.Attributes;
import javax.naming.directory.BasicAttribute;
import javax.naming.directory.BasicAttributes;
import javax.naming.directory.DirContext;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributes;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.ldap.core.support.LdapContextSource;

/**
 * An attribute source with the XML of a site, against Microsoft's AD LDS. adlds.yml runs it with
 * the variables ADLDS_URL, ADLDS_USER and ADLDS_PASSWORD. AD LDS has no sAMAccountName, so the user
 * name is the userPrincipalName here.
 */
public class PersonAttributesAdLdsTest {

    private static final String URL = System.getenv("ADLDS_URL");
    private static final String BASE = "DC=example,DC=edu";

    private static final String SOURCE =
            """
            <beans xmlns="http://www.springframework.org/schema/beans"
                xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                xsi:schemaLocation="http://www.springframework.org/schema/beans
                    http://www.springframework.org/schema/beans/spring-beans.xsd">
              <bean id="source"
                  class="org.apereo.services.persondir.support.ldap.LdapPersonAttributeDao">
                <property name="contextSource" ref="directory"/>
                <property name="baseDN" value="OU=accounts"/>
                <property name="queryTemplate" value="(&amp;(objectClass=user){0})"/>
                <property name="queryType" value="OR"/>
                <property name="unmappedUsernameAttribute" value="userPrincipalName"/>
                <property name="queryAttributeMapping">
                  <map>
                    <entry key="username" value="userPrincipalName"/>
                    <entry key="givenName" value="givenName"/>
                    <entry key="sn" value="sn"/>
                  </map>
                </property>
                <property name="resultAttributeMapping">
                  <map>
                    <entry key="userPrincipalName">
                      <set><value>username</value><value>user.login.id</value></set>
                    </entry>
                    <entry key="displayName"><value>displayName</value></entry>
                    <entry key="otherTelephone"><value>telephoneNumber</value></entry>
                  </map>
                </property>
              </bean>
            </beans>
            """;

    private static GenericApplicationContext context;
    private static IPersonAttributeDao source;

    @BeforeAll
    public static void createPeople() throws NamingException {
        assumeTrue(URL != null);
        final LdapContextSource directory = new LdapContextSource();
        directory.setUrl(URL);
        directory.setBase(BASE);
        directory.setUserDn(System.getenv("ADLDS_USER"));
        directory.setPassword(System.getenv("ADLDS_PASSWORD"));
        directory.afterPropertiesSet();

        final DirContext entries = directory.getReadWriteContext();
        try {
            add(entries, "OU=accounts", "organizationalUnit", Map.of());
            addPerson(entries, "Ada", "Lovell", "555 0101", "555 0102");
            addPerson(entries, "Adam", "Łukasz", "555 0103");
        } finally {
            entries.close();
        }

        context = new GenericApplicationContext();
        context.getBeanFactory().registerSingleton("directory", directory);
        new XmlBeanDefinitionReader(context)
                .loadBeanDefinitions(
                        new ByteArrayResource(SOURCE.getBytes(StandardCharsets.UTF_8)));
        context.refresh();
        source = context.getBean(IPersonAttributeDao.class);
    }

    @AfterAll
    public static void closeContext() {
        if (context != null) {
            context.close();
        }
    }

    private static void addPerson(DirContext entries, String first, String last, String... phones)
            throws NamingException {
        add(
                entries,
                "CN=" + first + ",OU=accounts",
                "user",
                Map.of(
                        "userPrincipalName", List.of(first.toLowerCase() + "@example.edu"),
                        "givenName", List.of(first),
                        "sn", List.of(last),
                        "displayName", List.of(last + ", " + first),
                        "otherTelephone", List.of(phones)));
    }

    private static void add(
            DirContext entries, String name, String type, Map<String, List<String>> values)
            throws NamingException {
        final Attributes entry = new BasicAttributes("objectClass", type, true);
        values.forEach(
                (attribute, all) -> {
                    entry.put(new BasicAttribute(attribute));
                    all.forEach(entry.get(attribute)::add);
                });
        try {
            entries.createSubcontext(name, entry).close();
        } catch (NameAlreadyBoundException e) {
            // From an earlier run on the same instance
        }
    }

    @Test
    public void testAPersonHasTheMappedAttributes() {
        final IPersonAttributes person = source.getPerson("ada@example.edu", null);
        assertEquals("ada@example.edu", person.getName());
        assertEquals(List.of("ada@example.edu"), person.getAttributeValues("user.login.id"));
        assertEquals("Lovell, Ada", person.getAttributeValue("displayName"));
        assertEquals(
                Set.of("555 0101", "555 0102"),
                Set.copyOf(person.getAttributeValues("telephoneNumber")));
        assertNull(source.getPerson("nobody@example.edu", null));
    }

    @Test
    public void testASearchFindsPeople() {
        assertEquals(Set.of("ada@example.edu"), search("givenName", "ada"));
        assertEquals(Set.of("ada@example.edu", "adam@example.edu"), search("givenName", "Ada*"));
        assertEquals(Set.of("ada@example.edu"), search("sn", "Lovell"));
        assertEquals(Set.of("adam@example.edu"), search("sn", "Łuk*"));
        assertEquals(Set.of(), search("sn", "Love"));
    }

    private Set<String> search(String attribute, String value) {
        return source.getPeople(Map.of(attribute, value), null).stream()
                .map(IPersonAttributes::getName)
                .collect(Collectors.toSet());
    }
}
