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
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.persistence.EntityManagerFactory;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import org.apereo.portal.portlet.dao.IPortletCookieDao;
import org.apereo.portal.portlet.om.IPortalCookie;
import org.apereo.portal.test.BasePortalJpaDaoTest;
import org.apereo.portal.test.CacheRace;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * The cookies of portlets can be read when the cache doesn't have them, as after a restart.
 * Hibernate puts them into the cache before it has read the portal cookie that they belong to.
 *
 * <p>A change of a cookie must also last if another request reads the cookies at the same time
 * (MOD-I918).
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:jpaPortalCacheRaceTestContext.xml")
public class PortalCookieCacheTest extends BasePortalJpaDaoTest {

    @Autowired private IPortletCookieDao portletCookieDao;

    @AfterEach
    public void evictCache() {
        CacheRace.evictAll(emf());
    }

    @Test
    public void portletCookiesAreReadFromTheDatabase() {
        final String value =
                execute(
                        () -> {
                            final IPortalCookie portalCookie =
                                    portletCookieDao.createPortalCookie(1000);
                            final Cookie cookie = new Cookie("name", "value");
                            cookie.setMaxAge(500);
                            portletCookieDao.addOrUpdatePortletCookie(portalCookie, cookie);
                            return portalCookie.getValue();
                        });
        CacheRace.evictAll(getEntityManager().getEntityManagerFactory());

        for (final String source : new String[] {"database", "cache"}) {
            final int cookies =
                    execute(
                            () ->
                                    portletCookieDao
                                            .getPortalCookie(value)
                                            .getPortletCookies()
                                            .size());
            assertEquals(1, cookies, "Portlet cookies from the " + source);
        }
    }

    /** One request of a user reads the cookies while a portlet changes one in another request. */
    @Test
    public void aCookieChangedDuringALoadHasItsNewValue() throws Exception {
        final String portalCookie = createCookies();
        CacheRace.race(
                emf(),
                PortletCookieImpl.class,
                () -> cookieValue(portalCookie),
                () -> setCookie(portalCookie, "changed"));

        // The first read can take the cookies from the database, the second takes the cached ones
        for (int read = 1; read <= 2; read++) {
            assertEquals("changed", cookieValue(portalCookie), "Read " + read);
        }
        setCookie(portalCookie, "changed again");
        assertEquals("changed again", cookieValue(portalCookie));
    }

    /** A request reads the portal cookie while another one extends it. */
    @Test
    public void aPortalCookieExtendedDuringALoadExpiresLater() throws Exception {
        final String portalCookie = createCookies();
        final Instant before = expiration(portalCookie);
        CacheRace.evictAll(emf());
        CacheRace.race(
                emf(),
                PortalCookieImpl.class,
                () -> expiration(portalCookie),
                () -> extend(portalCookie, 5000));

        for (int read = 1; read <= 2; read++) {
            assertTrue(expiration(portalCookie).isAfter(before.plusSeconds(3000)), "Read " + read);
        }
        extend(portalCookie, 9000);
        assertTrue(expiration(portalCookie).isAfter(before.plusSeconds(7000)));
    }

    private EntityManagerFactory emf() {
        return getEntityManager().getEntityManagerFactory();
    }

    private String createCookies() {
        final String portalCookie =
                execute(() -> portletCookieDao.createPortalCookie(1000).getValue());
        setCookie(portalCookie, "first");
        CacheRace.evictAll(emf());
        return portalCookie;
    }

    private void setCookie(String portalCookie, String value) {
        executeInTransaction(
                () -> {
                    final Cookie cookie = new Cookie("name", value);
                    cookie.setMaxAge(500);
                    return portletCookieDao.addOrUpdatePortletCookie(
                            portletCookieDao.getPortalCookie(portalCookie), cookie);
                });
    }

    private String cookieValue(String portalCookie) {
        return execute(
                () ->
                        portletCookieDao
                                .getPortalCookie(portalCookie)
                                .getPortletCookies()
                                .iterator()
                                .next()
                                .getValue());
    }

    private void extend(String portalCookie, int maxAge) {
        executeInTransaction(
                () ->
                        portletCookieDao.updatePortalCookieExpiration(
                                portletCookieDao.getPortalCookie(portalCookie), maxAge));
    }

    private Instant expiration(String portalCookie) {
        return execute(() -> portletCookieDao.getPortalCookie(portalCookie).getExpires());
    }
}
