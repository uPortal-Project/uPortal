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

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.dao.IPortletTypeDao;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/** The rows that the translations of a portlet have in UP_PORTLET_DEF_MDATA. */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalTestApplicationContext.xml")
public class PortletTranslationTest extends BasePortalJpaDaoTest {

    private static final String FNAME = "translated";

    @Autowired private IPortletTypeDao portletTypeDao;
    @Autowired private IPortletDefinitionDao portletDefinitionDao;

    @BeforeEach
    public void createDefinition() {
        execute(
                () ->
                        portletDefinitionDao.savePortletDefinition(
                                new PortletDefinitionImpl(
                                        portletTypeDao.createPortletType("CMS", "/cms.xml"),
                                        FNAME,
                                        "Name",
                                        "Title",
                                        "/SimpleContentPortlet",
                                        "cms",
                                        false)));
    }

    @Test
    public void storesNoRowWithoutATranslation() {
        change(
                portlet -> {
                    portlet.addLocalizedTitle("fr", null);
                    portlet.addLocalizedName("fr", "");
                });
        assertEquals(0, rows());

        change(portlet -> portlet.addLocalizedTitle("fr", "Titre"));
        assertEquals(1, rows());
        change(portlet -> portlet.addLocalizedTitle("fr", null));
        assertEquals(0, rows());
        change(portlet -> portlet.addLocalizedDescription("fr", "Texte"));
        assertEquals("Texte", read().getDescription("fr"));
        assertEquals("Title", read().getTitle("fr"));
    }

    /** Hibernate doesn't load such a row, so it would insert the row a second time. */
    @Test
    public void replacesARowThatHasNoText() {
        executeInTransaction(
                () ->
                        getEntityManager()
                                .createNativeQuery(
                                        "INSERT INTO UP_PORTLET_DEF_MDATA (PORTLET_ID, LOCALE)"
                                                + " SELECT PORTLET_DEF_ID, 'fr' FROM UP_PORTLET_DEF")
                                .executeUpdate());
        assertEquals("Title", read().getTitle("fr"));

        change(portlet -> portlet.addLocalizedTitle("fr", "Titre"));

        assertEquals("Titre", read().getTitle("fr"));
        assertEquals(1, rows());
    }

    /** Both have read the portlet before either of them changes it. */
    @Test
    public void keepsBothChangesOfTheSameMoment() throws Exception {
        final CountDownLatch read = new CountDownLatch(2);
        final CompletableFuture<Void> title =
                CompletableFuture.runAsync(
                        () -> changeAfter(read, p -> p.addLocalizedTitle("fr", "Titre")));
        final CompletableFuture<Void> name =
                CompletableFuture.runAsync(
                        () -> changeAfter(read, p -> p.addLocalizedName("fr", "Nom")));
        CompletableFuture.allOf(title, name).get(60, TimeUnit.SECONDS);

        assertEquals("Titre", read().getTitle("fr"));
        assertEquals("Nom", read().getName("fr"));
    }

    private void change(Consumer<IPortletDefinition> change) {
        changeAfter(new CountDownLatch(1), change);
    }

    private void changeAfter(CountDownLatch read, Consumer<IPortletDefinition> change) {
        execute(
                () -> {
                    final IPortletDefinition portlet =
                            portletDefinitionDao.getPortletDefinitionByFname(FNAME);
                    read.countDown();
                    read.await(30, TimeUnit.SECONDS);
                    portletDefinitionDao.changeTranslations(portlet, change);
                    return null;
                });
    }

    private IPortletDefinition read() {
        return execute(() -> portletDefinitionDao.getPortletDefinitionByFname(FNAME));
    }

    private int rows() {
        final List<?> rows =
                execute(
                        () ->
                                getEntityManager()
                                        .createNativeQuery(
                                                "SELECT LOCALE FROM UP_PORTLET_DEF_MDATA")
                                        .getResultList());
        return rows.size();
    }
}
