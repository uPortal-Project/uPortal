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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.commons.io.IOUtils;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericXmlApplicationContext;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.ldap.core.ContextSource;
import org.springframework.test.util.ReflectionTestUtils;

/** The settings of SmartLDAP: the shipped groupsContext.xml, and one of an overlay from 5.17. */
public class SmartLdapSettingsTest {

    private static final String SHIPPED = "properties/contexts/groupsContext.xml";

    private final ContextSource defaultLdapContext = mock(ContextSource.class);
    private GenericXmlApplicationContext context;

    @AfterEach
    public void close() {
        if (context != null) {
            context.close();
        }
    }

    @Test
    public void withoutSettingsTheDefaultsApply() {
        final SmartLdapGroupStore store = store(new ClassPathResource(SHIPPED), new Properties());

        assertSame(defaultLdapContext, get(store, "ldapContext"));
        assertEquals("", get(store, "baseGroupDn"));
        assertEquals("(objectCategory=group)", get(store, "filter"));
        assertEquals("MEMBER_OF", get(store, "personGroupsFrom").toString());
        assertEquals("memberOf", get(store, "memberOfAttributeName"));
        assertEquals("distinguishedName", get(store, "personDnAttributeName"));
        assertEquals("", get(store, "personFilter"));
        assertEquals("", get(store, "personBaseDn"));
        assertEquals("", get(store, "childGroupKeyRegex"));
        assertEquals(":", get(store, "groupTreeSeparator"));
        assertEquals(false, get(store, "displayPersonMembers"));
        assertEquals(false, get(store, "resolveMemberGroups"));
        assertEquals(List.of(""), get(store, "resolveDnList"));
        assertEquals(500, get(store, "pageSize"));
        assertEquals(900L, get(store, "groupsTreeRefreshIntervalSeconds"));
        assertEquals(10L, get(store, "groupsTreeFailurePauseSeconds"));
        assertEquals(10L, get(store, "personFailurePauseSeconds"));
        final Object mapper = get(store, "attributesMapper");
        assertEquals("distinguishedName", get(mapper, "keyAttributeName"));
        assertEquals("cn", get(mapper, "groupNameAttributeName"));
        assertEquals("member", get(mapper, "membershipAttributeName"));
    }

    @Test
    public void eachPropertySetsItsField() {
        final Properties properties = new Properties();
        properties.setProperty("ldap.smartLdap.baseGroupDn", "ou=groups");
        properties.setProperty("ldap.smartLdap.filter", "(objectClass=groupOfNames)");
        properties.setProperty("ldap.smartLdap.personGroupsFrom", "members");
        properties.setProperty("ldap.smartLdap.memberOfAttributeName", "groups");
        properties.setProperty("ldap.smartLdap.personDnAttributeName", "dn");
        properties.setProperty("ldap.smartLdap.personFilter", "(uid={0})");
        properties.setProperty("ldap.smartLdap.personBaseDn", "ou=people");
        properties.setProperty("ldap.smartLdap.childGroupKeyRegex", "cn=(.*),ou=groups");
        properties.setProperty("ldap.smartLdap.groupTreeSeparator", "/");
        properties.setProperty("ldap.smartLdap.displayPersonMembers", "true");
        properties.setProperty("ldap.smartLdap.resolveMemberGroups", "true");
        properties.setProperty("ldap.smartLdap.resolveDn", "ou=all");
        properties.setProperty("ldap.smartLdap.pageSize", "7");
        properties.setProperty("ldap.smartLdap.groupsTreeRefreshIntervalSeconds", "8");
        properties.setProperty("ldap.smartLdap.groupsTreeFailurePauseSeconds", "9");
        properties.setProperty("ldap.smartLdap.personFailurePauseSeconds", "11");
        properties.setProperty("ldap.smartLdap.keyAttributeName", "key");
        properties.setProperty("ldap.smartLdap.groupNameAttributeName", "name");
        properties.setProperty("ldap.smartLdap.membershipAttributeName", "uniqueMember");

        final SmartLdapGroupStore store = store(new ClassPathResource(SHIPPED), properties);

        assertEquals("ou=groups", get(store, "baseGroupDn"));
        assertEquals("(objectClass=groupOfNames)", get(store, "filter"));
        assertEquals("MEMBERS", get(store, "personGroupsFrom").toString());
        assertEquals("groups", get(store, "memberOfAttributeName"));
        assertEquals("dn", get(store, "personDnAttributeName"));
        assertEquals("(uid={0})", get(store, "personFilter"));
        assertEquals("ou=people", get(store, "personBaseDn"));
        assertEquals("cn=(.*),ou=groups", get(store, "childGroupKeyRegex"));
        assertEquals("/", get(store, "groupTreeSeparator"));
        assertEquals(true, get(store, "displayPersonMembers"));
        assertEquals(true, get(store, "resolveMemberGroups"));
        assertEquals(List.of("ou=all"), get(store, "resolveDnList"));
        assertEquals(7, get(store, "pageSize"));
        assertEquals(8L, get(store, "groupsTreeRefreshIntervalSeconds"));
        assertEquals(9L, get(store, "groupsTreeFailurePauseSeconds"));
        assertEquals(11L, get(store, "personFailurePauseSeconds"));
        final Object mapper = get(store, "attributesMapper");
        assertEquals("key", get(mapper, "keyAttributeName"));
        assertEquals("name", get(mapper, "groupNameAttributeName"));
        assertEquals("uniqueMember", get(mapper, "membershipAttributeName"));
    }

    /** An administrator finds every setting, with its real default, in portal.properties. */
    @Test
    public void portalPropertiesDescribesEverySetting() throws Exception {
        final List<String> settings = new ArrayList<>();
        final Matcher matcher =
                Pattern.compile("\\$\\{(ldap\\.smartLdap\\.\\w+):([^}]*)}").matcher(read(SHIPPED));
        while (matcher.find()) {
            settings.add("#" + matcher.group(1) + "=" + matcher.group(2));
        }
        final List<String> described = new ArrayList<>();
        for (final String line : read("properties/portal.properties").split("\\R")) {
            if (line.startsWith("#ldap.smartLdap.")) {
                described.add(line);
            }
        }
        settings.sort(null);
        described.sort(null);
        assertEquals(settings, described);
    }

    /** The file of uPortal 5.17, as a site has it in its overlay. */
    @Test
    public void aFileFromAnOverlayWorksAsBefore() {
        final String xml =
                "<beans xmlns='http://www.springframework.org/schema/beans'"
                        + " xmlns:xsi='http://www.w3.org/2001/XMLSchema-instance'"
                        + " xsi:schemaLocation='http://www.springframework.org/schema/beans"
                        + " http://www.springframework.org/schema/beans/spring-beans.xsd'>"
                        + "<bean id='smartLdapGroupStore' lazy-init='false'"
                        + " class='org.apereo.portal.groups.smartldap.SmartLdapGroupStore'>"
                        + "<property name='ldapContext' ref='defaultLdapContext'/>"
                        + "<property name='memberOfAttributeName' value='memberOf'/>"
                        + "<property name='baseGroupDn' value='OU=Membership,DC=example,DC=edu'/>"
                        + "<property name='childGroupKeyRegex' value='cn=(.*),OU=Membership'/>"
                        + "<property name='filter' value='(objectCategory=group)'/>"
                        + "<property name='groupsTreeRefreshIntervalSeconds' value='900'/>"
                        + "<property name='resolveMemberGroups' value='false'/>"
                        + "<property name='resolveDn' value=''/>"
                        + "<property name='attributesMapper'><bean"
                        + " class='org.apereo.portal.groups.smartldap.SimpleAttributesMapper'>"
                        + "<property name='keyAttributeName'>"
                        + "<value>distinguishedName</value></property>"
                        + "<property name='groupNameAttributeName'><value>cn</value></property>"
                        + "<property name='membershipAttributeName'>"
                        + "<value>member</value></property>"
                        + "</bean></property></bean></beans>";
        final Properties unused = new Properties();
        unused.setProperty("ldap.smartLdap.baseGroupDn", "ou=other");

        final SmartLdapGroupStore store =
                store(new ByteArrayResource(xml.getBytes(StandardCharsets.UTF_8)), unused);

        assertEquals("OU=Membership,DC=example,DC=edu", get(store, "baseGroupDn"));
        assertEquals("cn=(.*),OU=Membership", get(store, "childGroupKeyRegex"));
        assertEquals("MEMBER_OF", get(store, "personGroupsFrom").toString());
        assertEquals(500, get(store, "pageSize"));
    }

    private SmartLdapGroupStore store(Resource file, Properties properties) {
        context = new GenericXmlApplicationContext();
        context.getBeanFactory().registerSingleton("defaultLdapContext", defaultLdapContext);
        context.getBeanFactory()
                .registerSingleton("personAttributeDao", mock(PersonAttributeSource.class));
        final PropertySourcesPlaceholderConfigurer configurer =
                new PropertySourcesPlaceholderConfigurer();
        configurer.setProperties(properties);
        context.addBeanFactoryPostProcessor(configurer);
        context.load(file);
        context.refresh();
        return context.getBean(SmartLdapGroupStore.class);
    }

    private static Object get(Object target, String field) {
        return ReflectionTestUtils.getField(target, field);
    }

    private static String read(String resource) throws Exception {
        return IOUtils.toString(
                new ClassPathResource(resource).getInputStream(), StandardCharsets.ISO_8859_1);
    }
}
