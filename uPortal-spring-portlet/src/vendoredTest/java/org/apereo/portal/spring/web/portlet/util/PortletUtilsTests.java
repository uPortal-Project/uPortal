/*
 * Copyright 2002-2014 the original author or authors.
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

package org.apereo.portal.spring.web.portlet.util;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import javax.portlet.PortletContext;
import javax.portlet.PortletRequest;
import javax.portlet.PortletSession;

import org.junit.jupiter.api.Test;

import org.apereo.portal.spring.mock.web.portlet.MockActionRequest;
import org.apereo.portal.spring.mock.web.portlet.MockActionResponse;
import org.apereo.portal.spring.mock.web.portlet.MockPortletContext;
import org.apereo.portal.spring.mock.web.portlet.MockPortletRequest;
import org.apereo.portal.spring.mock.web.portlet.MockPortletSession;
import org.apereo.portal.spring.tests.sample.beans.ITestBean;
import org.apereo.portal.spring.tests.sample.beans.TestBean;
import org.springframework.web.util.WebUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.BDDMockito.*;

/**
 * @author Rick Evans
 * @author Chris Beams
 */
public final class PortletUtilsTests {

	@Test
	public void testGetTempDirWithNullPortletContext() throws Exception {
		assertThrows(IllegalArgumentException.class, () -> {
			PortletUtils.getTempDir(null);
		});
	}

	public void testGetTempDirSunnyDay() throws Exception {
		MockPortletContext ctx = new MockPortletContext();
		Object expectedTempDir = new File("doesn't exist but that's ok in the context of this test");
		ctx.setAttribute(WebUtils.TEMP_DIR_CONTEXT_ATTRIBUTE, expectedTempDir);
		assertSame(expectedTempDir, PortletUtils.getTempDir(ctx));
	}

	public void testGetRealPathInterpretsLocationAsRelativeToWebAppRootIfPathDoesNotBeginWithALeadingSlash() throws Exception {
		final String originalPath = "web/foo";
		final String expectedRealPath = "/" + originalPath;
		PortletContext ctx = mock(PortletContext.class);
		given(ctx.getRealPath(expectedRealPath)).willReturn(expectedRealPath);

		String actualRealPath = PortletUtils.getRealPath(ctx, originalPath);
		assertEquals(expectedRealPath, actualRealPath);

		verify(ctx);
	}

	@Test
	public void testGetRealPathWithNullPortletContext() throws Exception {
		assertThrows(IllegalArgumentException.class, () -> {
			PortletUtils.getRealPath(null, "/foo");
		});
	}

	@Test
	public void testGetRealPathWithNullPath() throws Exception {
		assertThrows(NullPointerException.class, () -> {
			PortletUtils.getRealPath(new MockPortletContext(), null);
		});
	}

	@Test
	public void testGetRealPathWithPathThatCannotBeResolvedToFile() throws Exception {
		assertThrows(FileNotFoundException.class, () -> {
			PortletUtils.getRealPath(new MockPortletContext() {
				@Override
				public String getRealPath(String path) {
					return null;
				}
			}, "/rubbish");
		});
	}

	@Test
	public void testPassAllParametersToRenderPhase() throws Exception {
		MockActionRequest request = new MockActionRequest();
		request.setParameter("William", "Baskerville");
		request.setParameter("Adso", "Melk");
		MockActionResponse response = new MockActionResponse();
		PortletUtils.passAllParametersToRenderPhase(request, response);
		assertEquals(request.getParameterMap().size(), response.getRenderParameterMap().size(),
				"The render parameters map is obviously not being populated with the request parameters.");
	}

	@Test
	public void testGetParametersStartingWith() throws Exception {
		final String targetPrefix = "francisan_";
		final String badKey = "dominican_Bernard";
		MockPortletRequest request = new MockPortletRequest();
		request.setParameter(targetPrefix + "William", "Baskerville");
		request.setParameter(targetPrefix + "Adso", "Melk");
		request.setParameter(badKey, "Gui");
		Map<?, ?> actualParameters = PortletUtils.getParametersStartingWith(request, targetPrefix);
		assertNotNull(actualParameters, "PortletUtils.getParametersStartingWith(..) must never return a null Map");
		assertEquals(2, actualParameters.size(), "Obviously not finding all of the correct parameters");
		assertTrue(actualParameters.containsKey("William"), "Obviously not finding all of the correct parameters");
		assertTrue(actualParameters.containsKey("Adso"), "Obviously not finding all of the correct parameters");
		assertFalse(actualParameters.containsKey(badKey),
				"Obviously not finding all of the correct parameters (is returning a parameter whose name does not start with the desired prefix");
	}

	@Test
	public void testGetParametersStartingWithUnpicksScalarParameterValues() throws Exception {
		final String targetPrefix = "francisan_";
		final String badKey = "dominican_Bernard";
		MockPortletRequest request = new MockPortletRequest();
		request.setParameter(targetPrefix + "William", "Baskerville");
		request.setParameter(targetPrefix + "Adso", new String[]{"Melk", "Of Melk"});
		request.setParameter(badKey, "Gui");
		Map<?, ?> actualParameters = PortletUtils.getParametersStartingWith(request, targetPrefix);
		assertNotNull(actualParameters, "PortletUtils.getParametersStartingWith(..) must never return a null Map");
		assertEquals(2, actualParameters.size(), "Obviously not finding all of the correct parameters");
		assertTrue(actualParameters.containsKey("William"), "Obviously not finding all of the correct parameters");
		assertEquals("Baskerville", actualParameters.get("William"),
				"Not picking scalar parameter value out correctly");
		assertTrue(actualParameters.containsKey("Adso"), "Obviously not finding all of the correct parameters");
		assertFalse(actualParameters.containsKey(badKey),
				"Obviously not finding all of the correct parameters (is returning a parameter whose name does not start with the desired prefix");
	}

	@Test
	public void testGetParametersStartingWithYieldsEverythingIfTargetPrefixIsNull() throws Exception {
		MockPortletRequest request = new MockPortletRequest();
		request.setParameter("William", "Baskerville");
		request.setParameter("Adso", "Melk");
		request.setParameter("dominican_Bernard", "Gui");
		Map<?, ?> actualParameters = PortletUtils.getParametersStartingWith(request, null);
		assertNotNull(actualParameters, "PortletUtils.getParametersStartingWith(..) must never return a null Map");
		assertEquals(request.getParameterMap().size(), actualParameters.size(), "Obviously not finding all of the correct parameters");
		assertTrue(actualParameters.containsKey("William"), "Obviously not finding all of the correct parameters");
		assertTrue(actualParameters.containsKey("Adso"), "Obviously not finding all of the correct parameters");
		assertTrue(actualParameters.containsKey("dominican_Bernard"), "Obviously not finding all of the correct parameters");
	}

	@Test
	public void testGetParametersStartingWithYieldsEverythingIfTargetPrefixIsTheEmptyString() throws Exception {
		MockPortletRequest request = new MockPortletRequest();
		request.setParameter("William", "Baskerville");
		request.setParameter("Adso", "Melk");
		request.setParameter("dominican_Bernard", "Gui");
		Map<?, ?> actualParameters = PortletUtils.getParametersStartingWith(request, "");
		assertNotNull(actualParameters, "PortletUtils.getParametersStartingWith(..) must never return a null Map");
		assertEquals(request.getParameterMap().size(), actualParameters.size(), "Obviously not finding all of the correct parameters");
		assertTrue(actualParameters.containsKey("William"), "Obviously not finding all of the correct parameters");
		assertTrue(actualParameters.containsKey("Adso"), "Obviously not finding all of the correct parameters");
		assertTrue(actualParameters.containsKey("dominican_Bernard"), "Obviously not finding all of the correct parameters");
	}

	@Test
	public void testGetParametersStartingWithYieldsEmptyNonNullMapWhenNoParamaterExistInRequest() throws Exception {
		MockPortletRequest request = new MockPortletRequest();
		Map<?, ?> actualParameters = PortletUtils.getParametersStartingWith(request, null);
		assertNotNull(actualParameters, "PortletUtils.getParametersStartingWith(..) must never return a null Map");
		assertEquals(request.getParameterMap().size(), actualParameters.size(),
				"Obviously finding some parameters from somewhere (incorrectly)");
	}

	@Test
	public void testGetSubmitParameterWithStraightNameMatch() throws Exception {
		final String targetSubmitParameter = "William";
		MockPortletRequest request = new MockPortletRequest();
		request.setParameter(targetSubmitParameter, "Baskerville");
		request.setParameter("Adso", "Melk");
		request.setParameter("dominican_Bernard", "Gui");
		String submitParameter = PortletUtils.getSubmitParameter(request, targetSubmitParameter);
		assertNotNull(submitParameter);
		assertEquals(targetSubmitParameter, submitParameter);
	}

	@Test
	public void testGetSubmitParameterWithPrefixedParameterMatch() throws Exception {
		final String bareParameterName = "William";
		final String targetParameterName = bareParameterName + WebUtils.SUBMIT_IMAGE_SUFFIXES[0];
		MockPortletRequest request = new MockPortletRequest();
		request.setParameter(targetParameterName, "Baskerville");
		request.setParameter("Adso", "Melk");
		String submitParameter = PortletUtils.getSubmitParameter(request, bareParameterName);
		assertNotNull(submitParameter);
		assertEquals(targetParameterName, submitParameter);
	}

	@Test
	public void testGetSubmitParameterWithNoParameterMatchJustReturnsNull() throws Exception {
		MockPortletRequest request = new MockPortletRequest();
		request.setParameter("Bill", "Baskerville");
		request.setParameter("Adso", "Melk");
		String submitParameter = PortletUtils.getSubmitParameter(request, "William");
		assertNull(submitParameter);
	}

	@Test
	public void testGetSubmitParameterWithNullRequest() throws Exception {
		assertThrows(IllegalArgumentException.class, () -> {
			final String targetSubmitParameter = "William";
			MockPortletRequest request = new MockPortletRequest();
			request.setParameter(targetSubmitParameter, "Baskerville");
			request.setParameter("Adso", "Melk");
			PortletUtils.getSubmitParameter(null, targetSubmitParameter);
		});
	}

	@Test
	public void testPassAllParametersToRenderPhaseDoesNotPropagateExceptionIfRedirectAlreadySentAtTimeOfCall() throws Exception {
		MockActionRequest request = new MockActionRequest();
		request.setParameter("William", "Baskerville");
		request.setParameter("Adso", "Melk");
		MockActionResponse response = new MockActionResponse() {
			@Override
			public void setRenderParameter(String key, String[] values) {
				throw new IllegalStateException();
			}
		};
		PortletUtils.passAllParametersToRenderPhase(request, response);
		assertEquals(0, response.getRenderParameterMap().size(),
				"The render parameters map must not be being populated with the request parameters (Action.sendRedirect(..) aleady called).");
	}

	@Test
	public void testClearAllRenderParameters() throws Exception {
		MockActionResponse response = new MockActionResponse();
		response.setRenderParameter("William", "Baskerville");
		response.setRenderParameter("Adso", "Melk");
		PortletUtils.clearAllRenderParameters(response);
		assertEquals(0, response.getRenderParameterMap().size(),
				"The render parameters map is obviously not being cleared out.");
	}

	@Test
	public void testClearAllRenderParametersDoesNotPropagateExceptionIfRedirectAlreadySentAtTimeOfCall() throws Exception {
		MockActionResponse response = new MockActionResponse() {
			@Override
			public void setRenderParameters(Map<String, String[]> parameters) {
				throw new IllegalStateException();
			}
		};
		response.setRenderParameter("William", "Baskerville");
		response.setRenderParameter("Adso", "Melk");
		PortletUtils.clearAllRenderParameters(response);
		assertEquals(2, response.getRenderParameterMap().size(),
				"The render parameters map must not be cleared if ActionResponse.sendRedirect() has been called (already).");
	}

	@Test
	public void testHasSubmitParameterWithStraightNameMatch() throws Exception {
		final String targetSubmitParameter = "William";
		MockPortletRequest request = new MockPortletRequest();
		request.setParameter(targetSubmitParameter, "Baskerville");
		request.setParameter("Adso", "Melk");
		request.setParameter("dominican_Bernard", "Gui");
		assertTrue(PortletUtils.hasSubmitParameter(request, targetSubmitParameter));
	}

	@Test
	public void testHasSubmitParameterWithPrefixedParameterMatch() throws Exception {
		final String bareParameterName = "William";
		final String targetParameterName = bareParameterName + WebUtils.SUBMIT_IMAGE_SUFFIXES[0];
		MockPortletRequest request = new MockPortletRequest();
		request.setParameter(targetParameterName, "Baskerville");
		request.setParameter("Adso", "Melk");
		assertTrue(PortletUtils.hasSubmitParameter(request, bareParameterName));
	}

	@Test
	public void testHasSubmitParameterWithNoParameterMatch() throws Exception {
		MockPortletRequest request = new MockPortletRequest();
		request.setParameter("Bill", "Baskerville");
		request.setParameter("Adso", "Melk");
		assertFalse(PortletUtils.hasSubmitParameter(request, "William"));
	}

	@Test
	public void testHasSubmitParameterWithNullRequest() throws Exception {
		assertThrows(IllegalArgumentException.class, () -> {
			PortletUtils.hasSubmitParameter(null, "bingo");
		});
	}


	@SuppressWarnings("unchecked")
	@Test
	public void testExposeRequestAttributesWithNullRequest() throws Exception {
		assertThrows(IllegalArgumentException.class, () -> {
			PortletUtils.exposeRequestAttributes(null, Collections.EMPTY_MAP);
		});
	}

	@Test
	public void testExposeRequestAttributesWithNullAttributesMap() throws Exception {
		assertThrows(IllegalArgumentException.class, () -> {
			PortletUtils.exposeRequestAttributes(new MockPortletRequest(), null);
		});
	}

	@Test
	public void testExposeRequestAttributesSunnyDay() throws Exception {
		MockPortletRequest request = new MockPortletRequest();
		Map<String, String> attributes = new HashMap<String, String>();
		attributes.put("ace", "Rick Hunter");
		attributes.put("mentor", "Roy Fokker");
		PortletUtils.exposeRequestAttributes(request, attributes);
		assertEquals("Rick Hunter", request.getAttribute("ace"));
		assertEquals("Roy Fokker", request.getAttribute("mentor"));
	}

	@Test
	public void testExposeRequestAttributesWithEmptyAttributesMapIsAnIdempotentOperation() throws Exception {
		MockPortletRequest request = new MockPortletRequest();
		Map<String, String> attributes = new HashMap<String, String>();
		PortletUtils.exposeRequestAttributes(request, attributes);
	}

	@Test
	public void testGetOrCreateSessionAttributeWithNullSession() throws Exception {
		assertThrows(IllegalArgumentException.class, () -> {
			PortletUtils.getOrCreateSessionAttribute(null, "bean", TestBean.class);
		});
	}

	@Test
	public void testGetOrCreateSessionAttributeJustReturnsAttributeIfItAlreadyExists() throws Exception {
		MockPortletSession session = new MockPortletSession();
		final TestBean expectedAttribute = new TestBean("Donna Tartt");
		session.setAttribute("donna", expectedAttribute);
		Object actualAttribute = PortletUtils.getOrCreateSessionAttribute(session, "donna", TestBean.class);
		assertSame(expectedAttribute, actualAttribute);
	}

	@Test
	public void testGetOrCreateSessionAttributeCreatesAttributeIfItDoesNotAlreadyExist() throws Exception {
		MockPortletSession session = new MockPortletSession();
		Object actualAttribute = PortletUtils.getOrCreateSessionAttribute(session, "bean", TestBean.class);
		assertNotNull(actualAttribute);
		assertEquals(TestBean.class, actualAttribute.getClass(), "Wrong type of object being instantiated");
	}

	@Test
	public void testGetOrCreateSessionAttributeWithNoExistingAttributeAndNullClass() throws Exception {
		assertThrows(IllegalArgumentException.class, () -> {
			PortletUtils.getOrCreateSessionAttribute(new MockPortletSession(), "bean", null);
		});
	}

	@Test
	public void testGetOrCreateSessionAttributeWithNoExistingAttributeAndClassThatIsAnInterfaceType() throws Exception {
		assertThrows(IllegalArgumentException.class, () -> {
			PortletUtils.getOrCreateSessionAttribute(new MockPortletSession(), "bean", ITestBean.class);
		});
	}

	@Test
	public void testGetOrCreateSessionAttributeWithNoExistingAttributeAndClassWithNoPublicCtor() throws Exception {
		assertThrows(IllegalArgumentException.class, () -> {
			PortletUtils.getOrCreateSessionAttribute(new MockPortletSession(), "bean", NoPublicCtor.class);
		});
	}

	@Test
	public void testGetSessionMutexWithNullSession() throws Exception {
		assertThrows(IllegalArgumentException.class, () -> {
			PortletUtils.getSessionMutex(null);
		});
	}

	@Test
	public void testGetSessionMutexWithNoExistingSessionMutexDefinedJustReturnsTheSessionArgument() throws Exception {
		MockPortletSession session = new MockPortletSession();
		Object sessionMutex = PortletUtils.getSessionMutex(session);
		assertNotNull(sessionMutex, "PortletUtils.getSessionMutex(..) must never return a null mutex");
		assertSame(session, sessionMutex,
				"PortletUtils.getSessionMutex(..) must return the exact same PortletSession supplied as an argument if no mutex has been bound as a Session attribute beforehand");
	}

	@Test
	public void testGetSessionMutexWithExistingSessionMutexReturnsTheExistingSessionMutex() throws Exception {
		MockPortletSession session = new MockPortletSession();
		Object expectSessionMutex = new Object();
		session.setAttribute(WebUtils.SESSION_MUTEX_ATTRIBUTE, expectSessionMutex, PortletSession.APPLICATION_SCOPE);
		Object actualSessionMutex = PortletUtils.getSessionMutex(session);
		assertNotNull(actualSessionMutex, "PortletUtils.getSessionMutex(..) must never return a null mutex");
		assertSame(expectSessionMutex, actualSessionMutex,
				"PortletUtils.getSessionMutex(..) must return the bound mutex attribute if a mutex has been bound as a Session attribute beforehand");
	}

	@Test
	public void testGetSessionAttributeWithNullPortletRequest() throws Exception {
		assertThrows(IllegalArgumentException.class, () -> {
			PortletUtils.getSessionAttribute(null, "foo");
		});
	}

	@Test
	public void testGetRequiredSessionAttributeWithNullPortletRequest() throws Exception {
		assertThrows(IllegalArgumentException.class, () -> {
			PortletUtils.getRequiredSessionAttribute(null, "foo");
		});
	}

	@Test
	public void testSetSessionAttributeWithNullPortletRequest() throws Exception {
		assertThrows(IllegalArgumentException.class, () -> {
			PortletUtils.setSessionAttribute(null, "foo", "bar");
		});
	}

	@Test
	public void testGetSessionAttributeDoes_Not_CreateANewSession() throws Exception {
		PortletRequest request = mock(PortletRequest.class);

		Object sessionAttribute = PortletUtils.getSessionAttribute(request, "foo");
		assertNull(sessionAttribute, "Must return null if session attribute does not exist (or if Session does not exist)");
		verify(request).getPortletSession(false);
	}

	@Test
	public void testGetSessionAttributeWithExistingSession() throws Exception {
		MockPortletSession session = new MockPortletSession();
		session.setAttribute("foo", "foo");

		PortletRequest request = mock(PortletRequest.class);
		given(request.getPortletSession(false)).willReturn(session);

		Object sessionAttribute = PortletUtils.getSessionAttribute(request, "foo");
		assertNotNull(sessionAttribute, "Must not return null if session attribute exists (and Session exists)");
		assertEquals("foo", sessionAttribute);
	}

	@Test
	public void testGetRequiredSessionAttributeWithExistingSession() throws Exception {
		MockPortletSession session = new MockPortletSession();
		session.setAttribute("foo", "foo");

		PortletRequest request = mock(PortletRequest.class);
		given(request.getPortletSession(false)).willReturn(session);

		Object sessionAttribute = PortletUtils.getRequiredSessionAttribute(request, "foo");
		assertNotNull(sessionAttribute, "Must not return null if session attribute exists (and Session exists)");
		assertEquals("foo", sessionAttribute);
	}

	@Test
	public void testGetRequiredSessionAttributeWithExistingSessionAndNoAttribute() throws Exception {
		MockPortletSession session = new MockPortletSession();

		PortletRequest request = mock(PortletRequest.class);
		given(request.getPortletSession(false)).willReturn(session);
		try {
			PortletUtils.getRequiredSessionAttribute(request, "foo");
			fail("expected IllegalStateException");
		}
		catch (IllegalStateException ex) { /* expected */ }

	}

	@Test
	public void testSetSessionAttributeWithExistingSessionAndNullValue() throws Exception {
		PortletSession session = mock(PortletSession.class);
		PortletRequest request = mock(PortletRequest.class);
		given(request.getPortletSession(false)).willReturn(session); // must not create Session for null value...
		PortletUtils.setSessionAttribute(request, "foo", null, PortletSession.APPLICATION_SCOPE);
		verify(session).removeAttribute("foo", PortletSession.APPLICATION_SCOPE);
	}

	@Test
	public void testSetSessionAttributeWithNoExistingSessionAndNullValue() throws Exception {
		PortletRequest request = mock(PortletRequest.class);
		PortletUtils.setSessionAttribute(request, "foo", null, PortletSession.APPLICATION_SCOPE);
		verify(request).getPortletSession(false); // must not create Session for null value...
	}

	@Test
	public void testSetSessionAttributeWithExistingSessionAndSpecificScope() throws Exception {
		PortletSession session = mock(PortletSession.class);
		PortletRequest request = mock(PortletRequest.class);
		given(request.getPortletSession()).willReturn(session); // must not create Session ...
		PortletUtils.setSessionAttribute(request, "foo", "foo", PortletSession.APPLICATION_SCOPE);
		verify(session).setAttribute("foo", "foo", PortletSession.APPLICATION_SCOPE);
	}

	@Test
	public void testGetSessionAttributeWithExistingSessionAndSpecificScope() throws Exception {
		PortletSession session = mock(PortletSession.class);
		PortletRequest request = mock(PortletRequest.class);
		given(request.getPortletSession(false)).willReturn(session);
		given(session.getAttribute("foo", PortletSession.APPLICATION_SCOPE)).willReturn("foo");
		Object sessionAttribute = PortletUtils.getSessionAttribute(request, "foo", PortletSession.APPLICATION_SCOPE);
		assertNotNull(sessionAttribute, "Must not return null if session attribute exists (and Session exists)");
		assertEquals("foo", sessionAttribute);
	}

	@Test
	public void testGetSessionAttributeWithExistingSessionDefaultsToPortletScope() throws Exception {
		PortletSession session = mock(PortletSession.class);
		PortletRequest request = mock(PortletRequest.class);
		given(request.getPortletSession(false)).willReturn(session);
		given(session.getAttribute("foo", PortletSession.PORTLET_SCOPE)).willReturn("foo");
		Object sessionAttribute = PortletUtils.getSessionAttribute(request, "foo");
		assertNotNull(sessionAttribute, "Must not return null if session attribute exists (and Session exists)");
		assertEquals("foo", sessionAttribute);
	}


	private static final class NoPublicCtor {

		private NoPublicCtor() {
			throw new IllegalArgumentException("Just for eclipse...");
		}
	}

}
