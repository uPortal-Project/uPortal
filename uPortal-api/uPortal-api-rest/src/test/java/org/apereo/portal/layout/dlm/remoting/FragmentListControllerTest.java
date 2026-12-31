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
package org.apereo.portal.layout.dlm.remoting;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.Collections;
import org.apereo.portal.InvalidInputException;
import org.apereo.portal.layout.dlm.FragmentOverview;
import org.apereo.portal.security.AdminEvaluator;
import org.apereo.portal.security.IPerson;
import org.apereo.portal.security.IPersonManager;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

public class FragmentListControllerTest {

    @Test
    public void rejectsAnUnknownSort() throws Exception {
        final IPersonManager personManager = mock(IPersonManager.class);
        when(personManager.getPerson(any())).thenReturn(mock(IPerson.class));
        final FragmentOverview fragmentOverview = mock(FragmentOverview.class);
        when(fragmentOverview.getFragments()).thenReturn(Collections.emptyList());

        final FragmentListController controller = new FragmentListController();
        controller.setPersonManager(personManager);
        controller.setFragmentOverview(fragmentOverview);

        try (MockedStatic<AdminEvaluator> admin = mockStatic(AdminEvaluator.class)) {
            admin.when(() -> AdminEvaluator.isAdmin(any(IPerson.class))).thenReturn(true);
            assertThrows(
                    InvalidInputException.class,
                    () -> controller.listFragments(new MockHttpServletRequest(), "nonsense"));
        }
    }
}
