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
package org.apereo.portal.security.xslt;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.io.StringWriter;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import org.apache.commons.io.IOUtils;
import org.apache.commons.logging.LogFactory;
import org.apereo.portal.xml.ResourceLoaderURIResolver;
import org.custommonkey.xmlunit.Diff;
import org.custommonkey.xmlunit.XMLUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassRelativeResourceLoader;
import org.springframework.util.xml.SimpleTransformErrorListener;

/** */
public class XalanGroupMembershipHelperTest {
    protected final Logger logger = LoggerFactory.getLogger(getClass());

    private TransformerFactory tFactory;
    private StreamSource xmlSource;

    @BeforeEach
    public void setup() throws Exception {
        final ResourceLoaderURIResolver resolver =
                new ResourceLoaderURIResolver(new ClassRelativeResourceLoader(getClass()));

        this.tFactory = TransformerFactory.newInstance();
        this.tFactory.setURIResolver(resolver);
        this.tFactory.setErrorListener(
                new SimpleTransformErrorListener(LogFactory.getLog(getClass())));

        this.xmlSource = new StreamSource(this.getClass().getResourceAsStream("test.xml"));
    }

    @Test
    public void testIsUserDeepMemberOf() throws Exception {
        final IXalanGroupMembershipHelper helperBean = mock(IXalanGroupMembershipHelper.class);

        when(helperBean.isChannelDeepMemberOf("fnameValue", "local.1")).thenReturn(true);
        when(helperBean.isChannelDeepMemberOf("fnameValue", "local.2")).thenReturn(false);
        when(helperBean.isUserDeepMemberOfGroupName("testUser", "Fragment Owners"))
                .thenReturn(true);

        XalanGroupMembershipHelper helper = new XalanGroupMembershipHelper();
        helper.setGroupMembershipHelper(helperBean);

        // set up configuration in the transformer impl
        final StringWriter resultWriter = new StringWriter();

        final InputStream xslStream =
                this.getClass().getResourceAsStream("groupMembershipTest.xsl");
        final StreamSource xslSource = new StreamSource(xslStream);
        final Transformer transformer = tFactory.newTransformer(xslSource);

        transformer.setParameter("USER_ID", "testUser");

        transformer.transform(xmlSource, new StreamResult(resultWriter));

        final String result = resultWriter.getBuffer().toString();
        logger.debug(result);

        final String expected =
                IOUtils.toString(this.getClass().getResourceAsStream("groupMemebershipResult.xml"));

        XMLUnit.setIgnoreWhitespace(true);
        Diff d = new Diff(expected, result);
        assertTrue(d.similar(), "Transformation result differs from what's expected" + d);

        verify(helperBean).isChannelDeepMemberOf("fnameValue", "local.1");
        verify(helperBean).isChannelDeepMemberOf("fnameValue", "local.2");
        verify(helperBean).isUserDeepMemberOfGroupName("testUser", "Fragment Owners");
        verifyNoMoreInteractions(helperBean);
    }
}
