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
package org.apereo.portal.portlet.marketplace;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.google.common.collect.ImmutableSet;
import java.util.Collections;
import java.util.concurrent.Future;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.registry.IPortletCategoryRegistry;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.rest.layout.MarketplaceEntry;
import org.apereo.portal.security.IPerson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.scheduling.annotation.AsyncResult;

/** The caches of {@link MarketplaceService}, reached through Spring's cache API. */
public class MarketplaceServiceCacheTest {

    private static final String PREFIX =
            "org.apereo.portal.portlet.marketplace.MarketplaceService.";

    private CacheManager cacheManager;
    private MarketplaceService service;
    private IPortletDefinitionRegistry portletDefinitionRegistry;

    @BeforeEach
    public void setUp() {
        cacheManager =
                new ConcurrentMapCacheManager(
                        PREFIX + "marketplacePortletDefinitionCache",
                        PREFIX + "marketplaceUserPortletDefinitionCache",
                        PREFIX + "marketplaceCategoryCache");
        portletDefinitionRegistry = mock(IPortletDefinitionRegistry.class);
        service = new MarketplaceService();
        service.setCacheManager(cacheManager);
        service.setPortletDefinitionRegistry(portletDefinitionRegistry);
        service.setPortletCategoryRegistry(mock(IPortletCategoryRegistry.class));
    }

    @Test
    public void marketplaceDefinitionIsCreatedOncePerFname() {
        final IPortletDefinition definition = mock(IPortletDefinition.class);
        when(definition.getFName()).thenReturn("weather");

        final MarketplacePortletDefinition first =
                service.getOrCreateMarketplacePortletDefinition(definition);
        final MarketplacePortletDefinition second =
                service.getOrCreateMarketplacePortletDefinition(definition);

        assertSame(first, second);
        assertSame(
                first,
                cacheManager
                        .getCache(PREFIX + "marketplacePortletDefinitionCache")
                        .get("weather")
                        .get());
    }

    @Test
    public void cachedEntriesOfAUserAreReturnedWithoutLoading() {
        final IPerson user = mock(IPerson.class);
        when(user.getUserName()).thenReturn("student");
        final ImmutableSet<MarketplaceEntry> entries = ImmutableSet.of();
        final Future<ImmutableSet<MarketplaceEntry>> future = new AsyncResult<>(entries);
        cacheManager
                .getCache(PREFIX + "marketplaceUserPortletDefinitionCache")
                .put("student", future);

        assertSame(entries, service.browseableMarketplaceEntriesFor(user, Collections.emptySet()));
        verifyNoInteractions(portletDefinitionRegistry);
    }

    @Test
    public void missingCacheFailsFast() {
        assertThrows(
                IllegalStateException.class,
                () ->
                        new MarketplaceService()
                                .setCacheManager(
                                        new ConcurrentMapCacheManager(
                                                PREFIX + "marketplacePortletDefinitionCache",
                                                PREFIX + "marketplaceUserPortletDefinitionCache")));
    }
}
