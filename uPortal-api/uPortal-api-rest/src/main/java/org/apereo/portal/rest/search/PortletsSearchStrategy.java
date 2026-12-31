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

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.standard.StandardAnalyzer;
import org.apache.lucene.document.Document;
import org.apache.lucene.index.DirectoryReader;
import org.apache.lucene.index.IndexReader;
import org.apache.lucene.index.StoredFields;
import org.apache.lucene.queryparser.classic.MultiFieldQueryParser;
import org.apache.lucene.queryparser.classic.ParseException;
import org.apache.lucene.search.IndexSearcher;
import org.apache.lucene.search.MatchNoDocsQuery;
import org.apache.lucene.search.Query;
import org.apache.lucene.search.TopDocs;
import org.apache.lucene.store.Directory;
import org.apereo.portal.UserPreferencesManager;
import org.apereo.portal.index.PortalSearchIndexer;
import org.apereo.portal.index.SearchField;
import org.apereo.portal.layout.IUserLayout;
import org.apereo.portal.layout.IUserLayoutManager;
import org.apereo.portal.portlet.om.IPortletDefinition;
import org.apereo.portal.portlet.registry.IPortletDefinitionRegistry;
import org.apereo.portal.portlets.favorites.FavoritesUtils;
import org.apereo.portal.portlets.search.PortletRegistryUtil;
import org.apereo.portal.user.IUserInstance;
import org.apereo.portal.user.IUserInstanceManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Provides search results to the {@link SearchRESTController} that are portlets.
 *
 * @since 5.0
 */
@Component
public class PortletsSearchStrategy implements ISearchStrategy {

    private static final String RESULT_TYPE_NAME = "portlets";

    private static final String[] FIELDS =
            Arrays.stream(SearchField.values()).map(SearchField::getValue).toArray(String[]::new);

    static {
        // Lucene counts a word once for each field. Allow its default of 1024 for the words.
        IndexSearcher.setMaxClauseCount(1024 * FIELDS.length);
    }

    private final Analyzer analyzer = new StandardAnalyzer();

    private boolean displayScore;

    private boolean displayFavoriteFlag;

    @Autowired private Directory directory;

    @Autowired private IPortletDefinitionRegistry portletDefinitionRegistry;

    @Autowired private PortletRegistryUtil portletRegistryUtil;

    @Autowired private IUserInstanceManager userInstanceManager;

    @Autowired private FavoritesUtils favoritesUtils;

    /** Set if the score should be provided in the search results */
    @Value("${org.apereo.portal.rest.search.PortletsSearchStrategy.displayScore:true}")
    public void setDisplayScore(boolean displayScore) {
        this.displayScore = displayScore;
    }

    /** Set if the favorite flag should be provided in the search results */
    @Value("${org.apereo.portal.rest.search.PortletsSearchStrategy.displayFavoriteFlag:true}")
    public void setDisplayFavoriteFlag(boolean b) {
        this.displayFavoriteFlag = b;
    }

    private final Logger logger = LoggerFactory.getLogger(getClass());

    @Override
    public String getResultTypeName() {
        return RESULT_TYPE_NAME;
    }

    @Override
    public List<?> search(String query, HttpServletRequest request) {
        logger.debug("Entering search() with query={}", query);
        final List<Object> result = new ArrayList<>();
        final Set<IPortletDefinition> favorites = getFavorites(request);

        try (IndexReader indexReader = DirectoryReader.open(directory)) {
            final Query q = parse(query);
            final IndexSearcher searcher = new IndexSearcher(indexReader);
            final TopDocs topDocs = searcher.search(q, 50);
            final StoredFields storedFields = searcher.storedFields();
            Arrays.stream(topDocs.scoreDocs)
                    .forEach(
                            scoreDoc -> {
                                try {
                                    final Document document = storedFields.document(scoreDoc.doc);
                                    final IPortletDefinition portlet =
                                            portletDefinitionRegistry.getPortletDefinitionByFname(
                                                    document.get(SearchField.FNAME.getValue()));
                                    if (portlet == null) {
                                        // Deleted since the index was last updated
                                        return;
                                    }
                                    final String scoreStr = Float.toString(scoreDoc.score);
                                    final String hashKey =
                                            document.getField(
                                                            PortalSearchIndexer.LUCENE_DOC_ID_FIELD)
                                                    .stringValue();
                                    logger.debug(
                                            "Search query '{}' matches portlet: '{}', score='{}', hashId='{}'",
                                            query,
                                            portlet,
                                            scoreStr,
                                            hashKey);
                                    /* requester permissions checked in buildPortletUrl() */
                                    final String url =
                                            portletRegistryUtil.buildPortletUrl(request, portlet);
                                    if (url != null) {
                                        logger.debug(
                                                "Adding portlet with fname='{}', score='{}', hash='{}' to search results for query='{}'",
                                                portlet.getFName(),
                                                scoreStr,
                                                hashKey,
                                                query);
                                        result.add(
                                                getPortletAttrs(portlet, url, scoreStr, favorites));
                                    }
                                } catch (IOException e) {
                                    // Log a warning, but don't prevent other matches from
                                    // succeeding...
                                    logger.warn(
                                            "Failed to process the following search result for query='{}': {}",
                                            query,
                                            scoreDoc,
                                            e);
                                }
                            });

        } catch (Exception e) {
            // Log a warning, but don't prevent other search strategies from succeeding...
            logger.warn("Failed to search portal content for query='{}'", query, e);
        }

        return result;
    }

    private Query parse(String query) throws ParseException {
        // The user may still be typing the last word, unless a space follows it
        final String suffix = query.endsWith(" ") ? "" : "*";
        // A parser keeps the state of the query it reads, so each search needs its own
        final MultiFieldQueryParser parser = new MultiFieldQueryParser(FIELDS, analyzer);
        try {
            return parser.parse(query + suffix);
        } catch (ParseException | IllegalArgumentException e) {
            // Not in the query syntax, such as TCP/IP or an open quote. Search for its words. AND,
            // OR and NOT are operators only in upper case.
            logger.debug("Searching for the words of query='{}'", query, e);
            final String words =
                    query.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]+", " ").trim();
            return words.isEmpty() ? new MatchNoDocsQuery() : parser.parse(words + suffix);
        }
    }

    private Map<String, Object> getPortletAttrs(
            IPortletDefinition portlet,
            String url,
            String score,
            Set<IPortletDefinition> favorites) {
        final Map<String, Object> result = new TreeMap<>();
        result.put("name", portlet.getName());
        result.put("fname", portlet.getFName());
        result.put("title", portlet.getTitle());
        result.put("description", portlet.getDescription());
        result.put("url", url);
        if (displayFavoriteFlag) {
            result.put("favorite", favorites.contains(portlet) ? true : false);
        }
        if (displayScore) {
            result.put("score", score);
        }
        return result;
    }

    private Set<IPortletDefinition> getFavorites(HttpServletRequest request) {
        if (displayFavoriteFlag) {
            final IUserInstance ui = userInstanceManager.getUserInstance(request);
            final UserPreferencesManager upm = (UserPreferencesManager) ui.getPreferencesManager();
            final IUserLayoutManager ulm = upm.getUserLayoutManager();
            final IUserLayout layout = ulm.getUserLayout();
            final Set<IPortletDefinition> result =
                    displayFavoriteFlag
                            ? favoritesUtils.getFavoritePortletDefinitions(layout)
                            : Collections.emptySet();
            return result;
        } else {
            return Collections.emptySet();
        }
    }
}
