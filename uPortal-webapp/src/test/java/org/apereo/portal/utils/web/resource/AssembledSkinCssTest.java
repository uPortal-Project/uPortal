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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** The build joins Bootstrap's CSS and the skin's, and makes Bootstrap's rem lengths larger. */
public class AssembledSkinCssTest {

    private static final Path SKIN_WEBAPP = Path.of("build/generated-sources/skin/main/webapp");
    private static final Pattern CONDITION = Pattern.compile("@(?:media|container)[^{]*");

    private static List<String> conditions(String css) {
        return CONDITION.matcher(css).results().map(MatchResult::group).toList();
    }

    /** A rem in a condition is always the browser's 16px, so the build must not change it. */
    @Test
    public void bootstrapKeepsItsBreakpointsAndGetsLargerLengths() throws IOException {
        final String bootstrap =
                Files.readString(
                        SKIN_WEBAPP.resolve("webjars/bootstrap/dist/css/bootstrap.min.css"));
        final String skin =
                Files.readString(SKIN_WEBAPP.resolve("media/skins/respondr/defaultSkin.css"));

        final List<String> expected = conditions(bootstrap);
        assertTrue(expected.contains("@media (width>=1024px)"), expected.toString());
        assertEquals(expected, conditions(skin).subList(0, expected.size()));

        assertTrue(bootstrap.contains(".p-5{padding:1rem}"));
        assertTrue(skin.contains(".p-5{padding:1.4rem}"));
    }
}
