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
package org.apereo.portal.groups.filesystem;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.EntityTypes;
import org.apereo.portal.groups.ComponentGroupServiceDescriptor;
import org.apereo.portal.groups.CompositeServiceIdentifier;
import org.apereo.portal.groups.EntityImpl;
import org.apereo.portal.groups.IComponentGroupServiceFactory;
import org.apereo.portal.groups.IEntity;
import org.apereo.portal.groups.IEntityGroup;
import org.apereo.portal.groups.IGroupConstants.SearchMethod;
import org.apereo.portal.groups.IGroupMember;
import org.apereo.portal.groups.ReferenceIndividualGroupService;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.services.GroupService;
import org.apereo.portal.spring.locator.ApplicationContextLocator;
import org.apereo.portal.spring.locator.EntityTypesLocator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.support.GenericApplicationContext;
import org.w3c.dom.Element;

/**
 * Checks the file system group service the way a site would wire it: the component service is built
 * through the same factory and descriptor the shipped compositeGroupServices.xml names, with only
 * the groups root changed to a temporary directory. A wrong factory class name or attribute in that
 * commented block fails this test, because the descriptor is read from the block itself.
 *
 * <p>The service builds group and entity objects, which need the entity-type registry and a Spring
 * cache manager, so those are supplied. Member and entity lookups route through the static {@link
 * GroupService}, as they do at run time, so that facade is pointed back at this one service. The
 * store's file reading is covered on its own in {@code FileSystemGroupStoreTest}; this test is the
 * one check through the service layer.
 */
public class FileSystemGroupServiceTest {

    private static final String IPERSON_TYPE = IPerson.class.getName();
    private static final String SHIPPED_CONFIG = "/properties/groups/compositeGroupServices.xml";

    @TempDir public File tempFolder;

    private final List<MockedStatic<?>> statics = new ArrayList<>();
    private final GenericApplicationContext context = new GenericApplicationContext();

    private ReferenceIndividualGroupService service;
    private File typeDir;
    private String staffKey;
    private String facultyKey;

    @BeforeEach
    public void setUp() throws Exception {
        // A groups tree: staff (a file naming two people and the faculty group), faculty, and a
        // departments directory holding two child group files.
        File root = tempFolder;
        typeDir = new File(root, IPERSON_TYPE);
        assertTrue(typeDir.mkdirs());
        write(new File(typeDir, "staff"), "student", "admin", "group:" + relKey("faculty"));
        write(new File(typeDir, "faculty"), "teacher", "dean");
        File departments = new File(typeDir, "departments");
        assertTrue(departments.mkdirs());
        write(new File(departments, "science"), "curie");
        write(new File(departments, "humanities"), "austen");

        staffKey = relKey("staff");
        facultyKey = relKey("faculty");

        // The entity-type registry: any uPortal entity type resolves to an id.
        final EntityTypes types = mock(EntityTypes.class);
        when(types.getEntityIDFromType(any())).thenReturn(1);
        statically(EntityTypesLocator.class)
                .when(EntityTypesLocator::getEntityTypes)
                .thenReturn(types);

        // A Spring context whose cache manager hands out a cache for any name, so the group and
        // entity model objects can be built.
        context.getBeanFactory().registerSingleton("cacheManager", new ConcurrentMapCacheManager());
        context.refresh();
        statically(ApplicationContextLocator.class)
                .when(ApplicationContextLocator::getApplicationContext)
                .thenReturn(context);

        // Build the component service through the factory and descriptor the shipped config names.
        service = buildServiceFromShippedConfig(root.getAbsolutePath());

        // Member and entity resolution goes through the static GroupService at run time; point it
        // back at this one service, and build people as plain entities, as the real facade does.
        final MockedStatic<GroupService> groups = statically(GroupService.class);
        groups.when(() -> GroupService.findGroup(anyString()))
                .thenAnswer(call -> service.findGroup((String) call.getArgument(0)));
        groups.when(() -> GroupService.getEntity(anyString(), any()))
                .thenAnswer(call -> new EntityImpl(call.getArgument(0), call.getArgument(1)));
    }

    @AfterEach
    public void tearDown() {
        statics.forEach(MockedStatic::close);
        context.close();
    }

    private <T> MockedStatic<T> statically(Class<T> type) {
        final MockedStatic<T> mocked = mockStatic(type);
        statics.add(mocked);
        return mocked;
    }

    private void write(File file, String... lines) throws Exception {
        Files.write(file.toPath(), Arrays.asList(lines), UTF_8);
    }

    /**
     * The local key of a group file under the person type directory. On Windows, it has
     * backslashes.
     */
    private static String relKey(String name) {
        return (IPERSON_TYPE + "/" + name).replace('.', '$').replace('/', File.separatorChar);
    }

    /**
     * Reads the commented file system service block out of the shipped compositeGroupServices.xml
     * and builds the component service from it, changing only the groups root. A wrong class name
     * or attribute in that block makes this fail.
     */
    private ReferenceIndividualGroupService buildServiceFromShippedConfig(String groupsRoot)
            throws Exception {
        final String xml = readResource(SHIPPED_CONFIG);
        final int anchor = xml.indexOf("FileSystemGroupStoreFactory");
        assertTrue(anchor > 0, "shipped config has no file system service block");
        final int open = xml.lastIndexOf("<!--", anchor);
        final int close = xml.indexOf("-->", anchor);
        final String commented = xml.substring(open + "<!--".length(), close);
        final String serviceXml =
                commented.substring(
                        commented.indexOf("<service"),
                        commented.lastIndexOf("</service>") + "</service>".length());

        final Element element =
                DocumentBuilderFactory.newInstance()
                        .newDocumentBuilder()
                        .parse(new java.io.ByteArrayInputStream(serviceXml.getBytes(UTF_8)))
                        .getDocumentElement();

        final ComponentGroupServiceDescriptor descriptor = new ComponentGroupServiceDescriptor();
        descriptor.setName(child(element, "name"));
        descriptor.setServiceFactoryName(child(element, "service_factory"));
        descriptor.setEntityStoreFactoryName(child(element, "entity_store_factory"));
        descriptor.setGroupStoreFactoryName(child(element, "group_store_factory"));
        descriptor.setEntitySearcherFactoryName(child(element, "entity_searcher_factory"));
        descriptor.setInternallyManaged(Boolean.parseBoolean(child(element, "internally_managed")));
        descriptor.setCachingEnabled(Boolean.parseBoolean(child(element, "caching_enabled")));
        // The one value a site changes.
        descriptor.setAttribute("groupsRoot", groupsRoot);

        final IComponentGroupServiceFactory factory =
                Class.forName(descriptor.getServiceFactoryName())
                        .asSubclass(IComponentGroupServiceFactory.class)
                        .getDeclaredConstructor()
                        .newInstance();
        final ReferenceIndividualGroupService built =
                (ReferenceIndividualGroupService) factory.newGroupService(descriptor);
        // The composite assigns each component service its name at startup; do the same here so a
        // group found through the service can carry its service name.
        built.setServiceName(new CompositeServiceIdentifier(descriptor.getName()).getServiceName());
        return built;
    }

    private static String child(Element element, String tag) {
        return element.getElementsByTagName(tag).item(0).getTextContent().trim();
    }

    private String readResource(String path) throws Exception {
        try (InputStream in = getClass().getResourceAsStream(path)) {
            assertNotNull(in, "missing resource " + path);
            return new String(in.readAllBytes(), UTF_8);
        }
    }

    private static Set<String> keysOfGroups(Iterator<IEntityGroup> it) {
        final Set<String> keys = new HashSet<>();
        while (it.hasNext()) {
            keys.add(it.next().getLocalKey());
        }
        return keys;
    }

    private static Set<String> keysOfMembers(Iterator<IGroupMember> it) {
        final Set<String> keys = new HashSet<>();
        while (it.hasNext()) {
            keys.add(it.next().getKey());
        }
        return keys;
    }

    // Finding a group through the service returns it from the files, with the file name as its
    // name and the file path as its key.
    @Test
    public void findsAGroupThroughTheService() throws Exception {
        final IEntityGroup staff = service.findGroup(staffKey);
        assertNotNull(staff);
        assertEquals("staff", staff.getName());
        assertEquals(staffKey, staff.getLocalKey());
    }

    // Listing a group's member groups through the service returns the group named on its group:
    // line, resolved by way of the group service facade.
    @Test
    public void listsMemberGroupsThroughTheService() throws Exception {
        final IEntityGroup staff = service.findGroup(staffKey);
        final Set<String> memberGroups = keysOfGroups(service.findMemberGroups(staff));
        assertEquals(new HashSet<>(Arrays.asList(facultyKey)), memberGroups);
    }

    // Listing a group's member people through the service returns the person keys in the file.
    @Test
    public void listsMemberPeopleThroughTheService() throws Exception {
        final IEntityGroup staff = service.findGroup(staffKey);
        final Set<String> people = keysOfMembers(service.findMemberEntities(staff));
        assertEquals(new HashSet<>(Arrays.asList("student", "admin")), people);
    }

    // Searching through the service finds groups by the start of their name across the tree.
    @Test
    public void searchesThroughTheService() throws Exception {
        final EntityIdentifier[] ids =
                service.searchForGroups("s", SearchMethod.STARTS_WITH, IPerson.class);
        final Set<String> keys = new HashSet<>();
        for (EntityIdentifier id : ids) {
            keys.add(id.getKey());
        }
        assertEquals(new HashSet<>(Arrays.asList(staffKey, relKey("departments/science"))), keys);
    }

    // The parent groups of a person, through the service, include the group whose file lists them.
    @Test
    public void findsParentGroupsOfAPersonThroughTheService() throws Exception {
        final IEntity student = new EntityImpl("student", IPerson.class);
        final Set<String> parents = keysOfGroups(service.findParentGroups(student));
        assertTrue(parents.contains(staffKey), "staff should be a parent of student");
    }
}
