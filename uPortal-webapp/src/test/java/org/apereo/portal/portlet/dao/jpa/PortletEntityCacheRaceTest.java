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
import static org.junit.jupiter.api.Assertions.assertNull;

import jakarta.persistence.EntityManagerFactory;
import javax.portlet.WindowState;
import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.om.IStylesheetDescriptor;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.dao.IPortletEntityDao;
import org.apereo.portal.portlet.dao.IPortletTypeDao;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.om.IPortletEntity;
import org.apereo.portal.portlet.om.IPortletEntityId;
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
 * A page loads a portlet of a user while another request of the user minimizes it. The cache must
 * not keep the version from before, or the next change of the portlet fails (MOD-I918).
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalCacheRaceTestContext.xml")
public class PortletEntityCacheRaceTest extends BasePortalJpaDaoTest {

    private static final int USER = 12;
    private static final String THEME = "race-theme";

    @Autowired private IPortletTypeDao portletTypeDao;
    @Autowired private IPortletDefinitionDao portletDefinitionDao;
    @Autowired private IPortletEntityDao portletEntityDao;
    @Autowired private IStylesheetDescriptorDao descriptorDao;

    private EntityManagerFactory emf;
    private IPortletEntityId portletId;

    @BeforeEach
    public void createPortlet() {
        emf = getEntityManager().getEntityManagerFactory();
        executeInTransaction(
                () -> {
                    descriptorDao.createStylesheetDescriptor(THEME, "classpath:/race.xsl");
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
                    return portletEntityDao.createPortletEntity(
                            definition.getPortletDefinitionId(), "n1", USER);
                });
        // An entity has its id object only after it was loaded
        portletId =
                execute(() -> portletEntityDao.getPortletEntity("n1", USER).getPortletEntityId());
        CacheRace.evictAll(emf);
    }

    @AfterEach
    public void evictCache() {
        CacheRace.evictAll(emf);
    }

    private IStylesheetDescriptor theme() {
        return descriptorDao.getStylesheetDescriptorByName(THEME);
    }

    private WindowState windowState() {
        return execute(() -> portletEntityDao.getPortletEntity(portletId).getWindowState(theme()));
    }

    private void setWindowState(WindowState state) {
        executeInTransaction(
                () -> {
                    final IPortletEntity portlet = portletEntityDao.getPortletEntity(portletId);
                    portlet.setWindowState(theme(), state);
                    portletEntityDao.updatePortletEntity(portlet);
                    return null;
                });
    }

    @Test
    public void theWindowStateCanChangeAgainAfterALoadDuringAChange() throws Exception {
        assertNull(
                CacheRace.race(
                        emf,
                        PortletEntityImpl.class,
                        this::windowState,
                        () -> setWindowState(WindowState.MINIMIZED)),
                "What the page saw, before the change");

        assertEquals(WindowState.MINIMIZED, windowState());
        setWindowState(WindowState.NORMAL);
        assertEquals(WindowState.NORMAL, windowState());
    }
}
