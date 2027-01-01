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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.dao.IPortletEntityDao;
import org.apereo.portal.portlet.dao.IPortletTypeDao;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletEntityId;
import org.apereo.portal.portlet.om.IPortletPreference;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.apereo.portal.test.CacheRace;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * The cached query for the portlets of a user must be complete when its session already holds one.
 *
 * <p>With the full query cache layout, Hibernate 6.6 stored rows without the preferences of that
 * portlet. Every later request of the user then failed with "Illegal null value for list index".
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalCacheRaceTestContext.xml")
public class PortletEntityQueryCacheTest extends BasePortalJpaDaoTest {

    private static final int USER = 12;

    @Autowired private IPortletTypeDao portletTypeDao;
    @Autowired private IPortletDefinitionDao portletDefinitionDao;
    @Autowired private IPortletEntityDao portletEntityDao;

    private IPortletEntityId firstPortlet;

    @BeforeEach
    public void createPortlets() {
        executeInTransaction(
                () -> {
                    final IPortletDefinition definition =
                            portletDefinitionDao.savePortletDefinition(
                                    new PortletDefinitionImpl(
                                            portletTypeDao.createPortletType("type", "cpd"),
                                            "fname",
                                            "name",
                                            "title",
                                            "/context",
                                            "portlet",
                                            false));
                    createPortlet(definition, "n1");
                    return createPortlet(definition, "n2");
                });
        // An entity has its id object only after it was loaded
        firstPortlet =
                execute(() -> portletEntityDao.getPortletEntity("n1", USER).getPortletEntityId());
        evictCache();
    }

    @AfterEach
    public void evictCache() {
        CacheRace.evictAll(getEntityManager().getEntityManagerFactory());
    }

    private IPortletEntity createPortlet(IPortletDefinition definition, String node) {
        final IPortletEntity portlet =
                portletEntityDao.createPortletEntity(
                        definition.getPortletDefinitionId(), node, USER);
        portlet.setPortletPreferences(
                new ArrayList<>(
                        Arrays.asList(
                                new PortletPreferenceImpl("feeds", false, "1", "2"),
                                new PortletPreferenceImpl("size", false, "big"))));
        portletEntityDao.updatePortletEntity(portlet);
        return portlet;
    }

    /** The preferences of each portlet of the user, by layout node. */
    private Map<String, String> preferencesOfUser() {
        final Map<String, String> preferences = new TreeMap<>();
        for (final IPortletEntity portlet : portletEntityDao.getPortletEntitiesForUser(USER)) {
            final StringBuilder text = new StringBuilder();
            for (final IPortletPreference preference : portlet.getPortletPreferences()) {
                text.append(preference.getName()).append(Arrays.toString(preference.getValues()));
            }
            preferences.put(portlet.getLayoutNodeId(), text.toString());
        }
        return preferences;
    }

    @Test
    public void aPortletIsReadByIdBeforeTheOthersOfItsUser() {
        final Map<String, String> expected = new TreeMap<>();
        expected.put("n1", "feeds[1, 2]size[big]");
        expected.put("n2", "feeds[1, 2]size[big]");

        execute(
                () -> {
                    assertEquals(
                            "n1",
                            portletEntityDao.getPortletEntity(firstPortlet).getLayoutNodeId());
                    assertEquals(expected, preferencesOfUser());
                    return null;
                });

        assertEquals(expected, execute(this::preferencesOfUser), "the next request");
    }
}
