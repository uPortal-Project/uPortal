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

import static org.junit.jupiter.api.Assertions.*;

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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.FileSystemResourceLoader;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;

/**
 * The classes copied from resource-server 1.5.3 behave as the originals. The originals need the
 * older servlet API, so the tests compare the copies with the values that the originals gave.
 */
public class CopiedResourceServerClassesTest {

    private static final String WEBAPP = "src/main/webapp";
    private static final String SKIN = "/media/skins/respondr/defaultSkin/skin.xml";
    private static final String COMMON_SKIN = "/media/skins/common/common_skin.xml";
    private static final String PROPERTY = "org.jasig.resourceserver.utils.aggr.aggregated_theme";

    @TempDir public File temp;

    private String savedProperty;

    @BeforeEach
    public void saveProperty() {
        savedProperty = System.getProperty(PROPERTY);
    }

    @AfterEach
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

    @Test
    public void daoReadsTheShippedSkinFiles() {
        final ResourcesDaoImpl dao = new ResourcesDaoImpl();
        for (String skin : new String[] {SKIN, COMMON_SKIN}) {
            final File file = new File(WEBAPP + skin);
            final List<String> all = describe(dao.readResources(file));
            assertEquals(all, describe(dao.readResources(file, Included.BOTH)), skin);
            for (Included scope : new Included[] {Included.PLAIN, Included.AGGREGATED}) {
                final List<String> read = describe(dao.readResources(file, scope));
                assertTrue(all.containsAll(read), skin + " " + scope + " " + read);
            }
        }
        // The respondr skin imports common_skin.xml, and the DAO reads the import.
        final List<String> skin = describe(dao.readResources(new File(WEBAPP + SKIN)));
        assertTrue(skin.size() > 20, skin.toString());
        assertTrue(skin.stream().noneMatch(s -> s.contains("import=true")), skin.toString());
        assertEquals("skin.aggr.xml", dao.getAggregatedSkinName("skin.xml"));
    }

    @Test
    public void daoReadsWhatItWrote() throws Exception {
        final ResourcesDaoImpl dao = new ResourcesDaoImpl();
        final Resources skin = dao.readResources(new File(WEBAPP + SKIN));
        final File copy = Files.createFile(temp.toPath().resolve("copy.xml")).toFile();
        dao.writeResources(skin, copy);
        assertEquals(skin, dao.readResources(copy));
        final String xml = FileUtils.readFileToString(copy, StandardCharsets.UTF_8);
        assertTrue(xml.contains("xmlns=\"http://www.jasig.org/uportal/web/skin\""), xml);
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
    public void providerWritesTheElementsWithoutAggregation() throws Exception {
        System.setProperty(PROPERTY, "false");
        final MockServletContext context = context(WEBAPP);
        final ResourcesElementsProviderImpl copy = copy(context);
        final MockHttpServletRequest request = request(context, "/uPortal/f/welcome");

        assertEquals(Included.PLAIN, copy.getIncludedType(request));
        final List<String> skin = describe(copy.getResources(request, SKIN));
        assertEquals(
                describe(
                        new ResourcesDaoImpl()
                                .readResources(new File(WEBAPP + SKIN), Included.PLAIN)),
                skin);
        final String html = copy.getResourcesHtmlFragment(request, SKIN);
        assertTrue(
                html.contains("\"/uPortal/media/skins/common/css/modern-portlet-list.css\""), html);
        assertNull(copy.getResourcesParameter(request, SKIN, "no-such-parameter"));
    }

    /**
     * An aggregated skin file, as the build writes it, with the attributes that change the output:
     * a parameter, CSS media, a conditional comment and a resource-server path.
     */
    @Test
    public void providerWritesTheElementsWithAggregation() throws Exception {
        System.clearProperty(PROPERTY);
        final Path webapp = Files.createDirectory(temp.toPath().resolve("webapp"));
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
        final MockHttpServletRequest request = request(context, "/uPortal/f/welcome");

        assertEquals(Included.AGGREGATED, copy.getIncludedType(request));
        final String html = copy.getResourcesHtmlFragment(request, SKIN);
        assertEquals(
                "<link href=\"/uPortal/media/skins/respondr/defaultSkin/respondr.aggr.min.css\""
                        + " media=\"screen\" rel=\"stylesheet\" type=\"text/css\"/>"
                        + "<!--[lt IE 9]> <link rel=\"stylesheet\" type=\"text/css\""
                        + " href=\"/uPortal/media/skins/respondr/defaultSkin/ie.aggr.min.css\"/>"
                        + " <![endif]-->"
                        + "<script src=\"/uPortal/media/skins/respondr/defaultSkin/respondr.aggr.min.js\""
                        + " type=\"text/javascript\"> </script>"
                        + "<script src=\"/uPortal/rs/jquery/1.0/jquery.min.js\""
                        + " type=\"text/javascript\"> </script>"
                        + "<script src=\"http://cdn.example.edu/a.js\""
                        + " type=\"text/javascript\"> </script>",
                html);
        assertEquals("respondr", copy.getResourcesParameter(request, SKIN, "skin"));
        assertEquals(
                "/uPortal/rs/jquery/1.0/jquery.min.js",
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
    public void filterSetsTheHeadersOfEachPath() throws Exception {
        final String year = "public, max-age=31536000";
        final Map<String, String> cacheControl = new LinkedHashMap<>();
        cacheControl.put("/uPortal/media/skins/respondr/defaultSkin.aggr.min.css", year);
        cacheControl.put(
                "/uPortal/media/skins/respondr/common/javascript/uportal.aggr.min.js", year);
        cacheControl.put("/uPortal/rs/jquery/1.0/jquery.js", year);
        cacheControl.put("/uPortal/media/skins/icons/portal.png", "public, max-age=1800");
        cacheControl.put("/uPortal/media/skins/respondr/defaultSkin/css/plain.css", null);
        cacheControl.put("/uPortal/f/welcome", null);
        for (String aggregation : new String[] {"true", "false"}) {
            System.setProperty(PROPERTY, aggregation);
            final MockServletContext context = context(WEBAPP);
            final PathBasedCacheExpirationFilter copy = new PathBasedCacheExpirationFilter();
            copy.setCacheMaxAges(cacheMaxAges());
            copy.setResourcesElementsProvider(copy(context));
            copy.init(new MockFilterConfig(context));

            for (Map.Entry<String, String> path : cacheControl.entrySet()) {
                final MockHttpServletResponse response = new MockHttpServletResponse();
                final long before = System.currentTimeMillis();
                copy.doFilter(request(context, path.getKey()), response, new MockFilterChain());
                final long after = System.currentTimeMillis();

                final String where = aggregation + " " + path.getKey();
                // Without aggregation, as for skin development, nothing is cached.
                final boolean cached = path.getValue() != null && aggregation.equals("true");
                assertEquals(
                        cached ? path.getValue() : null,
                        response.getHeader("Cache-Control"),
                        where);
                assertEquals(cached, response.containsHeader("Expires"), where);
                if (cached) {
                    final long maxAge = path.getValue().equals(year) ? 31_536_000_000L : 1800_000L;
                    final long expires = response.getDateHeader("Expires");
                    // Date headers have a precision of one second.
                    assertTrue(expires >= before + maxAge - 1000, where);
                    assertTrue(expires <= after + maxAge, where);
                }
            }
        }
    }
}
