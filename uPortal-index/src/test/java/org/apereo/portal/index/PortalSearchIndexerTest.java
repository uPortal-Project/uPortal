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
package org.apereo.portal.index;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.MatchAllDocsQuery;
import org.apache.lucene.search.ScoreDoc;
import org.apache.lucene.store.Directory;
import org.apache.lucene.store.FSDirectory;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

public class PortalSearchIndexerTest {

    @TempDir public File folder;

    private final IPortletDefinitionRegistry registry = mock(IPortletDefinitionRegistry.class);

    private final PortalSearchIndexer indexer = new PortalSearchIndexer();

    private Directory directory;

    @BeforeEach
    public void setUp() throws Exception {
        directory = FSDirectory.open(folder.toPath());
        ReflectionTestUtils.setField(indexer, "portletRegistry", registry);
        ReflectionTestUtils.setField(indexer, "directory", directory);
    }

    @AfterEach
    public void tearDown() throws Exception {
        directory.close();
    }

    @Test
    public void removesADeletedPortletFromTheIndex() throws Exception {
        final IPortletDefinition kept = portlet("kept");
        final IPortletDefinition deleted = portlet("deleted");
        when(registry.getAllPortletDefinitions()).thenReturn(List.of(kept, deleted));
        indexer.updateIndex();
        assertEquals(Set.of("deleted", "kept"), indexed());

        when(registry.getAllPortletDefinitions()).thenReturn(List.of(kept));
        indexer.updateIndex();

        assertEquals(Set.of("kept"), indexed());
    }

    @Test
    public void keepsTheIndexWhenThePortletsCannotBeRead() throws Exception {
        final IPortletDefinition kept = portlet("kept");
        when(registry.getAllPortletDefinitions())
                .thenReturn(List.of(kept))
                .thenThrow(new IllegalStateException("No database"));
        indexer.updateIndex();

        indexer.updateIndex();

        assertEquals(Set.of("kept"), indexed());
    }

    private static IPortletDefinition portlet(String fname) {
        final IPortletDefinition portlet = mock(IPortletDefinition.class);
        when(portlet.getFName()).thenReturn(fname);
        when(portlet.getName()).thenReturn(fname);
        when(portlet.getTitle()).thenReturn(fname);
        return portlet;
    }

    /** The fnames in the index */
    private Set<String> indexed() throws IOException {
        final Set<String> fnames = new TreeSet<>();
        try (IndexReader reader = DirectoryReader.open(directory)) {
            final IndexSearcher searcher = new IndexSearcher(reader);
            for (ScoreDoc hit : searcher.search(new MatchAllDocsQuery(), 10).scoreDocs) {
                fnames.add(searcher.doc(hit.doc).get(SearchField.FNAME.getValue()));
            }
        }
        return fnames;
    }
}
