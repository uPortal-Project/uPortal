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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

public class DraftsTest {

    private final Drafts drafts = new Drafts();
    private final MockHttpSession session = new MockHttpSession();

    @Test
    public void keepsEachDraftByItself() {
        final String first = drafts.add(session, new ArrayList<>(List.of("a")));
        final String second = drafts.add(session, new ArrayList<>(List.of("b")));

        drafts.change(session, first, ArrayList.class, draft -> draft.add("c"));

        assertEquals(List.of("a", "c"), drafts.get(session, first, ArrayList.class));
        assertEquals(List.of("b"), drafts.get(session, second, ArrayList.class));
    }

    @Test
    public void forgetsTheOldestDraft() {
        final String oldest = drafts.add(session, "oldest");
        final String next = drafts.add(session, "next");
        for (int i = 1; i < Drafts.MAX_DRAFTS; i++) {
            drafts.add(session, "draft " + i);
        }

        assertGone(oldest);
        assertEquals("next", drafts.get(session, next, String.class));
    }

    @Test
    public void refusesADraftOfAnotherKindOrSession() {
        final String id = drafts.add(session, "text");

        assertThrows(Drafts.DraftGoneException.class, () -> drafts.get(session, id, Integer.class));
        assertThrows(
                Drafts.DraftGoneException.class,
                () -> drafts.get(new MockHttpSession(), id, String.class));
        drafts.remove(session, id);
        assertGone(id);
    }

    private void assertGone(String id) {
        assertThrows(Drafts.DraftGoneException.class, () -> drafts.get(session, id, String.class));
    }
}
