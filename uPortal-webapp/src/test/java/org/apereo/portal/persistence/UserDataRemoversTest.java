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
package org.apereo.portal.persistence;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import org.apereo.portal.IUserDataRemover;
import org.apereo.portal.dao.portletlist.IPortletListDao;
import org.apereo.portal.dao.portletlist.jpa.PortletList;
import org.apereo.portal.dao.portletlist.jpa.PortletListItem;
import org.apereo.portal.layout.profile.dao.IProfileSelectionDao;
import org.apereo.portal.portlet.dao.IMarketplaceRatingDao;
import org.apereo.portal.portlet.dao.IPortletDefinitionDao;
import org.apereo.portal.portlet.dao.IPortletTypeDao;
import org.apereo.portal.portlet.dao.jpa.PortletDefinitionImpl;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * What is stored in the portal's database under the name of a user, and isn't the user's layout.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalTestApplicationContext.xml")
public class UserDataRemoversTest extends BasePortalJpaDaoTest {

    @Autowired private List<IUserDataRemover> removers;
    @Autowired private IMarketplaceRatingDao ratings;
    @Autowired private IProfileSelectionDao profiles;
    @Autowired private IPortletListDao lists;
    @Autowired private IPortletDefinitionDao portletDefinitions;
    @Autowired private IPortletTypeDao portletTypes;

    private IPortletDefinition portlet;

    @BeforeEach
    public void setUp() {
        portlet =
                execute(
                        () ->
                                portletDefinitions.savePortletDefinition(
                                        new PortletDefinitionImpl(
                                                portletTypes.createPortletType("removers", "x"),
                                                "removers",
                                                "removers",
                                                "removers",
                                                "/removers",
                                                "removers",
                                                false)));
        for (final String user : List.of("amy", "bob")) {
            execute(
                    () -> {
                        ratings.createOrUpdateRating(4, user, "good", portlet);
                        profiles.createOrUpdateProfileSelection(user, "mobile");
                        final IPerson person = mock(IPerson.class);
                        when(person.getUserName()).thenReturn(user);
                        final PortletList list = new PortletList();
                        list.setName("favorites");
                        list.setOwnerUsername(user);
                        final PortletListItem item = new PortletListItem();
                        item.setEntityId("removers");
                        list.clearAndSetItems(List.of(item));
                        return lists.createPortletList(list, person);
                    });
        }
    }

    @AfterEach
    public void tearDown() {
        execute(
                () -> {
                    removers.forEach(remover -> remover.removeUserData("amy"));
                    removers.forEach(remover -> remover.removeUserData("bob"));
                    return null;
                });
        execute(
                () -> {
                    final IPortletDefinition saved =
                            portletDefinitions.getPortletDefinitionByFname("removers");
                    portletDefinitions.deletePortletDefinition(saved);
                    portletTypes.deletePortletType(portletTypes.getPortletType("removers"));
                    return null;
                });
    }

    @Test
    public void removeTheDataOfOneUser() {
        assertEquals(3, removers.size(), "ratings, the profile choice and portlet lists");
        // The caches have the rows of both users
        assertEquals(1, lists("amy"));
        assertEquals(1, lists("bob"));

        execute(
                () -> {
                    removers.forEach(remover -> remover.removeUserData("amy"));
                    return null;
                });

        execute(
                () -> {
                    assertNull(ratings.getRating("amy", portlet));
                    assertNotNull(ratings.getRating("bob", portlet));
                    assertNull(profiles.readProfileSelectionForUser("amy"));
                    assertNotNull(profiles.readProfileSelectionForUser("bob"));
                    return null;
                });
        assertEquals(0, lists("amy"));
        assertEquals(1, lists("bob"));
    }

    @Test
    public void doNothingForAUserWithoutData() {
        execute(
                () -> {
                    removers.forEach(remover -> remover.removeUserData("nobody"));
                    return null;
                });

        assertEquals(1, lists("amy"));
    }

    private int lists(String user) {
        return execute(() -> lists.getPortletLists(user).size());
    }
}
