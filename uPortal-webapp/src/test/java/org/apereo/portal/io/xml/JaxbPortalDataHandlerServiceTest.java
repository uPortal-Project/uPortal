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
package org.apereo.portal.io.xml;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableList.Builder;
import com.google.common.collect.ImmutableSet;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import javax.xml.transform.Source;
import javax.xml.transform.Templates;
import javax.xml.transform.TransformerConfigurationException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamSource;
import org.apereo.portal.io.xml.entitytype.EntityTypePortalDataType;
import org.apereo.portal.io.xml.user.ExternalUser;
import org.apereo.portal.io.xml.user.UserPortalDataType;
import org.apereo.portal.xml.XmlUtilities;
import org.apereo.portal.xml.XmlUtilitiesImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.oxm.Marshaller;
import org.springframework.oxm.Unmarshaller;
import org.springframework.oxm.jaxb.Jaxb2Marshaller;
import org.springframework.scheduling.concurrent.ThreadPoolExecutorFactoryBean;

/** */
@ExtendWith(MockitoExtension.class)
public class JaxbPortalDataHandlerServiceTest {
    @InjectMocks
    private JaxbPortalDataHandlerService dataImportExportService =
            new JaxbPortalDataHandlerService();

    private XmlUtilities xmlUtilities;

    @Mock private ResourceLoader resourceLoader;
    private ExecutorService threadPoolExecutor;

    @TempDir public File tempFolder;

    @BeforeEach
    public void setup() throws Exception {
        xmlUtilities =
                new XmlUtilitiesImpl() {
                    @Override
                    public Templates getTemplates(Resource stylesheet)
                            throws TransformerConfigurationException, IOException {
                        final TransformerFactory transformerFactory =
                                TransformerFactory.newInstance();
                        return transformerFactory.newTemplates(
                                new StreamSource(stylesheet.getInputStream()));
                    }
                };

        dataImportExportService.setXmlUtilities(xmlUtilities);

        final ThreadPoolExecutorFactoryBean threadPoolExecutorFactoryBean =
                new ThreadPoolExecutorFactoryBean();
        threadPoolExecutorFactoryBean.setCorePoolSize(0);
        threadPoolExecutorFactoryBean.setMaxPoolSize(20);
        threadPoolExecutorFactoryBean.setQueueCapacity(20);
        threadPoolExecutorFactoryBean.setThreadGroupName("uPortal-ImportExportThreadGroup");
        threadPoolExecutorFactoryBean.setThreadNamePrefix("uPortal-ImportExport-");
        threadPoolExecutorFactoryBean.setThreadPriority(5);
        threadPoolExecutorFactoryBean.setKeepAliveSeconds(30);
        threadPoolExecutorFactoryBean.setDaemon(true);
        threadPoolExecutorFactoryBean.setAllowCoreThreadTimeOut(true);
        threadPoolExecutorFactoryBean.setRejectedExecutionHandler(
                new ThreadPoolExecutor.CallerRunsPolicy());
        threadPoolExecutorFactoryBean.afterPropertiesSet();

        threadPoolExecutor = threadPoolExecutorFactoryBean.getObject();
        this.dataImportExportService.setImportExportThreadPool(threadPoolExecutor);

        dataImportExportService.setDataFileIncludes(
                ImmutableSet.of(
                        "**/*.xml",
                        "**/*.entity-type",
                        "**/*.template-user",
                        "**/*.user",
                        "**/*.group",
                        "**/*.group_membership",
                        "**/*.membership",
                        "**/*.portlet-type",
                        "**/*.channel-type",
                        "**/*.portlet",
                        "**/*.channel",
                        "**/*.permission",
                        "**/*.permission_set",
                        "**/*.permission_owner",
                        "**/*.profile",
                        "**/*.fragment-layout",
                        "**/*.layout",
                        "**/*.fragment-definition"));

        dataImportExportService.setDataTypeImportOrder(getPortalDataTypes());
    }

    protected List<IPortalDataType> getPortalDataTypes() {
        return ImmutableList.<IPortalDataType>of(
                new org.apereo.portal.io.xml.entitytype.EntityTypePortalDataType(),
                new org.apereo.portal.io.xml.ssd.StylesheetDescriptorPortalDataType(),
                new org.apereo.portal.io.xml.user.UserPortalDataType(),
                new org.apereo.portal.io.xml.group.GroupPortalDataType(),
                new org.apereo.portal.io.xml.group.GroupMembershipPortalDataType(),
                new org.apereo.portal.io.xml.group.MembershipPortalDataType(),
                new org.apereo.portal.io.xml.portlettype.PortletTypePortalDataType(),
                new org.apereo.portal.io.xml.portlet.PortletPortalDataType(),
                new org.apereo.portal.io.xml.permission.PermissionPortalDataType(),
                new org.apereo.portal.io.xml.permission.PermissionSetPortalDataType(),
                new org.apereo.portal.io.xml.permission.PermissionOwnerPortalDataType(),
                new org.apereo.portal.io.xml.layout.ProfilePortalDataType(),
                new org.apereo.portal.io.xml.layout.LayoutPortalDataType(),
                new org.apereo.portal.io.xml.dlm.FragmentDefinitionPortalDataType());
    }

    private interface MockDataImporterSetup {
        void setup(IPortalDataType dataType, IDataImporter<? extends Object> dataImporter);
    }

    protected List<IDataImporter<? extends Object>> setupAllImporters(
            MockDataImporterSetup setupCallback) {
        final Builder<IDataImporter<? extends Object>> importersBuilder = ImmutableList.builder();

        for (final IPortalDataType portalDataType : getPortalDataTypes()) {

            final IDataImporter importer = mock(IDataImporter.class);
            when(importer.getImportDataKeys())
                    .thenReturn(new HashSet<>(portalDataType.getDataKeyImportOrder()));
            if (setupCallback != null) {
                setupCallback.setup(portalDataType, importer);
            }
            importersBuilder.add(importer);
        }

        return importersBuilder.build();
    }

    @AfterEach
    public void teardown() {
        threadPoolExecutor.shutdown();
    }

    @Test
    public void testUpgradeThenImport() throws Exception {
        final ClassPathResource importDataResource =
                new ClassPathResource("/org/apereo/portal/io/xml/user/test_3-2.user.xml");
        when(resourceLoader.getResource(
                        "classpath:/org/apereo/portal/io/xml/user/test_3-2.user.xml"))
                .thenReturn(importDataResource);

        final ClassPathResource xslResource =
                new ClassPathResource("/org/apereo/portal/io/xml/user/upgrade-user_3-2.xsl");
        final IDataUpgrader xsltDataUpgrader =
                createXsltDataUpgrader(xslResource, UserPortalDataType.IMPORT_32_DATA_KEY);
        dataImportExportService.setDataUpgraders(Arrays.asList(xsltDataUpgrader));

        final Jaxb2Marshaller userJaxb2Marshaller = new Jaxb2Marshaller();
        userJaxb2Marshaller.setContextPath("org.apereo.portal.io.xml.user");
        userJaxb2Marshaller.afterPropertiesSet();

        final IDataImporter<ExternalUser> userDataImporter = mock(IDataImporter.class);
        when(userDataImporter.getImportDataKeys())
                .thenReturn(Collections.singleton(UserPortalDataType.IMPORT_40_DATA_KEY));
        when(userDataImporter.getUnmarshaller()).thenReturn(userJaxb2Marshaller);

        Collection<IDataImporter<?>> dataImporters = new LinkedList<IDataImporter<?>>();
        dataImporters.add(userDataImporter);
        dataImportExportService.setDataImporters(dataImporters);
        dataImportExportService.init();

        final Resource resource =
                resourceLoader.getResource(
                        "classpath:/org/apereo/portal/io/xml/user/test_3-2.user.xml");
        dataImportExportService.importData(resource);

        final ArgumentCaptor<ExternalUser> userArgumentCaptor =
                ArgumentCaptor.forClass(ExternalUser.class);
        verify(userDataImporter).importData(userArgumentCaptor.capture());
        final ExternalUser externalUser = userArgumentCaptor.getValue();
        assertNotNull(externalUser);
        assertEquals("student", externalUser.getUsername());
        assertEquals("defaultTemplateUser", externalUser.getDefaultUser());
        assertEquals("(MD5)mhmjKvf2F3gPizS9DrA+CsFmqj74oTSb", externalUser.getPassword());
        assertNull(externalUser.getLastPasswordChange());
    }

    @Test
    public void exportOfATypeGoesOnAfterAnotherTypeFailed() throws Exception {
        final IDataExporter<Object> broken = exporter(new EntityTypePortalDataType(), "a", "b");
        when(broken.exportData(any())).thenThrow(new IllegalStateException("no request"));
        final IDataExporter<Object> working = exporter(new UserPortalDataType(), "zoe");
        when(working.exportData("zoe")).thenReturn("zoe");
        when(working.getMarshaller()).thenReturn(mock(Marshaller.class));
        when(working.getFileName("zoe")).thenReturn("zoe");
        this.dataImportExportService.setDataExporters(Arrays.asList(broken, working));
        this.dataImportExportService.init();
        final String brokenType = broken.getPortalDataType().getTypeId();
        final String workingType = working.getPortalDataType().getTypeId();
        final File directory =
                Files.createDirectory(tempFolder.toPath().resolve("export")).toFile();

        final RuntimeException failure =
                assertThrows(
                        RuntimeException.class,
                        () ->
                                this.dataImportExportService.exportAllDataOfType(
                                        ImmutableSet.of(brokenType, workingType),
                                        directory,
                                        new IPortalDataHandlerService.BatchExportOptions()
                                                .setLogDirectoryParent(
                                                        Files.createDirectory(
                                                                        tempFolder
                                                                                .toPath()
                                                                                .resolve(
                                                                                        "exportLog"))
                                                                .toFile())));

        assertTrue(
                failure.getMessage().startsWith("2 " + brokenType + " entities failed"),
                failure.getMessage());
        final File exported =
                new File(new File(directory, workingType), "zoe." + workingType + ".xml");
        assertTrue(exported.exists(), exported.toString());
    }

    @SuppressWarnings("unchecked")
    private static IDataExporter<Object> exporter(IPortalDataType type, String... ids) {
        final IDataExporter<Object> exporter = mock(IDataExporter.class);
        when(exporter.getPortalDataType()).thenReturn(type);
        final List<IPortalData> data = new LinkedList<>();
        for (final String id : ids) {
            data.add(new SimpleStringPortalData(id, null, null));
        }
        doReturn(data).when(exporter).getPortalData();
        return exporter;
    }

    @Test
    public void testImportJarArchive() throws Exception {
        final Unmarshaller unmarshaller = mock(Unmarshaller.class);

        final List<IDataImporter<? extends Object>> importers =
                setupAllImporters(
                        new MockDataImporterSetup() {
                            @Override
                            public void setup(
                                    IPortalDataType dataType,
                                    IDataImporter<? extends Object> dataImporter) {
                                lenient()
                                        .when(dataImporter.getUnmarshaller())
                                        .thenReturn(unmarshaller);
                            }
                        });

        this.dataImportExportService.setDataImporters(importers);
        dataImportExportService.init();

        final Resource archiveResource =
                new ClassPathResource("/org/apereo/portal/io/xml/import_archive.jar");

        final IPortalDataHandlerService.BatchImportOptions options =
                new IPortalDataHandlerService.BatchImportOptions();
        options.setLogDirectoryParent(
                Files.createDirectory(tempFolder.toPath().resolve("jarArchiveImport")).toFile());

        this.dataImportExportService.importDataArchive(archiveResource, options);

        verify(unmarshaller, times(16)).unmarshal(any(Source.class));
    }

    @Test
    public void testImportZipArchive() throws Exception {
        final Unmarshaller unmarshaller = mock(Unmarshaller.class);

        final List<IDataImporter<? extends Object>> importers =
                setupAllImporters(
                        new MockDataImporterSetup() {
                            @Override
                            public void setup(
                                    IPortalDataType dataType,
                                    IDataImporter<? extends Object> dataImporter) {
                                lenient()
                                        .when(dataImporter.getUnmarshaller())
                                        .thenReturn(unmarshaller);
                            }
                        });

        this.dataImportExportService.setDataImporters(importers);
        dataImportExportService.init();

        final Resource archiveResource =
                new ClassPathResource("/org/apereo/portal/io/xml/import_archive.zip");

        final IPortalDataHandlerService.BatchImportOptions options =
                new IPortalDataHandlerService.BatchImportOptions();
        options.setLogDirectoryParent(
                Files.createDirectory(tempFolder.toPath().resolve("zipArchiveImport")).toFile());

        this.dataImportExportService.importDataArchive(archiveResource, options);

        verify(unmarshaller, times(16)).unmarshal(any(Source.class));
    }

    @Test
    public void testImportTarGzipArchive() throws Exception {
        final Unmarshaller unmarshaller = mock(Unmarshaller.class);

        final List<IDataImporter<? extends Object>> importers =
                setupAllImporters(
                        new MockDataImporterSetup() {
                            @Override
                            public void setup(
                                    IPortalDataType dataType,
                                    IDataImporter<? extends Object> dataImporter) {
                                lenient()
                                        .when(dataImporter.getUnmarshaller())
                                        .thenReturn(unmarshaller);
                            }
                        });

        this.dataImportExportService.setDataImporters(importers);
        dataImportExportService.init();

        final Resource archiveResource =
                new ClassPathResource("/org/apereo/portal/io/xml/import_archive.tar.gz");

        final IPortalDataHandlerService.BatchImportOptions options =
                new IPortalDataHandlerService.BatchImportOptions();
        options.setLogDirectoryParent(
                Files.createDirectory(tempFolder.toPath().resolve("targzipArchiveImport"))
                        .toFile());

        this.dataImportExportService.importDataArchive(archiveResource, options);

        verify(unmarshaller, times(16)).unmarshal(any(Source.class));
    }

    @Test
    public void testImportTGZArchive() throws Exception {
        final Unmarshaller unmarshaller = mock(Unmarshaller.class);

        final List<IDataImporter<? extends Object>> importers =
                setupAllImporters(
                        new MockDataImporterSetup() {
                            @Override
                            public void setup(
                                    IPortalDataType dataType,
                                    IDataImporter<? extends Object> dataImporter) {
                                lenient()
                                        .when(dataImporter.getUnmarshaller())
                                        .thenReturn(unmarshaller);
                            }
                        });

        this.dataImportExportService.setDataImporters(importers);
        dataImportExportService.init();

        final Resource archiveResource =
                new ClassPathResource("/org/apereo/portal/io/xml/import_archive.tgz");

        final IPortalDataHandlerService.BatchImportOptions options =
                new IPortalDataHandlerService.BatchImportOptions();
        options.setLogDirectoryParent(
                Files.createDirectory(tempFolder.toPath().resolve("tgzArchiveImport")).toFile());

        this.dataImportExportService.importDataArchive(archiveResource, options);

        verify(unmarshaller, times(16)).unmarshal(any(Source.class));
    }

    /** GNU tar, the tar of Linux, has a format of its own */
    @Test
    public void testImportGnuTarGzipArchive() throws Exception {
        assertImportsArchive("import_archive_gnu.tar.gz");
    }

    @Test
    public void testImportGnuTarArchive() throws Exception {
        assertImportsArchive("import_archive_gnu.tar");
    }

    @Test
    public void testImportTarBzip2Archive() throws Exception {
        assertImportsArchive("import_archive.tar.bz2");
    }

    @Test
    public void testImportCpioArchive() throws Exception {
        assertImportsArchive("import_archive.cpio");
    }

    @Test
    public void testImportArArchive() throws Exception {
        assertImportsArchive("import_archive.ar");
    }

    private void assertImportsArchive(String fileName) throws Exception {
        final Unmarshaller unmarshaller = mock(Unmarshaller.class);
        this.dataImportExportService.setDataImporters(
                setupAllImporters(
                        (dataType, dataImporter) ->
                                lenient()
                                        .when(dataImporter.getUnmarshaller())
                                        .thenReturn(unmarshaller)));
        dataImportExportService.init();
        final IPortalDataHandlerService.BatchImportOptions options =
                new IPortalDataHandlerService.BatchImportOptions();
        options.setLogDirectoryParent(tempFolder);

        this.dataImportExportService.importDataArchive(
                new ClassPathResource("/org/apereo/portal/io/xml/" + fileName), options);

        // The archive has 17 files. getPortalDataTypes has no type for defaultTemplateUser.user.xml
        verify(unmarshaller, times(16)).unmarshal(any(Source.class));
    }

    protected IDataUpgrader createXsltDataUpgrader(
            final ClassPathResource xslResource, final PortalDataKey dataKey) throws Exception {
        final XsltDataUpgrader xsltDataUpgrader = new XsltDataUpgrader();
        xsltDataUpgrader.setPortalDataKey(dataKey);
        xsltDataUpgrader.setXslResource(xslResource);
        xsltDataUpgrader.setXmlUtilities(xmlUtilities);

        return xsltDataUpgrader;
    }
}
