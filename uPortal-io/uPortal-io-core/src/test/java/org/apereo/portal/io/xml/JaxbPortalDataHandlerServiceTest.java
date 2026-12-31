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
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.commons.compress.archivers.jar.JarArchiveEntry;
import org.apache.commons.compress.archivers.jar.JarArchiveOutputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream;
import org.apache.tika.mime.MediaType;
import org.junit.jupiter.api.Test;

public class JaxbPortalDataHandlerServiceTest {

    private final JaxbPortalDataHandlerService service = new JaxbPortalDataHandlerService();

    private MediaType invokeGetMediaType(byte[] data, String filename) throws Exception {
        try (final BufferedInputStream stream =
                new BufferedInputStream(new ByteArrayInputStream(data))) {
            stream.mark(data.length);
            return service.getMediaType(stream, filename);
        }
    }

    @Test
    public void testGetMediaTypeXml() throws Exception {
        final byte[] xml =
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?><root/>"
                        .getBytes(StandardCharsets.UTF_8);
        assertEquals(MediaType.APPLICATION_XML, invokeGetMediaType(xml, "test.xml"));
    }

    @Test
    public void testGetMediaTypeZip() throws Exception {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("test.xml"));
            zos.write("<root/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        assertEquals(MediaType.APPLICATION_ZIP, invokeGetMediaType(baos.toByteArray(), "test.zip"));
    }

    @Test
    public void testGetMediaTypeJar() throws Exception {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (JarArchiveOutputStream jos = new JarArchiveOutputStream(baos)) {
            final byte[] content = "Manifest-Version: 1.0\n".getBytes(StandardCharsets.UTF_8);
            final JarArchiveEntry entry = new JarArchiveEntry("META-INF/MANIFEST.MF");
            entry.setSize(content.length);
            jos.putArchiveEntry(entry);
            jos.write(content);
            jos.closeArchiveEntry();
        }
        assertEquals(
                MediaType.application("java-archive"),
                invokeGetMediaType(baos.toByteArray(), "test.jar"));
    }

    @Test
    public void testGetMediaTypeGzip() throws Exception {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (GzipCompressorOutputStream gzos = new GzipCompressorOutputStream(baos);
                TarArchiveOutputStream tos = new TarArchiveOutputStream(gzos)) {
            final byte[] content = "<root/>".getBytes(StandardCharsets.UTF_8);
            final TarArchiveEntry entry = new TarArchiveEntry("test.xml");
            entry.setSize(content.length);
            tos.putArchiveEntry(entry);
            tos.write(content);
            tos.closeArchiveEntry();
        }
        assertEquals(
                MediaType.application("gzip"),
                invokeGetMediaType(baos.toByteArray(), "test.tar.gz"));
    }

    @Test
    public void testGetMediaTypeXz() throws Exception {
        final byte[] xz = {(byte) 0xFD, '7', 'z', 'X', 'Z', 0, 0, 4};
        for (String name : new String[] {null, "test", "test.xml", "test.zip", "test.tar.xz"}) {
            assertEquals(MediaType.application("x-xz"), invokeGetMediaType(xz, name), name);
        }
    }

    @Test
    public void testGetMediaTypePack200() throws Exception {
        final byte[] pack200 = {(byte) 0xCA, (byte) 0xFE, (byte) 0xD0, 0x0D, 7, 0, (byte) 0x96, 1};
        assertEquals(
                MediaType.application("x-java-pack200"), invokeGetMediaType(pack200, "test.pack"));
    }

    @Test
    public void testGetMediaTypeIoExceptionRethrows() {
        final InputStream throwing =
                new InputStream() {
                    @Override
                    public int read() throws IOException {
                        throw new IOException("simulated read failure");
                    }
                };
        try (final BufferedInputStream stream = new BufferedInputStream(throwing)) {
            stream.mark(1);
            assertThrows(IOException.class, () -> service.getMediaType(stream, "test.xml"));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
