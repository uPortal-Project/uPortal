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

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.apereo.portal.layout.dao.IStylesheetDescriptorDao;
import org.apereo.portal.layout.dao.IStylesheetUserPreferencesDao;
import org.apereo.portal.layout.om.IStylesheetDescriptor;
import org.apereo.portal.layout.om.IStylesheetUserPreferences;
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
 * A page asks for the preferences of its user again and again in one session, and between that for
 * attributes of layout nodes that have none.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalCacheRaceTestContext.xml")
public class StylesheetUserPreferencesQueryCacheTest extends BasePortalJpaDaoTest {

    private static final int USER = 13;
    private static final int PROFILE = 1;

    @Autowired private IStylesheetDescriptorDao descriptorDao;
    @Autowired private IStylesheetUserPreferencesDao preferencesDao;

    private IStylesheetDescriptor descriptor;

    @BeforeEach
    public void createPreferences() {
        executeInTransaction(
                () -> {
                    descriptor =
                            descriptorDao.createStylesheetDescriptor(
                                    "query-descriptor", "classpath:/query.xsl");
                    final IStylesheetUserPreferences preferences =
                            preferencesDao.createStylesheetUserPreferences(
                                    descriptor, USER, PROFILE);
                    preferences.setLayoutAttribute("n1", "width", "60%");
                    preferences.setLayoutAttribute("n2", "width", "40%");
                    preferencesDao.storeStylesheetUserPreferences(preferences);
                    return null;
                });
        evictCache();
    }

    @AfterEach
    public void evictCache() {
        CacheRace.evictAll(getEntityManager().getEntityManagerFactory());
    }

    private String width(String node) {
        return preferencesDao
                .getStylesheetUserPreferences(descriptor, USER, PROFILE)
                .getLayoutAttribute(node, "width");
    }

    @Test
    public void aNodeWithoutAttributesIsReadBetweenTwoQueries() {
        // The first request stores the result of the query
        for (int request = 0; request < 3; request++) {
            execute(
                    () -> {
                        assertEquals("60%", width("n1"));
                        assertEquals(null, width("no attributes"));
                        assertEquals("40%", width("n2"));
                        assertEquals(null, width("no attributes"));
                        assertEquals(
                                2,
                                preferencesDao
                                        .getStylesheetUserPreferences(descriptor, USER, PROFILE)
                                        .getAllLayoutAttributeNodeIds()
                                        .size());
                        return null;
                    });
        }
    }

    @Test
    public void aNodeIsAddedBetweenTwoQueriesOfATransaction() {
        assertEquals("60%", execute(() -> width("n1")));
        executeInTransaction(
                () -> {
                    preferencesDao
                            .getStylesheetUserPreferences(descriptor, USER, PROFILE)
                            .setLayoutAttribute("n3", "width", "20%");
                    assertEquals("20%", width("n3"));
                    return null;
                });
        assertEquals("20%", execute(() -> width("n3")), "the next request");
        assertEquals("40%", execute(() -> width("n2")), "the next request");
    }
}
