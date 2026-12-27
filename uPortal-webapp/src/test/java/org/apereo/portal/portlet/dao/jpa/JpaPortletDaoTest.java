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
package org.apereo.portal.portlet.dao.jpa;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import org.apereo.portal.EntityIdentifier;
import org.apereo.portal.concurrency.CallableWithoutResult;
import org.apereo.portal.groups.IGroupConstants.SearchMethod;
import org.apereo.portal.groups.local.searchers.PortletDefinitionSearcher;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.dao.IPortletEntityDao;
import org.apereo.portal.portlet.dao.IPortletTypeDao;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletDefinitionId;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletEntityId;
import org.apereo.portal.portlet.om.IPortletPreference;
import org.apereo.portal.portlet.om.IPortletType;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;

@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(locations = "classpath:jpaPortalTestApplicationContext.xml")
public class JpaPortletDaoTest extends BasePortalJpaDaoTest {
    @Autowired private IPortletTypeDao jpaChannelTypeDao;
    @Autowired private IPortletDefinitionDao jpaPortletDefinitionDao;
    @Autowired private IPortletEntityDao jpaPortletEntityDao;

    @Before
    public void onSetUp() throws Exception {
        this.execute(
                new Callable<Object>() {
                    @Override
                    public Object call() throws Exception {
                        for (final IPortletDefinition portletDefinition :
                                jpaPortletDefinitionDao.getPortletDefinitions()) {
                            jpaPortletDefinitionDao.deletePortletDefinition(portletDefinition);
                        }

                        for (final IPortletType portletType : jpaChannelTypeDao.getPortletTypes()) {
                            jpaChannelTypeDao.deletePortletType(portletType);
                        }

                        return null;
                    }
                });
    }

    /** On PostgreSQL these reads used to open a transaction, and so took a connection each */
    @Test
    public void testReadsOpenNoTransaction() throws Exception {
        final Statistics statistics =
                getEntityManager()
                        .getEntityManagerFactory()
                        .unwrap(SessionFactory.class)
                        .getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            execute(
                    () -> {
                        final IPortletDefinitionId id = PortletDefinitionIdImpl.create(1);
                        jpaPortletDefinitionDao.getPortletDefinition(id);
                        jpaPortletDefinitionDao.getPortletDefinition("1");
                        jpaPortletDefinitionDao.getPortletDefinitionByFname("fname");
                        jpaPortletDefinitionDao.getPortletDefinitionByName("name");
                        jpaPortletDefinitionDao.searchForPortlets(
                                "name", IPortletDefinitionDao.SearchMatch.CONTAINS);
                        jpaPortletDefinitionDao.getPortletDefinitions();
                        jpaPortletEntityDao.getPortletEntity(new PortletEntityIdImpl(1));
                        jpaPortletEntityDao.getPortletEntity("chanSub1", 1);
                        jpaPortletEntityDao.getPortletEntities(id);
                        jpaPortletEntityDao.getPortletEntitiesForUser(1);
                        return null;
                    });
            assertEquals(0, statistics.getTransactionCount());
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test
    public void testNoopOperations() throws Exception {
        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final IPortletDefinitionId portletDefinitionId =
                                PortletDefinitionIdImpl.create(1);
                        final IPortletDefinition nullPortDef1 =
                                jpaPortletDefinitionDao.getPortletDefinition(portletDefinitionId);
                        assertNull(nullPortDef1);

                        final IPortletEntity nullPortEnt1 =
                                jpaPortletEntityDao.getPortletEntity("chanSub1", 1);
                        assertNull(nullPortEnt1);

                        final Set<IPortletEntity> portEnts =
                                jpaPortletEntityDao.getPortletEntities(
                                        PortletDefinitionIdImpl.create(1));
                        assertEquals(Collections.emptySet(), portEnts);
                    }
                });
    }

    @Test
    public void testAllDefinitionDaoMethods() throws Exception {
        final IPortletDefinitionId portletDefinitionId =
                execute(
                        new Callable<IPortletDefinitionId>() {
                            @Override
                            public IPortletDefinitionId call() {
                                final IPortletType channelType =
                                        jpaChannelTypeDao.createPortletType("BaseType", "foobar");

                                // Create a definition
                                final IPortletDefinition chanDef1 =
                                        new PortletDefinitionImpl(
                                                channelType,
                                                "fname1",
                                                "Test Portlet 1",
                                                "Test Portlet 1 Title",
                                                "/context1",
                                                "portletName1",
                                                false);
                                jpaPortletDefinitionDao.savePortletDefinition(chanDef1);

                                // Try all of the retrieval options
                                final IPortletDefinition portDef1a =
                                        jpaPortletDefinitionDao.getPortletDefinition(
                                                chanDef1.getPortletDefinitionId());
                                jpaPortletDefinitionDao.savePortletDefinition(chanDef1);
                                assertEquals(chanDef1, portDef1a);

                                // Create a second definition with the same app/portlet
                                final IPortletDefinition chanDef2 =
                                        new PortletDefinitionImpl(
                                                channelType,
                                                "fname2",
                                                "Test Portlet 2",
                                                "Test Portlet 2 Title",
                                                "/uPortal",
                                                "portletName2",
                                                true);
                                jpaPortletDefinitionDao.savePortletDefinition(chanDef2);
                                return chanDef2.getPortletDefinitionId();
                            }
                        });

        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final IPortletDefinition chanDef2 =
                                jpaPortletDefinitionDao.getPortletDefinitionByFname("fname2");

                        // Add some preferences
                        final List<IPortletPreference> prefsList2 =
                                chanDef2.getPortletPreferences();
                        prefsList2.add(
                                new PortletPreferenceImpl("prefName1", false, "val1", "val2"));
                        prefsList2.add(
                                new PortletPreferenceImpl("prefName2", true, "val3", "val4"));

                        jpaPortletDefinitionDao.savePortletDefinition(chanDef2);
                    }
                });

        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {
                        final IPortletDefinition chanDef2 =
                                jpaPortletDefinitionDao.getPortletDefinitionByFname("fname2");

                        // verify preferences
                        final List<IPortletPreference> prefsList2 =
                                chanDef2.getPortletPreferences();
                        assertEquals(2, prefsList2.size());
                    }
                });

        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {

                        // Check prefs, remove one and another
                        final IPortletDefinition portDef3 =
                                jpaPortletDefinitionDao.getPortletDefinitionByName(
                                        "Test Portlet 2");
                        final List<IPortletPreference> prefsList3 =
                                portDef3.getPortletPreferences();

                        final List<IPortletPreference> expectedPrefsList3 =
                                new ArrayList<IPortletPreference>();
                        expectedPrefsList3.add(
                                new PortletPreferenceImpl("prefName1", false, "val1", "val2"));
                        expectedPrefsList3.add(
                                new PortletPreferenceImpl("prefName2", true, "val3", "val4"));

                        assertEquals(expectedPrefsList3, prefsList3);

                        prefsList3.remove(1);
                        prefsList3.add(
                                new PortletPreferenceImpl("prefName3", false, "val5", "val6"));

                        jpaPortletDefinitionDao.savePortletDefinition(portDef3);
                    }
                });

        execute(
                new CallableWithoutResult() {
                    @Override
                    protected void callWithoutResult() {

                        // Check prefs
                        final IPortletDefinition portDef4 =
                                jpaPortletDefinitionDao.getPortletDefinition(portletDefinitionId);
                        final List<IPortletPreference> prefsList4 =
                                portDef4.getPortletPreferences();

                        final List<IPortletPreference> expectedPrefsList4 =
                                new ArrayList<IPortletPreference>();
                        expectedPrefsList4.add(
                                new PortletPreferenceImpl("prefName1", false, "val1", "val2"));
                        expectedPrefsList4.add(
                                new PortletPreferenceImpl("prefName3", false, "val5", "val6"));

                        assertEquals(expectedPrefsList4, prefsList4);
                    }
                });
    }

    /** A portlet may set a preference to null and then to a value before it stores them. */
    @Test
    public void preferenceSetToNullFirstKeepsItsValues() throws Exception {
        final String[] values = {"abc", "", null, "d"};
        execute(
                () -> {
                    final IPortletDefinition definition =
                            new PortletDefinitionImpl(
                                    jpaChannelTypeDao.createPortletType("BaseType", "foobar"),
                                    "fname1",
                                    "Test Portlet 1",
                                    "Test Portlet 1 Title",
                                    "/context1",
                                    "portletName1",
                                    false);
                    final IPortletPreference preference =
                            new PortletPreferenceImpl("prefName1", false, (String[]) null);
                    preference.setValues(values);
                    definition.getPortletPreferences().add(preference);
                    return jpaPortletDefinitionDao.savePortletDefinition(definition);
                });

        final String[] stored =
                execute(
                        () ->
                                jpaPortletDefinitionDao
                                        .getPortletDefinitionByFname("fname1")
                                        .getPortletPreferences()
                                        .get(0)
                                        .getValues());
        assertArrayEquals(values, stored);
    }

    /**
     * Oracle's driver sends a long string in chunks of 32,768 characters. A character outside the
     * basic plane is two of them, and must not break when it lies across the end of a chunk.
     */
    @Test
    public void aLongPreferenceKeepsEveryCharacter() throws Exception {
        final String even = "\ud83c\udf93".repeat(40_000);
        final Set<String> texts = Set.of(even, "x" + even);
        execute(
                () -> {
                    final IPortletDefinition definition =
                            new PortletDefinitionImpl(
                                    jpaChannelTypeDao.createPortletType("BaseType", "foobar"),
                                    "fname1",
                                    "Test Portlet 1",
                                    "Test Portlet 1 Title",
                                    "/context1",
                                    "portletName1",
                                    false);
                    for (final String text : texts) {
                        definition
                                .getPortletPreferences()
                                .add(new PortletPreferenceImpl(text, false, text));
                    }
                    return jpaPortletDefinitionDao.savePortletDefinition(definition);
                });
        execute(
                () -> {
                    final Set<String> names = new HashSet<>();
                    final Set<String> values = new HashSet<>();
                    for (final IPortletPreference preference :
                            jpaPortletDefinitionDao
                                    .getPortletDefinitionByFname("fname1")
                                    .getPortletPreferences()) {
                        names.add(preference.getName());
                        values.add(preference.getValues()[0]);
                    }
                    assertTrue("A name changed", texts.equals(names));
                    assertTrue("A value changed", texts.equals(values));
                    return null;
                });
    }

    /**
     * The partial searches of the groups {@link PortletDefinitionSearcher} ignore case, honour
     * starts-with and ends-with, and treat {@code %}, {@code _} and the escape character {@code !}
     * in the term as literal characters (MOD-I142). The exact search stays case-sensitive.
     */
    @Test
    public void searchMatchesTheTermLiterallyAndIgnoresCase() throws Exception {
        execute(
                () -> {
                    final IPortletType type = jpaChannelTypeDao.createPortletType("Type", "x");
                    final String[][] definitions = {
                        // fname, name, title
                        {"calendar", "Campus Calendar", "Calendar"},
                        {"weather", "Weather", "Campus Weather"},
                        {"percent", "100%_Done", "Wildcards 100%_Done"},
                        {"lookalike", "100xyDone", "100xyDone"},
                        {"bang", "Bang!Portlet", "Bang!Portlet"},
                    };
                    for (final String[] d : definitions) {
                        jpaPortletDefinitionDao.savePortletDefinition(
                                new PortletDefinitionImpl(
                                        type, d[0], d[1], d[2], "/" + d[0], d[0], false));
                    }
                    return null;
                });
        final IPortletDefinitionRegistry registry =
                mock(
                        IPortletDefinitionRegistry.class,
                        invocation ->
                                IPortletDefinitionDao.class
                                        .getMethod(
                                                invocation.getMethod().getName(),
                                                invocation.getMethod().getParameterTypes())
                                        .invoke(
                                                jpaPortletDefinitionDao,
                                                invocation.getArguments()));
        final PortletDefinitionSearcher searcher = new PortletDefinitionSearcher();
        searcher.setPortletDefinitionRegistry(registry);
        final Object[][] cases = {
            // method, term, the fnames found
            {SearchMethod.CONTAINS, "cal", "calendar"},
            {SearchMethod.CONTAINS, "cAMPUS", "calendar weather"},
            {SearchMethod.STARTS_WITH, "campus", "calendar weather"},
            {SearchMethod.STARTS_WITH, "cal", "calendar"},
            {SearchMethod.STARTS_WITH, "Weather", "weather"},
            {SearchMethod.ENDS_WITH, "CALENDAR", "calendar"},
            {SearchMethod.ENDS_WITH, "campus", ""},
            {SearchMethod.CONTAINS, "%", "percent"},
            {SearchMethod.CONTAINS, "_", "percent"},
            {SearchMethod.CONTAINS, "100%_", "percent"},
            {SearchMethod.CONTAINS, "100", "lookalike percent"},
            {SearchMethod.STARTS_WITH, "%", ""},
            {SearchMethod.ENDS_WITH, "%_done", "percent"},
            {SearchMethod.CONTAINS, "!", "bang"},
            {SearchMethod.CONTAINS, "g!p", "bang"},
            {SearchMethod.CONTAINS, "!!", ""},
            {SearchMethod.STARTS_WITH, "!", ""},
            {SearchMethod.DISCRETE, "Calendar", "calendar"},
            {SearchMethod.DISCRETE, "calendar", ""},
            // The _CI methods, which the entity selector uses (MOD-I203)
            {SearchMethod.DISCRETE_CI, "calendar", "calendar"},
            {SearchMethod.DISCRETE_CI, "CAMPUS WEATHER", "weather"},
            {SearchMethod.DISCRETE_CI, "calend", ""},
            {SearchMethod.CONTAINS_CI, "aMPU", "calendar weather"},
            {SearchMethod.STARTS_WITH_CI, "CAL", "calendar"},
            {SearchMethod.ENDS_WITH_CI, "%_done", "percent"},
        };
        for (final Object[] c : cases) {
            final List<String> found =
                    execute(
                            () -> {
                                final List<String> fnames = new ArrayList<>();
                                for (final EntityIdentifier id :
                                        searcher.searchForEntities(
                                                (String) c[1], (SearchMethod) c[0])) {
                                    fnames.add(
                                            jpaPortletDefinitionDao
                                                    .getPortletDefinition(id.getKey())
                                                    .getFName());
                                }
                                Collections.sort(fnames);
                                return fnames;
                            });
            assertEquals(c[0] + " \"" + c[1] + "\"", c[2], String.join(" ", found));
        }
    }

    @Test
    public void testAllEntityDaoMethods() throws Exception {
        final IPortletDefinitionId portletDefinitionId =
                execute(
                        new Callable<IPortletDefinitionId>() {
                            @Override
                            public IPortletDefinitionId call() throws Exception {

                                final IPortletType channelType =
                                        jpaChannelTypeDao.createPortletType("BaseType", "foobar");

                                // Create a definition
                                final IPortletDefinition chanDef1 =
                                        new PortletDefinitionImpl(
                                                channelType,
                                                "fname1",
                                                "Test Portlet 1",
                                                "Test Portlet 1 Title",
                                                "/context1",
                                                "portletName1",
                                                false);
                                jpaPortletDefinitionDao.savePortletDefinition(chanDef1);
                                return chanDef1.getPortletDefinitionId();
                            }
                        });

        final IPortletEntityId portletEntityId =
                execute(
                        new Callable<IPortletEntityId>() {
                            @Override
                            public IPortletEntityId call() throws Exception {
                                IPortletEntity portEnt1 =
                                        jpaPortletEntityDao.createPortletEntity(
                                                portletDefinitionId, "chanSub1", 1);

                                return portEnt1.getPortletEntityId();
                            }
                        });

        execute(
                new Callable<Object>() {
                    @Override
                    public Object call() throws Exception {
                        final IPortletEntity portEnt1a =
                                jpaPortletEntityDao.getPortletEntity(portletEntityId);
                        assertNotNull(portEnt1a);

                        final IPortletEntity portEnt1b =
                                jpaPortletEntityDao.getPortletEntity("chanSub1", 1);
                        assertEquals(portEnt1a, portEnt1b);

                        final IPortletEntity portEnt1c =
                                jpaPortletEntityDao.getPortletEntity("chanSub1", 1);
                        assertEquals(portEnt1b, portEnt1c);

                        final Set<IPortletEntity> portletEntities1 =
                                jpaPortletEntityDao.getPortletEntities(portletDefinitionId);
                        assertEquals(Collections.singleton(portEnt1a), portletEntities1);

                        final Set<IPortletEntity> portletEntitiesByUser =
                                jpaPortletEntityDao.getPortletEntitiesForUser(1);
                        assertEquals(Collections.singleton(portEnt1a), portletEntitiesByUser);

                        return null;
                    }
                });

        execute(
                new Callable<Object>() {
                    @Override
                    public Object call() throws Exception {
                        // Add entity and preferences
                        final IPortletDefinition portDef1 =
                                jpaPortletDefinitionDao.getPortletDefinition(portletDefinitionId);
                        portDef1.getPortletPreferences()
                                .add(new PortletPreferenceImpl("defpref1", false, "dpv1", "dpv2"));
                        jpaPortletDefinitionDao.savePortletDefinition(portDef1);

                        final IPortletEntity portEnt1 =
                                jpaPortletEntityDao.getPortletEntity(portletEntityId);
                        portEnt1.getPortletPreferences()
                                .add(new PortletPreferenceImpl("entpref1", false, "epv1", "epv2"));
                        //                portEnt1.setWindowState(WindowState.MINIMIZED);
                        jpaPortletEntityDao.updatePortletEntity(portEnt1);

                        return null;
                    }
                });

        execute(
                new Callable<Object>() {
                    @Override
                    public Object call() throws Exception {
                        // Delete whole tree
                        final IPortletDefinition portDef2 =
                                jpaPortletDefinitionDao.getPortletDefinition(portletDefinitionId);
                        jpaPortletDefinitionDao.deletePortletDefinition(portDef2);

                        return null;
                    }
                });

        execute(
                new Callable<Object>() {
                    @Override
                    public Object call() throws Exception {
                        // Verify it is gone
                        final Set<IPortletEntity> portletEntities2 =
                                jpaPortletEntityDao.getPortletEntities(portletDefinitionId);
                        assertEquals(Collections.emptySet(), portletEntities2);

                        return null;
                    }
                });
    }

    /** Another request, or another server, can delete the entity that this one still holds. */
    @Test
    public void deletingADeletedEntityDoesNothing() throws Exception {
        final IPortletEntity portletEntity =
                execute(
                        () -> {
                            final IPortletDefinition definition =
                                    jpaPortletDefinitionDao.savePortletDefinition(
                                            new PortletDefinitionImpl(
                                                    jpaChannelTypeDao.createPortletType(
                                                            "BaseType", "foobar"),
                                                    "fname1",
                                                    "Portlet 1",
                                                    "Portlet 1 Title",
                                                    "/context1",
                                                    "portlet1",
                                                    false));
                            return jpaPortletEntityDao.createPortletEntity(
                                    definition.getPortletDefinitionId(), "chan1", 1);
                        });
        execute(
                () -> {
                    jpaPortletEntityDao.deletePortletEntity(
                            jpaPortletEntityDao.getPortletEntity(
                                    portletEntity.getPortletEntityId()));
                    return null;
                });

        execute(
                () -> {
                    jpaPortletEntityDao.deletePortletEntity(portletEntity);
                    return null;
                });

        assertEquals(
                Collections.emptySet(),
                execute(() -> jpaPortletEntityDao.getPortletEntitiesForUser(1)));
    }

    public static class Util {
        public static <T> Set<T> unmodifiableSet(T... o) {
            return Collections.unmodifiableSet(new HashSet<T>(Arrays.asList(o)));
        }
    }
}
