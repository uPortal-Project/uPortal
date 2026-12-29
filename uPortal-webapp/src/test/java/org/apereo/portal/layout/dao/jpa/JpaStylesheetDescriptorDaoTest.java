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
package org.apereo.portal.layout.dao.jpa;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import org.apereo.portal.IUserProfile;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.layout.om.IOutputPropertyDescriptor;
import org.apereo.portal.layout.om.IStylesheetData;
import org.apereo.portal.layout.om.IStylesheetData.Scope;
import org.apereo.portal.layout.om.IStylesheetDescriptor;
import org.apereo.portal.layout.om.IStylesheetUserPreferences;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.apereo.portal.utils.MapPopulator;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;

@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(locations = "classpath:jpaPortalTestApplicationContext.xml")
public class JpaStylesheetDescriptorDaoTest extends BasePortalJpaDaoTest {
    @Autowired private IStylesheetDescriptorDao stylesheetDescriptorDao;
    @Autowired private IStylesheetUserPreferencesDao stylesheetUserPreferencesDao;

    @Before
    public void onSetUp() throws Exception {
        this.execute(
                new Callable<Object>() {
                    @Override
                    public Object call() throws Exception {
                        for (final IStylesheetDescriptor stylesheetDescriptor :
                                stylesheetDescriptorDao.getStylesheetDescriptors()) {
                            stylesheetDescriptorDao.deleteStylesheetDescriptor(
                                    stylesheetDescriptor);
                        }

                        for (final IStylesheetUserPreferences stylesheetUserPreferences :
                                stylesheetUserPreferencesDao.getStylesheetUserPreferences()) {
                            stylesheetUserPreferencesDao.deleteStylesheetUserPreferences(
                                    stylesheetUserPreferences);
                        }

                        return null;
                    }
                });
    }

    @Test
    public void testStylesheetDescriptorDao() throws Exception {
        final String ssName1 =
                this.execute(
                        new Callable<String>() {
                            @Override
                            public String call() throws Exception {
                                final IStylesheetDescriptor stylesheetDescriptor =
                                        stylesheetDescriptorDao.createStylesheetDescriptor(
                                                "columns", "classpath:/layout/struct/columns.xsl");
                                assertNotSame(-1, stylesheetDescriptor.getId());

                                stylesheetDescriptorDao.updateStylesheetDescriptor(
                                        stylesheetDescriptor);

                                return stylesheetDescriptor.getName();
                            }
                        });

        final String ssName2 =
                this.execute(
                        new Callable<String>() {
                            @Override
                            public String call() throws Exception {
                                final IStylesheetDescriptor stylesheetDescriptor =
                                        stylesheetDescriptorDao.createStylesheetDescriptor(
                                                "lists", "classpath:/layout/struct/lists.xsl");

                                assertNotSame(-1, stylesheetDescriptor.getId());

                                return stylesheetDescriptor.getName();
                            }
                        });

        this.execute(
                new Callable<String>() {
                    @Override
                    public String call() throws Exception {
                        final IStylesheetDescriptor stylesheetDescriptor =
                                stylesheetDescriptorDao.getStylesheetDescriptorByName(ssName1);
                        assertNotNull(stylesheetDescriptor);

                        final Collection<IOutputPropertyDescriptor> outputPropertyDescriptors =
                                stylesheetDescriptor.getOutputPropertyDescriptors();
                        assertEquals(0, outputPropertyDescriptors.size());
                        IOutputPropertyDescriptor descriptor =
                                new OutputPropertyDescriptorImpl("propA", Scope.PERSISTENT);
                        stylesheetDescriptor.setOutputPropertyDescriptors(
                                Collections.singleton(descriptor));

                        stylesheetDescriptorDao.updateStylesheetDescriptor(stylesheetDescriptor);

                        return null;
                    }
                });

        this.execute(
                new Callable<String>() {
                    @Override
                    public String call() throws Exception {
                        final IStylesheetDescriptor stylesheetDescriptor =
                                stylesheetDescriptorDao.getStylesheetDescriptorByName(ssName2);
                        assertNotNull(stylesheetDescriptor);

                        final Collection<IOutputPropertyDescriptor> outputPropertyDescriptors =
                                stylesheetDescriptor.getOutputPropertyDescriptors();
                        assertEquals(0, outputPropertyDescriptors.size());
                        IOutputPropertyDescriptor descriptor =
                                new OutputPropertyDescriptorImpl("propA", Scope.SESSION);
                        stylesheetDescriptor.setOutputPropertyDescriptors(
                                Collections.singleton(descriptor));

                        stylesheetDescriptorDao.updateStylesheetDescriptor(stylesheetDescriptor);

                        return null;
                    }
                });

        this.execute(
                new Callable<String>() {
                    @Override
                    public String call() throws Exception {
                        final IStylesheetDescriptor stylesheetDescriptor =
                                stylesheetDescriptorDao.getStylesheetDescriptorByName(ssName1);
                        assertNotNull(stylesheetDescriptor);

                        final Collection<IOutputPropertyDescriptor> outputPropertyDescriptors =
                                stylesheetDescriptor.getOutputPropertyDescriptors();
                        assertEquals(1, outputPropertyDescriptors.size());
                        Set<IOutputPropertyDescriptor> set =
                                new HashSet<>(outputPropertyDescriptors);
                        set.add(new OutputPropertyDescriptorImpl("propA", Scope.REQUEST));
                        stylesheetDescriptor.setOutputPropertyDescriptors(set);

                        stylesheetDescriptorDao.updateStylesheetDescriptor(stylesheetDescriptor);

                        return null;
                    }
                });

        this.execute(
                new Callable<String>() {
                    @Override
                    public String call() throws Exception {
                        final IStylesheetDescriptor stylesheetDescriptor =
                                stylesheetDescriptorDao.getStylesheetDescriptorByName(ssName1);
                        assertNotNull(stylesheetDescriptor);

                        final Collection<IOutputPropertyDescriptor> outputPropertyDescriptors =
                                stylesheetDescriptor.getOutputPropertyDescriptors();
                        assertEquals(1, outputPropertyDescriptors.size());

                        return null;
                    }
                });
    }

    /** As a second import of the same file does. It used to store the default value there. */
    @Test
    public void anUpdateKeepsTheDescriptionsOfTheProperties() {
        this.execute(
                () -> {
                    stylesheetDescriptorDao.createStylesheetDescriptor(
                            "columns", "classpath:/layout/struct/columns.xsl");
                    return null;
                });

        for (final String version : new String[] {"first", "second"}) {
            this.execute(
                    () -> {
                        final IStylesheetDescriptor descriptor =
                                stylesheetDescriptorDao.getStylesheetDescriptorByName("columns");
                        descriptor.setOutputPropertyDescriptors(
                                Collections.singleton(
                                        described(
                                                new OutputPropertyDescriptorImpl(
                                                        "property", Scope.PERSISTENT),
                                                version)));
                        descriptor.setStylesheetParameterDescriptors(
                                Collections.singleton(
                                        described(
                                                new StylesheetParameterDescriptorImpl(
                                                        "parameter", Scope.PERSISTENT),
                                                version)));
                        descriptor.setLayoutAttributeDescriptors(
                                Collections.singleton(
                                        described(
                                                new LayoutAttributeDescriptorImpl(
                                                        "attribute", Scope.PERSISTENT),
                                                version)));
                        stylesheetDescriptorDao.updateStylesheetDescriptor(descriptor);
                        return null;
                    });

            this.execute(
                    () -> {
                        final IStylesheetDescriptor descriptor =
                                stylesheetDescriptorDao.getStylesheetDescriptorByName("columns");
                        assertDescribed(
                                version, descriptor.getOutputPropertyDescriptor("property"));
                        assertDescribed(
                                version, descriptor.getStylesheetParameterDescriptor("parameter"));
                        assertDescribed(
                                version, descriptor.getLayoutAttributeDescriptor("attribute"));
                        return null;
                    });
        }
    }

    private static <T extends IStylesheetData> T described(T data, String version) {
        data.setDefaultValue(version + " value");
        data.setDescription(version + " description");
        return data;
    }

    private static void assertDescribed(String version, IStylesheetData data) {
        assertEquals(version + " value", data.getDefaultValue());
        assertEquals(version + " description", data.getDescription());
    }

    @Test
    public void testStylesheetUserPreferencesDao() throws Exception {
        final long ssdId =
                this.execute(
                        new Callable<Long>() {
                            @Override
                            public Long call() throws Exception {
                                final IStylesheetDescriptor stylesheetDescriptor =
                                        stylesheetDescriptorDao.createStylesheetDescriptor(
                                                "columns", "classpath:/layout/struct/columns.xsl");

                                final long id = stylesheetDescriptor.getId();
                                assertNotSame(-1, id);

                                return id;
                            }
                        });

        final IPerson person = mock(IPerson.class);
        when(person.getID()).thenReturn(1);

        final IUserProfile userProfile = mock(IUserProfile.class);
        when(userProfile.getProfileId()).thenReturn(1);

        final long supId =
                this.execute(
                        new Callable<Long>() {
                            @Override
                            public Long call() throws Exception {
                                final IStylesheetDescriptor stylesheetDescriptor =
                                        stylesheetDescriptorDao.getStylesheetDescriptor(ssdId);

                                final IStylesheetUserPreferences stylesheetUserPreferences =
                                        stylesheetUserPreferencesDao
                                                .createStylesheetUserPreferences(
                                                        stylesheetDescriptor, person, userProfile);

                                assertNotNull(stylesheetUserPreferences);

                                stylesheetUserPreferences.setStylesheetParameter("activeTab", "1");
                                stylesheetUserPreferences.setLayoutAttribute(
                                        "u1l1n1", "deletable", "false");

                                stylesheetUserPreferencesDao.storeStylesheetUserPreferences(
                                        stylesheetUserPreferences);

                                return stylesheetUserPreferences.getId();
                            }
                        });

        this.execute(
                new Callable<Long>() {
                    @Override
                    public Long call() throws Exception {
                        final IStylesheetUserPreferences stylesheetUserPreferences =
                                stylesheetUserPreferencesDao.getStylesheetUserPreferences(supId);

                        assertNotNull(stylesheetUserPreferences);
                        assertEquals(
                                Collections.singletonMap("activeTab", "1"),
                                stylesheetUserPreferences
                                        .populateStylesheetParameters(
                                                new MapPopulator<String, String>())
                                        .getMap());
                        assertEquals(
                                Collections.singletonMap("deletable", "false"),
                                stylesheetUserPreferences
                                        .populateLayoutAttributes(
                                                "u1l1n1", new MapPopulator<String, String>())
                                        .getMap());

                        return null;
                    }
                });

        this.execute(
                new Callable<Long>() {
                    @Override
                    public Long call() throws Exception {
                        final IStylesheetDescriptor stylesheetDescriptor =
                                stylesheetDescriptorDao.getStylesheetDescriptor(ssdId);

                        final IStylesheetUserPreferences stylesheetUserPreferences =
                                stylesheetUserPreferencesDao.getStylesheetUserPreferences(
                                        stylesheetDescriptor, person, userProfile);

                        assertNotNull(stylesheetUserPreferences);
                        assertEquals(
                                Collections.singletonMap("activeTab", "1"),
                                stylesheetUserPreferences
                                        .populateStylesheetParameters(
                                                new MapPopulator<String, String>())
                                        .getMap());
                        assertEquals(
                                Collections.singletonMap("deletable", "false"),
                                stylesheetUserPreferences
                                        .populateLayoutAttributes(
                                                "u1l1n1", new MapPopulator<String, String>())
                                        .getMap());

                        stylesheetUserPreferencesDao.deleteStylesheetUserPreferences(
                                stylesheetUserPreferences);

                        return null;
                    }
                });
    }

    /**
     * Keys of the stylesheet parameter and layout attribute maps are stored with the "_" prefix of
     * NullSafeStringColumnConverter, like their values: Hibernate 4 stored them that way in every
     * existing uPortal database, and the portal looks them up by the unprefixed name (e.g. the
     * externalId that maps /f/welcome to the guest's welcome tab).
     */
    @Test
    public void testStoredMapKeysKeepNullSafePrefix() throws Exception {
        final IPerson person = mock(IPerson.class);
        when(person.getID()).thenReturn(1);
        final IUserProfile userProfile = mock(IUserProfile.class);
        when(userProfile.getProfileId()).thenReturn(1);

        final long supId =
                this.execute(
                        () -> {
                            final IStylesheetDescriptor stylesheetDescriptor =
                                    stylesheetDescriptorDao.createStylesheetDescriptor(
                                            "columns", "classpath:/layout/struct/columns.xsl");
                            final IStylesheetUserPreferences preferences =
                                    stylesheetUserPreferencesDao.createStylesheetUserPreferences(
                                            stylesheetDescriptor, person, userProfile);
                            preferences.setStylesheetParameter("activeTab", "1");
                            preferences.setLayoutAttribute("s1000", "externalId", "welcome");
                            stylesheetUserPreferencesDao.storeStylesheetUserPreferences(
                                    preferences);
                            return preferences.getId();
                        });

        this.execute(
                () -> {
                    assertStoredRow(
                            "SELECT PARAM_NAME, PARAM_VALUE FROM UP_SS_USER_PREF_PARAM",
                            "_activeTab",
                            "_1");
                    assertStoredRow(
                            "SELECT ATTR_NAME, ATTR_VALUE FROM UP_SS_USER_PREF_LAY_ATTR_VAL",
                            "_externalId",
                            "_welcome");
                    return null;
                });

        this.execute(
                () -> {
                    final IStylesheetUserPreferences preferences =
                            stylesheetUserPreferencesDao.getStylesheetUserPreferences(supId);
                    assertEquals("1", preferences.getStylesheetParameter("activeTab"));
                    assertEquals("welcome", preferences.getLayoutAttribute("s1000", "externalId"));
                    return null;
                });
    }

    /**
     * A layout attribute whose target element names Hibernate loads as empty, because the only row
     * holds NULL (Oracle stores '' as NULL; the INSERT leaves ELEMENT_NAME out), is deleted with
     * its rows: before MOD-I144 was fixed the rows stayed and the delete failed on the foreign key.
     */
    @Test
    public void testDeleteRemovesNullTargetElementNames() throws Exception {
        final long ssId =
                this.execute(
                        () -> {
                            final IStylesheetDescriptor stylesheetDescriptor =
                                    stylesheetDescriptorDao.createStylesheetDescriptor(
                                            "columns", "classpath:/layout/struct/columns.xsl");
                            final LayoutAttributeDescriptorImpl attribute =
                                    new LayoutAttributeDescriptorImpl("hidden", Scope.PERSISTENT);
                            attribute.setTargetElementNames(new HashSet<>());
                            stylesheetDescriptor.setLayoutAttributeDescriptors(
                                    Collections.singleton(attribute));
                            stylesheetDescriptorDao.updateStylesheetDescriptor(
                                    stylesheetDescriptor);
                            return stylesheetDescriptor.getId();
                        });

        this.executeInTransaction(
                () ->
                        getEntityManager()
                                .createNativeQuery(
                                        "INSERT INTO UP_SS_DESC_LAY_ATTR_ELMS (ATTR_ID) SELECT"
                                                + " SS_DESC_LAYOUT_ATTR_ID FROM UP_SS_DESC_LAY_ATTR")
                                .executeUpdate());

        this.execute(
                () -> {
                    final IStylesheetDescriptor stylesheetDescriptor =
                            stylesheetDescriptorDao.getStylesheetDescriptor(ssId);
                    assertEquals(
                            Collections.emptySet(),
                            stylesheetDescriptor
                                    .getLayoutAttributeDescriptor("hidden")
                                    .getTargetElementNames());
                    stylesheetDescriptorDao.deleteStylesheetDescriptor(stylesheetDescriptor);
                    return null;
                });

        this.execute(
                () -> {
                    assertNull(stylesheetDescriptorDao.getStylesheetDescriptor(ssId));
                    assertEquals(
                            0,
                            getEntityManager()
                                    .createNativeQuery("SELECT * FROM UP_SS_DESC_LAY_ATTR_ELMS")
                                    .getResultList()
                                    .size());
                    return null;
                });
    }

    private void assertStoredRow(String sql, String... expected) {
        final List<?> rows = getEntityManager().createNativeQuery(sql).getResultList();
        assertEquals(sql, 1, rows.size());
        assertArrayEquals(sql, expected, (Object[]) rows.get(0));
    }
}
