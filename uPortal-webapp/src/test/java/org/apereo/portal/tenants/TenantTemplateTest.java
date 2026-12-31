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
package org.apereo.portal.tenants;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import javax.xml.namespace.QName;
import javax.xml.transform.Source;
import org.apereo.portal.i18n.ILocaleStore;
import org.apereo.portal.i18n.LocaleManager;
import org.apereo.portal.i18n.LocaleManagerFactory;
import org.apereo.portal.io.xml.IPortalDataHandlerService;
import org.apereo.portal.io.xml.IPortalDataType;
import org.apereo.portal.io.xml.PortalDataKey;
import org.apereo.portal.security.IPersonManager;
import org.apereo.portal.spring.spel.IPortalSpELService;
import org.apereo.portal.tenants.TenantOperationResponse.Result;
import org.apereo.portal.url.IPortalRequestUtils;
import org.dom4j.Document;
import org.dom4j.Node;
import org.dom4j.io.SAXReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.context.MessageSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.expression.ParserContext;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.test.util.ReflectionTestUtils;

/** The files that a new tenant gets, and the order and the report of their import. */
public class TenantTemplateTest {

    private static final String TEMPLATE = "/org/apereo/portal/tenants/sampledata/";
    private static final String CONTACT_FILE = "tenant-admin.user.xml";

    /** What the base data of uPortal-start has. A portal can go without its quickstart data. */
    private static final Set<String> BASE_PORTLETS =
            Set.of("favorites", "fragment-admin-exit", "personalization-gallery");

    private static final Set<String> BASE_GROUPS =
            Set.of("Tenant Administrators", "Tenant Fragment Owners", "Tenant Portlets", "Tenants");

    @Mock private IPortalDataHandlerService dataHandlerService;
    @Mock private IPortalSpELService portalSpELService;
    @Mock private IPortalRequestUtils portalRequestUtils;
    @Mock private IPersonManager personManager;
    @Mock private ILocaleStore localeStore;
    @Mock private LocaleManagerFactory localeManagerFactory;
    @Mock private MessageSource messageSource;
    @Mock private ITenant tenant;

    @InjectMocks
    private final TemplateDataTenantOperationsListener listener =
            new TemplateDataTenantOperationsListener();

    private final List<String> imported = new ArrayList<>();
    private String failsAt = "none";

    @BeforeEach
    public void setUp() throws IOException {
        MockitoAnnotations.initMocks(this);
        final LocaleManager localeManager = mock(LocaleManager.class);
        when(localeManager.getLocales()).thenReturn(List.of(Locale.ENGLISH));
        when(localeStore.getUserLocales(any())).thenReturn(new Locale[0]);
        when(localeManagerFactory.createLocaleManager(any(), any())).thenReturn(localeManager);
        when(messageSource.getMessage(any(), any(), any(Locale.class)))
                .thenAnswer(
                        call -> {
                            final Object[] arguments = call.getArgument(1);
                            return call.getArgument(0)
                                    + (arguments != null ? Arrays.toString(arguments) : "");
                        });
        when(portalSpELService.parseExpression(any(), any()))
                .thenAnswer(
                        call ->
                                new SpelExpressionParser()
                                        .parseExpression(
                                                call.getArgument(0),
                                                (ParserContext) call.getArgument(1)));
        doAnswer(
                        call -> {
                            final String file = ((Source) call.getArgument(0)).getSystemId();
                            if (file.endsWith(failsAt)) {
                                throw new IllegalStateException("fails");
                            }
                            imported.add(file.substring(file.lastIndexOf('/') + 1));
                            return null;
                        })
                .when(dataHandlerService)
                .importData(any(Source.class), any(PortalDataKey.class));
        final String namespace = "https://source.jasig.org/schemas/uportal/io/";
        final IPortalDataType types = mock(IPortalDataType.class);
        when(types.getDataKeyImportOrder())
                .thenReturn(
                        List.of(
                                new PortalDataKey(
                                        new QName(namespace + "user", "user"), null, "4.0"),
                                new PortalDataKey(
                                        new QName("layout"),
                                        "classpath://org/jasig/portal/io/import-layout_v3-2.crn",
                                        null)));
        listener.setDataTypeImportOrder(List.of(types));

        final Map<String, String> attributes =
                Map.of(
                        "adminContactUsername", "contact",
                        "adminContactEmail", "contact@example.org",
                        "tenantOrg", "org");
        when(tenant.getName()).thenReturn("Library");
        when(tenant.getFname()).thenReturn("library");
        when(tenant.getAttributesMap()).thenReturn(attributes);
        when(tenant.getAttribute(any())).thenAnswer(call -> attributes.get(call.getArgument(0)));
        final Set<Resource> files = new HashSet<>(files("user"));
        files.addAll(files("fragment-layout"));
        ReflectionTestUtils.setField(listener, "entityResourcesToImportOnCreate", files);
        ReflectionTestUtils.setField(listener, "entityResourcesToImportOnUpdate", files);
    }

    @Test
    public void theAccountOfTheContactIsImportedAfterTheOtherFiles() {
        assertEquals(Result.SUCCESS, listener.onCreate(tenant).getResult());
        assertEquals(5, imported.size(), imported.toString());
        assertEquals(CONTACT_FILE, imported.get(4));
    }

    /** A site's own template can have one. The import of a layout needs its user. */
    @Test
    @SuppressWarnings("unchecked")
    public void theAccountOfTheContactIsImportedBeforeItsLayout() {
        final Set<Resource> files =
                new HashSet<>(
                        (Set<Resource>)
                                ReflectionTestUtils.getField(
                                        listener, "entityResourcesToImportOnCreate"));
        files.add(new ContactLayout());
        ReflectionTestUtils.setField(listener, "entityResourcesToImportOnCreate", files);

        assertEquals(Result.SUCCESS, listener.onCreate(tenant).getResult());
        assertEquals(6, imported.size(), imported.toString());
        final int account = imported.indexOf(CONTACT_FILE);
        assertEquals("contact.layout.xml", imported.get(account + 1));
        assertEquals(1, Collections.frequency(imported, CONTACT_FILE));
    }

    @Test
    public void aFailureStopsTheImportAndNamesTheFile() {
        failsAt = "tenant-lo.fragment-layout.xml";
        final TenantOperationResponse response = listener.onCreate(tenant);

        assertEquals(Result.ABORT, response.getResult());
        assertFalse(imported.contains(CONTACT_FILE), imported.toString());
        assertEquals(
                List.of(
                        "failed.to.import.tenant.template.data"
                                + "[Library, tenant-lo.fragment-layout.xml]",
                        "tenant.not.created"),
                response.getMessages().subList(1, 3));
    }

    /** The tenant is there already. */
    @Test
    public void aFailedUpdateDoesNotSayThatTheTenantWasNotCreated() {
        failsAt = CONTACT_FILE;
        final TenantOperationResponse response = listener.onUpdate(tenant);

        assertEquals(Result.ABORT, response.getResult());
        assertEquals(
                "failed.to.import.tenant.template.data[Library, " + CONTACT_FILE + "]",
                response.getMessages().get(response.getMessages().size() - 1));
    }

    /** Otherwise the import of the template fails in a portal with nothing but the base data. */
    @Test
    public void theTemplateNeedsNoMoreThanTheBaseData() throws Exception {
        final Set<String> portlets = new TreeSet<>();
        final Set<String> groups = new TreeSet<>();
        for (final Resource file : files("*")) {
            final Document document = new SAXReader().read(file.getInputStream());
            addAll(portlets, document, "//channel/@fname");
            addAll(
                    groups,
                    document,
                    "//*[local-name()='group' or local-name()='category' or"
                            + " local-name()='parent']/text()");
            addAll(groups, document, "//attribute[@mode]/@name");
        }
        for (final Resource file : files("portlet-definition")) {
            remove(portlets, file, "//*[local-name()='fname']");
        }
        for (final Resource file : files("group_membership")) {
            remove(groups, file, "/group/name");
        }
        for (final Resource file : files("pags-group")) {
            remove(groups, file, "/*/name");
        }
        assertEquals(BASE_PORTLETS, portlets);
        assertEquals(BASE_GROUPS, groups);
    }

    private static List<Resource> files(String directory) throws IOException {
        return List.of(
                new PathMatchingResourcePatternResolver()
                        .getResources("classpath*:" + TEMPLATE + directory + "/*.xml"));
    }

    private static void addAll(Set<String> names, Document document, String path) {
        names.addAll(select(document, path));
    }

    private static void remove(Set<String> names, Resource file, String path) throws Exception {
        final List<String> own = select(new SAXReader().read(file.getInputStream()), path);
        assertFalse(own.isEmpty(), file.getFilename());
        names.removeAll(own);
    }

    @SuppressWarnings("unchecked")
    private static List<String> select(Document document, String path) {
        return ((List<Node>) (List<?>) document.selectNodes(path))
                .stream()
                        .map(node -> node.getText().trim())
                        .filter(text -> !text.isEmpty())
                        .collect(Collectors.toList());
    }

    private static class ContactLayout extends ByteArrayResource {
        ContactLayout() {
            super(
                    ("<layout script='classpath://org/jasig/portal/io/import-layout_v3-2.crn'"
                                    + " username=\"${tenant.attributesMap['adminContactUsername']}\"/>")
                            .getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public String getFilename() {
            return "contact.layout.xml";
        }

        @Override
        public URL getURL() throws IOException {
            return new URL("file:/contact.layout.xml");
        }
    }
}
