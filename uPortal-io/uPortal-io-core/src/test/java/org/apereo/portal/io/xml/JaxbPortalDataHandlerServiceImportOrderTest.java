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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.xml.namespace.QName;
import javax.xml.stream.XMLEventReader;
import javax.xml.stream.XMLStreamException;
import javax.xml.transform.Source;
import javax.xml.transform.stax.StAXSource;
import org.apereo.portal.xml.XmlUtilitiesImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.oxm.Unmarshaller;

/** Database ids follow the order of the import, so it must not depend on the file system. */
public class JaxbPortalDataHandlerServiceImportOrderTest {

    private static final PortalDataKey KEY = new PortalDataKey(new QName("item"), null, null);

    @TempDir public File folder;
    @TempDir public File logFolder;

    // One thread, as the portal's pool has until its queue is full
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<Object> imported = Collections.synchronizedList(new ArrayList<>());
    private final JaxbPortalDataHandlerService service = new JaxbPortalDataHandlerService();

    @BeforeEach
    public void setUp() {
        final IPortalDataType dataType = mock(IPortalDataType.class);
        when(dataType.getDataKeyImportOrder()).thenReturn(Collections.singletonList(KEY));
        when(dataType.postProcessPortalDataKey(any(), any(), any()))
                .thenReturn(Collections.singleton(KEY));

        service.setXmlUtilities(new XmlUtilitiesImpl());
        service.setImportExportThreadPool(executor);
        service.setDataTypeImportOrder(Collections.singletonList(dataType));
        service.setDataFileIncludes(Collections.singleton("**/*.xml"));
        service.setDataImporters(Collections.singleton(new RecordingImporter()));
        service.init();
    }

    @AfterEach
    public void stopExecutor() {
        executor.shutdownNow();
    }

    @Test
    public void importsTheFilesOfATypeInTheOrderOfTheirPaths() throws IOException {
        final List<String> paths = new ArrayList<>();
        for (int i = 10; i < 30; i++) {
            paths.add("a/" + i + ".xml");
            paths.add("b/" + i + ".xml");
        }
        final List<String> creationOrder = new ArrayList<>(paths);
        Collections.shuffle(creationOrder, new Random(1));
        for (final String path : creationOrder) {
            final File file = new File(folder, path);
            Files.createDirectories(file.getParentFile().toPath());
            Files.write(
                    file.toPath(), ("<item>" + path + "</item>").getBytes(StandardCharsets.UTF_8));
        }

        final IPortalDataHandlerService.BatchImportOptions options =
                new IPortalDataHandlerService.BatchImportOptions();
        options.setLogDirectoryParent(logFolder);
        service.importDataDirectory(folder, null, options);

        Collections.sort(paths);
        assertEquals(paths, imported);
    }

    /** Records the text of each imported file. */
    private final class RecordingImporter implements IDataImporter<Object> {
        @Override
        public Set<PortalDataKey> getImportDataKeys() {
            return Collections.singleton(KEY);
        }

        @Override
        public void importData(Object data) {
            imported.add(data);
        }

        @Override
        public Unmarshaller getUnmarshaller() {
            return new Unmarshaller() {
                @Override
                public boolean supports(Class<?> type) {
                    return true;
                }

                @Override
                public Object unmarshal(Source source) throws IOException {
                    try {
                        final XMLEventReader reader = ((StAXSource) source).getXMLEventReader();
                        while (!reader.peek().isCharacters()) {
                            reader.nextEvent();
                        }
                        return reader.nextEvent().asCharacters().getData();
                    } catch (XMLStreamException e) {
                        throw new IOException(e);
                    }
                }
            };
        }
    }
}
