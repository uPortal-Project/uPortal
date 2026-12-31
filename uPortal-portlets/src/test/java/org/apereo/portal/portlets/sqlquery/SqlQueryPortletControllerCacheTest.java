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
package org.apereo.portal.portlets.sqlquery;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import javax.portlet.PortletPreferences;
import javax.portlet.RenderRequest;
import javax.portlet.RenderResponse;
import org.apereo.portal.jpa.BasePortalJpaDao;
import org.apereo.portal.portlet.IPortletSpELService;
import org.apereo.portal.spring.web.portlet.ModelAndView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

/** The result cache of {@link SqlQueryPortletController}, named by a portlet preference. */
public class SqlQueryPortletControllerCacheTest {

    private static final String QUERY = "select 1 from up_user";

    private final ConcurrentMapCacheManager cacheManager =
            new ConcurrentMapCacheManager(SqlQueryPortletController.DEFAULT_CACHE_NAME);
    private final SqlQueryPortletController controller = new SqlQueryPortletController();
    private final PortletPreferences preferences = mock(PortletPreferences.class);
    private final RenderRequest request = mock(RenderRequest.class);

    @BeforeEach
    public void setUp() {
        final IPortletSpELService spel = mock(IPortletSpELService.class);
        when(spel.parseString(QUERY, request)).thenReturn(QUERY);
        controller.setPortletSpELService(spel);
        controller.setCacheManager(cacheManager);
        when(request.getPreferences()).thenReturn(preferences);
        when(preferences.getValue(eq(SqlQueryPortletController.SQL_QUERY_PARAM_NAME), any()))
                .thenReturn(QUERY);
        when(preferences.getValue(
                        eq(SqlQueryPortletController.DATASOURCE_BEAN_NAME_PARAM_NAME), anyString()))
                .thenReturn(BasePortalJpaDao.PERSISTENCE_UNIT_NAME);
        when(preferences.getValue(eq(SqlQueryPortletController.VIEW_PARAM_NAME), anyString()))
                .thenReturn("jsp/SqlQuery/results");
    }

    @Test
    public void cachedResultsAreReturnedWithoutQuerying() throws Exception {
        when(preferences.getValue(eq(SqlQueryPortletController.PREF_CACHE_NAME), anyString()))
                .thenReturn(SqlQueryPortletController.DEFAULT_CACHE_NAME);
        final List<Map<String, Object>> results =
                Collections.singletonList(Collections.singletonMap("one", 1));
        cacheManager
                .getCache(SqlQueryPortletController.DEFAULT_CACHE_NAME)
                .put(BasePortalJpaDao.PERSISTENCE_UNIT_NAME + "-" + QUERY, results);

        // The controller has no ApplicationContext, so a database lookup would fail
        final ModelAndView view =
                controller.handleRenderRequest(request, mock(RenderResponse.class));

        assertSame(results, view.getModel().get("results"));
    }

    @Test
    public void unknownCacheNameFails() throws Exception {
        when(preferences.getValue(eq(SqlQueryPortletController.PREF_CACHE_NAME), anyString()))
                .thenReturn("no.such.cache");
        try {
            controller.handleRenderRequest(request, mock(RenderResponse.class));
            fail("Expected an exception for the unknown cache");
        } catch (RuntimeException expected) {
            assertSame(RuntimeException.class, expected.getClass());
        }
    }
}
