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
package org.apereo.portal.groups.grouper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import edu.internet2.middleware.grouperClient.ws.GcWebServiceError;
import edu.internet2.middleware.grouperClient.ws.beans.WsGetGroupsResult;
import edu.internet2.middleware.grouperClient.ws.beans.WsGetGroupsResults;
import edu.internet2.middleware.grouperClient.ws.beans.WsResultMeta;
import java.util.Collections;
import java.util.Set;
import org.apereo.portal.utils.SourceFailures;
import org.junit.jupiter.api.Test;

public class GrouperEntityGroupStoreFailureTest {

    @Test
    public void notesAnErrorButNotAnUnknownPerson() {
        assertEquals(
                Collections.singleton("Grouper"),
                failuresOf(new RuntimeException("Connection refused")));
        assertEquals(Collections.singleton("Grouper"), failuresOf(answer("EXCEPTION")));
        assertEquals(Collections.emptySet(), failuresOf(answer("SUBJECT_NOT_FOUND")));
    }

    private static Set<String> failuresOf(Exception e) {
        try (SourceFailures.Recorder failures = SourceFailures.record()) {
            GrouperEntityGroupStore.noteFailure(e);
            return failures.getSources();
        }
    }

    private static Exception answer(String resultCode) {
        final WsResultMeta metadata = new WsResultMeta();
        metadata.setResultCode(resultCode);
        final WsGetGroupsResult result = new WsGetGroupsResult();
        result.setResultMetadata(metadata);
        final WsGetGroupsResults results = new WsGetGroupsResults();
        results.setResults(new WsGetGroupsResult[] {result});
        return new GcWebServiceError(results, "Bad response");
    }
}
