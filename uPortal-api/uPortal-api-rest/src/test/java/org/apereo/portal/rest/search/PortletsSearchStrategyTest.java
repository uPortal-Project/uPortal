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
package org.apereo.portal.rest.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;
import org.apereo.portal.index.PortalSearchIndexer;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlets.search.PortletRegistryUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

/** Searches an index on disk that {@link PortalSearchIndexer} wrote. */
public class PortletsSearchStrategyTest {

    @TempDir public File folder;

    private final IPortletDefinitionRegistry registry = mock(IPortletDefinitionRegistry.class);

    private final List<IPortletDefinition> portlets = new ArrayList<>();

    private final PortletsSearchStrategy strategy = new PortletsSearchStrategy();

    private Directory directory;

    @BeforeEach
    public void setUp() throws Exception {
        directory = FSDirectory.open(folder.toPath());
        when(registry.getAllPortletDefinitions()).thenReturn(portlets);

        final PortletRegistryUtil util = mock(PortletRegistryUtil.class);
        // Needs the portlet, as the real one does
        when(util.buildPortletUrl(any(), any()))
                .thenAnswer(call -> "/p/" + call.<IPortletDefinition>getArgument(1).getFName());

        strategy.setDisplayFavoriteFlag(false);
        ReflectionTestUtils.setField(strategy, "directory", directory);
        ReflectionTestUtils.setField(strategy, "portletDefinitionRegistry", registry);
        ReflectionTestUtils.setField(strategy, "portletRegistryUtil", util);
    }

    @AfterEach
    public void tearDown() throws Exception {
        directory.close();
    }

    @Test
    public void searchesInParallelEachGetTheirOwnResult() throws Exception {
        final int threads = 8;
        for (int i = 0; i < threads; i++) {
            publish("portlet" + i, "word" + i, null);
        }
        index();

        final ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            final CountDownLatch start = new CountDownLatch(1);
            final List<Future<Void>> searches = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                final int number = i;
                searches.add(
                        executor.submit(
                                () -> {
                                    start.await();
                                    for (int round = 0; round < 500; round++) {
                                        assertEquals(
                                                List.of("portlet" + number),
                                                search("word" + number));
                                    }
                                    return null;
                                }));
            }
            start.countDown();
            for (Future<Void> search : searches) {
                search.get();
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    public void findsTheWordsOfAQueryThatDoesNotParse() {
        publish("network", "TCP/IP settings", null);
        publish("menu", "Campus lunch menu", null);
        index();

        for (String query : List.of("TCP/IP", "tcp/ip ", "/tcp", "settings (tcp", "NOT) tcp/")) {
            assertEquals(List.of("network"), search(query), query);
        }
        for (String query : List.of("\"campus lunch", "lunch\"", "*lunch", "lun[", "AND lunch")) {
            assertEquals(List.of("menu"), search(query), query);
        }
    }

    @Test
    public void findsNothingForPunctuationThatDoesNotParse() {
        publish("menu", "Campus lunch menu", null);
        index();

        for (String query : List.of("\"", "/", "(", "/ ")) {
            assertEquals(List.of(), search(query), query);
        }
    }

    @Test
    public void keepsTheQuerySyntax() {
        publish("menu", "Campus lunch menu", null);
        publish("hours", "Campus hours", "When lunch is served");
        index();

        assertEquals(List.of("menu"), search("\"campus lunch\" "));
        assertEquals(List.of("menu"), search("title:lunch"));
        assertEquals(List.of("hours"), search("+campus -menu "));
    }

    @Test
    public void aPortletDeletedSinceTheLastIndexingDoesNotHideOthers() {
        publish("deleted", "Lunch lunch lunch", null);
        publish("menu", "Campus menu", "What is for lunch this week");
        index();
        assertEquals(List.of("deleted", "menu"), search("lunch"));

        when(registry.getPortletDefinitionByFname("deleted")).thenReturn(null);

        assertEquals(List.of("menu"), search("lunch"));
    }

    private void publish(String fname, String title, String description) {
        final IPortletDefinition portlet = mock(IPortletDefinition.class);
        when(portlet.getFName()).thenReturn(fname);
        when(portlet.getName()).thenReturn(title);
        when(portlet.getTitle()).thenReturn(title);
        when(portlet.getDescription()).thenReturn(description);
        when(registry.getPortletDefinitionByFname(fname)).thenReturn(portlet);
        portlets.add(portlet);
    }

    private void index() {
        final PortalSearchIndexer indexer = new PortalSearchIndexer();
        ReflectionTestUtils.setField(indexer, "portletRegistry", registry);
        ReflectionTestUtils.setField(indexer, "directory", directory);
        indexer.updateIndex();
    }

    /** The fnames of the portlets found, best match first */
    private List<Object> search(String query) {
        return strategy.search(query, new MockHttpServletRequest()).stream()
                .map(result -> ((Map<?, ?>) result).get("fname"))
                .collect(Collectors.toList());
    }
}
