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
package org.apereo.portal.utils.web.resource;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.commons.io.FileUtils;
import org.apereo.portal.utils.web.resource.om.BasicInclude;
import org.apereo.portal.utils.web.resource.om.Css;
import org.apereo.portal.utils.web.resource.om.Included;
import org.apereo.portal.utils.web.resource.om.Parameter;
import org.apereo.portal.utils.web.resource.om.Resources;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.springframework.core.io.FileSystemResourceLoader;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;

/**
 * The classes copied from resource-server 1.5.3 behave as the originals. Each test runs the copy
 * and the original from the resource-server jars on the skin files uPortal ships and compares the
 * results. The originals are only a test dependency. Delete the comparison when that dependency
 * goes, and keep the expected values.
 */
public class CopiedResourceServerClassesTest {

    private static final String WEBAPP = "src/main/webapp";
    private static final String SKIN = "/media/skins/respondr/defaultSkin/skin.xml";
    private static final String COMMON_SKIN = "/media/skins/common/common_skin.xml";
    private static final String PROPERTY = "org.jasig.resourceserver.utils.aggr.aggregated_theme";

    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    private String savedProperty;

    @Before
    public void saveProperty() {
        savedProperty = System.getProperty(PROPERTY);
    }

    @After
    public void restoreProperty() {
        if (savedProperty == null) {
            System.clearProperty(PROPERTY);
        } else {
            System.setProperty(PROPERTY, savedProperty);
        }
    }

    private static MockServletContext context(String base) {
        final MockServletContext context =
                new MockServletContext(base, new FileSystemResourceLoader());
        context.setContextPath("/uPortal");
        return context;
    }

    private static MockHttpServletRequest request(MockServletContext context, String path) {
        final MockHttpServletRequest request = new MockHttpServletRequest(context, "GET", path);
        request.setContextPath("/uPortal");
        request.setServletPath(path.substring("/uPortal".length()));
        return request;
    }

    private static ResourcesElementsProviderImpl copy(MockServletContext context) throws Exception {
        final ResourcesElementsProviderImpl provider = new ResourcesElementsProviderImpl();
        provider.setServletContext(context);
        provider.afterPropertiesSet();
        return provider;
    }

    private static org.jasig.resourceserver.utils.aggr.ResourcesElementsProviderImpl original(
            MockServletContext context) throws Exception {
        final org.jasig.resourceserver.utils.aggr.ResourcesElementsProviderImpl provider =
                new org.jasig.resourceserver.utils.aggr.ResourcesElementsProviderImpl();
        provider.setServletContext(context);
        provider.afterPropertiesSet();
        return provider;
    }

    /** The parts of a skin file the portal uses, in order, as plain strings. */
    private static List<String> describe(Resources resources) {
        final List<String> result = new ArrayList<>();
        for (Parameter p : resources.getParameter()) {
            result.add("parameter " + p.getName() + "=" + p.getValue());
        }
        for (Css css : resources.getCss()) {
            result.add("css " + include(css) + " media=" + css.getMedia());
        }
        for (BasicInclude js : resources.getJs()) {
            result.add("js " + include(js));
        }
        return result;
    }

    private static String include(BasicInclude i) {
        return i.getValue()
                + " included="
                + i.getIncluded()
                + " compressed="
                + i.isCompressed()
                + " conditional="
                + i.getConditional()
                + " import="
                + i.isImport()
                + " resource="
                + i.isResource();
    }

    private static List<String> describe(org.jasig.resourceserver.aggr.om.Resources resources) {
        final List<String> result = new ArrayList<>();
        for (org.jasig.resourceserver.aggr.om.Parameter p : resources.getParameter()) {
            result.add("parameter " + p.getName() + "=" + p.getValue());
        }
        for (org.jasig.resourceserver.aggr.om.Css css : resources.getCss()) {
            result.add("css " + include(css) + " media=" + css.getMedia());
        }
        for (org.jasig.resourceserver.aggr.om.BasicInclude js : resources.getJs()) {
            result.add("js " + include(js));
        }
        return result;
    }

    private static String include(org.jasig.resourceserver.aggr.om.BasicInclude i) {
        return i.getValue()
                + " included="
                + (i.getIncluded() == null ? null : Included.valueOf(i.getIncluded().name()))
                + " compressed="
                + i.isCompressed()
                + " conditional="
                + i.getConditional()
                + " import="
                + i.isImport()
                + " resource="
                + i.isResource();
    }

    @Test
    public void daoReadsTheShippedSkinFilesAsTheOriginal() {
        final ResourcesDaoImpl copy = new ResourcesDaoImpl();
        final org.jasig.resourceserver.aggr.ResourcesDaoImpl original =
                new org.jasig.resourceserver.aggr.ResourcesDaoImpl();
        for (String skin : new String[] {SKIN, COMMON_SKIN}) {
            final File file = new File(WEBAPP + skin);
            for (Included scope : Included.values()) {
                final List<String> expected =
                        describe(
                                original.readResources(
                                        file,
                                        org.jasig.resourceserver.aggr.om.Included.valueOf(
                                                scope.name())));
                final List<String> actual = describe(copy.readResources(file, scope));
                assertEquals(skin + " " + scope, expected, actual);
            }
            assertEquals(
                    describe(original.readResources(file)), describe(copy.readResources(file)));
        }
        // The respondr skin imports common_skin.xml, and both read the import.
        final List<String> skin = describe(copy.readResources(new File(WEBAPP + SKIN)));
        assertTrue(skin.toString(), skin.size() > 20);
        assertTrue(skin.toString(), skin.stream().noneMatch(s -> s.contains("import=true")));
        assertEquals("skin.aggr.xml", copy.getAggregatedSkinName("skin.xml"));
        assertEquals(
                original.getAggregatedSkinName("skin.xml"), copy.getAggregatedSkinName("skin.xml"));
    }

    @Test
    public void daoWritesTheSameXmlAsTheOriginal() throws Exception {
        final File source = new File(WEBAPP + SKIN);
        final File copyFile = temp.newFile("copy.xml");
        final File originalFile = temp.newFile("original.xml");
        new ResourcesDaoImpl()
                .writeResources(new ResourcesDaoImpl().readResources(source), copyFile);
        new org.jasig.resourceserver.aggr.ResourcesDaoImpl()
                .writeResources(
                        new org.jasig.resourceserver.aggr.ResourcesDaoImpl().readResources(source),
                        originalFile);
        assertEquals(
                FileUtils.readFileToString(originalFile, StandardCharsets.UTF_8),
                FileUtils.readFileToString(copyFile, StandardCharsets.UTF_8));
    }

    @Test
    public void modelKeepsEqualsAndHashCode() {
        final Resources a = new ResourcesDaoImpl().readResources(new File(WEBAPP + SKIN));
        final Resources b = new ResourcesDaoImpl().readResources(new File(WEBAPP + SKIN));
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        b.getCss().get(0).setMedia("print");
        assertNotEquals(a, b);
    }

    @Test
    public void providerWritesTheSameElementsAsTheOriginalWithoutAggregation() throws Exception {
        System.setProperty(PROPERTY, "false");
        final MockServletContext context = context(WEBAPP);
        final ResourcesElementsProviderImpl copy = copy(context);
        final org.jasig.resourceserver.utils.aggr.ResourcesElementsProviderImpl original =
                original(context);
        final MockHttpServletRequest request = request(context, "/uPortal/f/welcome");

        assertEquals(Included.PLAIN, copy.getIncludedType(request));
        assertEquals(
                original.getResourcesHtmlFragment(request, SKIN),
                copy.getResourcesHtmlFragment(request, SKIN));
        assertEquals(
                original.getResourcesXmlFragment(request, SKIN).getLength(),
                copy.getResourcesXmlFragment(request, SKIN).getLength());
        assertEquals(
                describe(original.getResources(request, SKIN)),
                describe(copy.getResources(request, SKIN)));
        assertNull(copy.getResourcesParameter(request, SKIN, "no-such-parameter"));
    }

    /**
     * An aggregated skin file, as the build writes it, with the attributes that change the output:
     * a parameter, CSS media, a conditional comment and a resource-server path.
     */
    @Test
    public void providerWritesTheSameElementsAsTheOriginalWithAggregation() throws Exception {
        System.clearProperty(PROPERTY);
        final Path webapp = temp.newFolder("webapp").toPath();
        final Path skinDir = webapp.resolve("media/skins/respondr/defaultSkin");
        Files.createDirectories(skinDir);
        Files.copy(new File(WEBAPP + SKIN).toPath(), skinDir.resolve("skin.xml"));
        final String aggregated =
                "<resources xmlns=\"http://www.jasig.org/uportal/web/skin\">\n"
                        + "  <parameter name=\"skin\">respondr</parameter>\n"
                        + "  <css media=\"screen\">respondr.aggr.min.css</css>\n"
                        + "  <css conditional=\"lt IE 9\">ie.aggr.min.css</css>\n"
                        + "  <js>respondr.aggr.min.js</js>\n"
                        + "  <js resource=\"true\">/rs/jquery/1.0/jquery.min.js</js>\n"
                        + "  <js compressed=\"true\">http://cdn.example.edu/a.js</js>\n"
                        + "</resources>\n";
        Files.write(skinDir.resolve("skin.aggr.xml"), aggregated.getBytes(StandardCharsets.UTF_8));

        final MockServletContext context = context("file:" + webapp);
        final ResourcesElementsProviderImpl copy = copy(context);
        final org.jasig.resourceserver.utils.aggr.ResourcesElementsProviderImpl original =
                original(context);
        final MockHttpServletRequest request = request(context, "/uPortal/f/welcome");

        assertEquals(Included.AGGREGATED, copy.getIncludedType(request));
        final String html = copy.getResourcesHtmlFragment(request, SKIN);
        assertEquals(original.getResourcesHtmlFragment(request, SKIN), html);
        assertTrue(
                html,
                html.contains("/uPortal/media/skins/respondr/defaultSkin/respondr.aggr.min.css"));
        assertTrue(html, html.contains("<!--[lt IE 9]> <link"));
        assertEquals("respondr", copy.getResourcesParameter(request, SKIN, "skin"));
        assertEquals(
                original.getResourcesParameter(request, SKIN, "skin"),
                copy.getResourcesParameter(request, SKIN, "skin"));
        assertEquals(
                original.resolveResourceUrl(request, "/rs/jquery/1.0/jquery.min.js"),
                copy.resolveResourceUrl(request, "/rs/jquery/1.0/jquery.min.js"));
    }

    @Test
    public void providerRegistersInTheServletContext() throws Exception {
        final MockServletContext context = context(WEBAPP);
        final ResourcesElementsProviderImpl copy = copy(context);
        assertEquals(copy, ResourcesElementsProviderUtils.getResourcesElementsProvider(context));
        assertEquals(
                copy, ResourcesElementsProviderUtils.getOrCreateResourcesElementsProvider(context));
    }

    private static Map<String, Long> cacheMaxAges() {
        // As cacheContext.xml configures CacheExpiresFilter
        final Map<String, Long> result = new LinkedHashMap<>();
        result.put("/**/*.aggr.min.js", 31536000L);
        result.put("/**/*.aggr.min.css", 31536000L);
        result.put("/**/*.min.js", 31536000L);
        result.put("/**/*.min.css", 31536000L);
        result.put("/rs/**/*", 31536000L);
        result.put("/webcomponents/assets/**/*", 31536000L);
        result.put("/**/*.jpg", 1800L);
        result.put("/**/*.gif", 1800L);
        result.put("/**/*.png", 1800L);
        result.put("/**/*.ico", 1800L);
        return result;
    }

    @Test
    public void filterSetsTheSameHeadersAsTheOriginal() throws Exception {
        final String[] paths = {
            "/uPortal/media/skins/respondr/defaultSkin.aggr.min.css",
            "/uPortal/media/skins/respondr/common/javascript/uportal.aggr.min.js",
            "/uPortal/rs/jquery/1.0/jquery.js",
            "/uPortal/media/skins/icons/portal.png",
            "/uPortal/media/skins/respondr/defaultSkin/css/plain.css",
            "/uPortal/f/welcome",
        };
        for (String aggregation : new String[] {"true", "false"}) {
            System.setProperty(PROPERTY, aggregation);
            final MockServletContext context = context(WEBAPP);

            final PathBasedCacheExpirationFilter copy = new PathBasedCacheExpirationFilter();
            copy.setCacheMaxAges(cacheMaxAges());
            copy.setResourcesElementsProvider(copy(context));
            copy.init(new MockFilterConfig(context));

            final org.jasig.resourceserver.utils.filter.PathBasedCacheExpirationFilter original =
                    new org.jasig.resourceserver.utils.filter.PathBasedCacheExpirationFilter();
            original.setCacheMaxAges(cacheMaxAges());
            original.setResourcesElementsProvider(original(context));
            original.init(new MockFilterConfig(context));

            for (String path : paths) {
                final MockHttpServletResponse copyResponse = new MockHttpServletResponse();
                final long before = System.currentTimeMillis();
                copy.doFilter(request(context, path), copyResponse, new MockFilterChain());
                final MockHttpServletResponse originalResponse = new MockHttpServletResponse();
                original.doFilter(request(context, path), originalResponse, new MockFilterChain());
                final long after = System.currentTimeMillis();

                final String where = aggregation + " " + path;
                assertEquals(
                        where,
                        originalResponse.getHeader("Cache-Control"),
                        copyResponse.getHeader("Cache-Control"));
                assertEquals(
                        where,
                        originalResponse.containsHeader("Expires"),
                        copyResponse.containsHeader("Expires"));
                if (copyResponse.containsHeader("Expires")) {
                    final long maxAge = path.endsWith(".png") ? 1800_000L : 31_536_000_000L;
                    final long expires = copyResponse.getDateHeader("Expires");
                    // Date headers have a precision of one second.
                    assertTrue(where, expires >= before + maxAge - 1000);
                    assertTrue(where, expires <= after + maxAge);
                }
            }
        }
        System.setProperty(PROPERTY, "true");
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final PathBasedCacheExpirationFilter filter = new PathBasedCacheExpirationFilter();
        filter.setCacheMaxAges(cacheMaxAges());
        filter.setResourcesElementsProvider(copy(context(WEBAPP)));
        filter.init(new MockFilterConfig(context(WEBAPP)));
        filter.doFilter(
                request(context(WEBAPP), "/uPortal/media/skins/respondr/defaultSkin.aggr.min.css"),
                response,
                new MockFilterChain());
        assertEquals("public, max-age=31536000", response.getHeader("Cache-Control"));
    }
}
