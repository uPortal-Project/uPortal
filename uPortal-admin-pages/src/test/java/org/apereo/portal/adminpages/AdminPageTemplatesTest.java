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
package org.apereo.portal.adminpages;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.MethodSource;

/** The rules for every template of the admin pages. A new page is checked without a change here. */
@ParameterizedClass(name = "{0}")
@MethodSource("templates")
public class AdminPageTemplatesTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/admin-pages");

    private static final Pattern MESSAGE_KEY = Pattern.compile("#\\{([A-Za-z][\\w.-]*)");
    private static final Set<String> URL_ATTRIBUTES =
            Set.of(
                    "action",
                    "cite",
                    "data",
                    "formaction",
                    "href",
                    "poster",
                    "src",
                    "srcset",
                    "xlink:href");

    /**
     * A path that the template itself starts, so no value can turn it into {@code javascript:} or
     * another site: {@code @{/api/...}}, {@code @{${adminPage.path}}} or
     * {@code @{|${adminPage.path}...|}}, the last two also with parameters.
     */
    private static final Pattern PATH =
            Pattern.compile(
                    "@\\{(/[^/].*"
                            + "|\\$\\{adminPage\\.path}(\\(.*\\))?"
                            + "|\\|\\$\\{adminPage\\.path}.*\\|(\\(.*\\))?)}");

    /**
     * Values that may be a whole address. A page whose data has links to other sites adds its
     * expression, once its controller lets only {@code http:} and {@code https:} through.
     */
    private static final Set<String> CHECKED_ADDRESSES =
            Set.of(
                    "${adminPage.stylesheet}",
                    // The controller of Tenant Manager starts it with mailto:
                    "${tenant.contactAddress}");

    private static final Pattern LETTERS = Pattern.compile("\\p{L}{2,}");

    public static Collection<Path> templates() throws IOException {
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            final List<Path> result =
                    files.filter(file -> file.toString().endsWith(".html"))
                            .map(TEMPLATES::relativize)
                            .sorted()
                            .collect(Collectors.toList());
            assertFalse(result.isEmpty(), "No templates in " + TEMPLATES.toAbsolutePath());
            return result;
        }
    }

    private final String fullSource;
    private final String source;
    private final Document template;

    public AdminPageTemplatesTest(Path file) throws IOException {
        fullSource = Files.readString(TEMPLATES.resolve(file), StandardCharsets.UTF_8);
        source = fullSource.replaceAll("(?s)<!--/\\*.*?\\*/-->", "");
        template = Jsoup.parse(source);
    }

    /** Thymeleaf renders what is in such a comment, and the other tests would leave it out. */
    @Test
    public void hidesNothingInACommentThatIsRendered() {
        assertFalse(
                fullSource.contains("<!--/*/"), "<!--/*/ ... /*/--> isn't a comment for Thymeleaf");
    }

    @Test
    public void escapesEveryValue() {
        assertFalse(source.contains("[("), "[(...)] doesn't escape");
        assertFalse(source.contains("__"), "__...__ runs a value as an expression");
        assertEquals(List.of(), attributes((name, value) -> name.equals("utext")));
    }

    /** So that a site can turn on a content security policy without 'unsafe-inline'. */
    @Test
    public void hasNoInlineScriptsOrStyles() {
        for (final Element element : template.select("script, style")) {
            assertTrue(element.hasAttr("th:src"), element.outerHtml());
        }
        assertEquals(
                List.of(),
                attributes(
                        (name, value) ->
                                name.startsWith("on")
                                        || name.startsWith("style")
                                        || name.equals("srcdoc")));
    }

    /**
     * An address that comes from data can be a script. It can also be another definition's page
     * when the template writes the fname itself. {@code th:attr} would hide an attribute from this
     * test.
     */
    @Test
    public void startsEveryAddressItself() {
        assertEquals(
                List.of(),
                attributes(
                        (name, value) ->
                                name.startsWith("attr")
                                        || URL_ATTRIBUTES.contains(name)
                                                && !PATH.matcher(value).matches()
                                                && !CHECKED_ADDRESSES.contains(value)
                                        || value.contains("/admin/")));
    }

    /** Text between the tags is only a sample for the reader of the template. */
    @Test
    public void takesEveryTextFromTheMessages() {
        final List<String> texts = new ArrayList<>();
        for (final Element element : template.getAllElements()) {
            for (final TextNode text : element.textNodes()) {
                if (LETTERS.matcher(text.text()).find()
                        && element.parents().stream()
                                .noneMatch(AdminPageTemplatesTest::replacesItsText)
                        && !replacesItsText(element)) {
                    texts.add(text.text().trim());
                }
            }
        }
        for (final Element element : template.getAllElements()) {
            for (final String name : List.of("alt", "aria-label", "placeholder", "title")) {
                if (LETTERS.matcher(element.attr(name)).find() && !element.hasAttr("th:" + name)) {
                    texts.add(name + "=" + element.attr(name));
                }
            }
        }
        assertEquals(List.of(), texts);
    }

    @Test
    public void findsItsMessagesInEnglishSpanishAndFrench() throws IOException {
        final TreeSet<String> missing = new TreeSet<>();
        for (final String bundle : List.of("Messages", "Messages_es", "Messages_fr")) {
            final Properties messages = AdminPageMessagesTest.messages(bundle);
            final Matcher key = MESSAGE_KEY.matcher(source);
            while (key.find()) {
                if (!messages.containsKey(key.group(1))) {
                    missing.add(bundle + ": " + key.group(1));
                }
            }
        }
        assertEquals(new TreeSet<String>(), missing);
    }

    /** The attributes that the test finds, whose names it gets without {@code th:}. */
    private List<String> attributes(BiPredicate<String, String> test) {
        final List<String> result = new ArrayList<>();
        for (final Element element : template.getAllElements()) {
            for (final Attribute attribute : element.attributes()) {
                final String name =
                        attribute
                                .getKey()
                                .toLowerCase(Locale.ROOT)
                                .replaceFirst("^(th:|data-th-)", "");
                if (test.test(name, attribute.getValue().trim())) {
                    result.add(attribute.toString());
                }
            }
        }
        return result;
    }

    private static boolean replacesItsText(Element element) {
        return element.hasAttr("th:text") || element.hasAttr("th:replace") && !isPage(element);
    }

    /** The root element of a page is replaced by the layout, with the page's content in it. */
    private static boolean isPage(Element element) {
        return "html".equals(element.normalName());
    }
}
