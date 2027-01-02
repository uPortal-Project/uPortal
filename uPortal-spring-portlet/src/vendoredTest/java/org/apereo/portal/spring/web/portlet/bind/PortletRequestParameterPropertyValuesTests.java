/*
 * Copyright 2002-2015 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
// Changed by uPortal (see uPortal-spring-portlet/README.md)

package org.apereo.portal.spring.web.portlet.bind;

import org.junit.jupiter.api.Test;

import org.apereo.portal.spring.mock.web.portlet.MockPortletRequest;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author Mark Fisher
 */
public class PortletRequestParameterPropertyValuesTests {

	private final MockPortletRequest request = new MockPortletRequest();

	@Test
	public void withNoParams() {
		PortletRequestParameterPropertyValues pvs = new PortletRequestParameterPropertyValues(request);
		assertTrue(pvs.getPropertyValues().length == 0, "Should not have any property values");
	}

	@Test
	public void withNoPrefix() {
		request.addParameter("param", "value");
		PortletRequestParameterPropertyValues pvs = new PortletRequestParameterPropertyValues(request);
		assertEquals("value", pvs.getPropertyValue("param").getValue());
	}

	@Test
	public void withPrefix() {
		request.addParameter("test_param", "value");
		PortletRequestParameterPropertyValues pvs = new PortletRequestParameterPropertyValues(request, "test");
		assertTrue(pvs.contains("param"));
		assertFalse(pvs.contains("test_param"));
		assertEquals("value", pvs.getPropertyValue("param").getValue());
	}

	@Test
	public void withPrefixAndOverridingSeparator() {
		request.addParameter("test.param", "value");
		request.addParameter("test_another", "anotherValue");
		request.addParameter("some.other", "someValue");
		PortletRequestParameterPropertyValues pvs = new PortletRequestParameterPropertyValues(request, "test", ".");
		assertFalse(pvs.contains("test.param"));
		assertFalse(pvs.contains("test_another"));
		assertFalse(pvs.contains("some.other"));
		assertFalse(pvs.contains("another"));
		assertFalse(pvs.contains("other"));
		assertTrue(pvs.contains("param"));
		assertEquals("value", pvs.getPropertyValue("param").getValue());
	}

}
