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
package org.apereo.portal.layout.dlm;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.Locale;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.utils.IFragmentDefinitionUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** The fragment node cache of {@link RDBMDistributedLayoutStore}. */
public class RDBMDistributedLayoutStoreFragmentNodeInfoTest {

    private static final String CACHE_NAME =
            "org.apereo.portal.layout.dlm.RDBMDistributedLayoutStore.fragmentNodeInfoCache";

    private RDBMDistributedLayoutStore store;
    private IFragmentDefinitionUtils fragmentUtils;
    private FragmentDefinition fragment;
    private CacheManager cacheManager;

    @BeforeEach
    public void setUp() throws Exception {
        final Document layout =
                DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
        final Element root = layout.createElement("layout");
        layout.appendChild(root);
        final Element channel = layout.createElement(Constants.ELM_CHANNEL);
        channel.setAttribute("ID", "u12l1n3");
        channel.setIdAttribute("ID", true);
        root.appendChild(channel);
        final UserView userView = new UserView(12);
        userView.setLayout(layout);

        fragment = mock(FragmentDefinition.class);
        when(fragment.getName()).thenReturn("Welcome");
        fragmentUtils = mock(IFragmentDefinitionUtils.class);
        when(fragmentUtils.getFragmentDefinitions())
                .thenReturn(Collections.singletonList(fragment));
        when(fragmentUtils.getUserView(fragment, Locale.US)).thenReturn(userView);
        final LocaleManagerFactory localeManagerFactory = mock(LocaleManagerFactory.class);
        when(localeManagerFactory.getPortalLocales())
                .thenReturn(Collections.singletonList(Locale.US));

        cacheManager = new ConcurrentMapCacheManager(CACHE_NAME);
        store = new RDBMDistributedLayoutStore();
        store.setFragmentDefinitionUtils(fragmentUtils);
        store.setLocaleManagerFactory(localeManagerFactory);
        store.setCacheManager(cacheManager);
    }

    @Test
    public void nodeInfoIsReadFromTheFragmentOnceAndThenCached() {
        final FragmentNodeInfo first = store.getFragmentNodeInfo("u12l1n3");
        final FragmentNodeInfo second = store.getFragmentNodeInfo("u12l1n3");

        assertEquals(FragmentChannelInfo.class, first.getClass());
        assertSame(first, second);
        verify(fragmentUtils, times(1)).getUserView(fragment, Locale.US);
        assertSame(first, cacheManager.getCache(CACHE_NAME).get("u12l1n3").get());
    }

    @Test
    public void unknownNodeIsNotCached() {
        assertNull(store.getFragmentNodeInfo("u12l1n99"));
        assertNull(store.getFragmentNodeInfo("u12l1n99"));

        verify(fragmentUtils, times(2)).getUserView(fragment, Locale.US);
        assertNull(cacheManager.getCache(CACHE_NAME).get("u12l1n99"));
    }

    @Test
    public void missingCacheFailsFast() {
        assertThrows(
                IllegalStateException.class,
                () ->
                        new RDBMDistributedLayoutStore()
                                .setCacheManager(new ConcurrentMapCacheManager("other")));
    }
}
