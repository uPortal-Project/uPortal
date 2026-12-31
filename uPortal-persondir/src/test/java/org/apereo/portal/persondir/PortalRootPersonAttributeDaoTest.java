package org.apereo.portal.persondir;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributes;
import org.apereo.services.persondir.support.IUsernameAttributeProvider;
import org.apereo.services.persondir.support.NamedPersonImpl;
import org.apereo.services.persondir.support.SimpleUsernameAttributeProvider;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Scope;
import org.springframework.context.annotation.ScopedProxyMode;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.context.request.SessionScope;

public class PortalRootPersonAttributeDaoTest extends PortalRootPersonAttributeDao {

    private static final IPersonAttributeDao DELEGATE = Mockito.mock(IPersonAttributeDao.class);

    private static final String USERNAME = "nebuchadnezzar";
    private static final String FIRST_NAME = "Nebuchadnezzar";
    private static final String LAST_NAME = "II";

    private final IUsernameAttributeProvider usernameAttributeProvider =
            new SimpleUsernameAttributeProvider();
    private final PortalRootPersonAttributeDao portalRootPersonAttributeDao =
            new PortalRootPersonAttributeDao(DELEGATE);

    public PortalRootPersonAttributeDaoTest() {
        super(DELEGATE);
        portalRootPersonAttributeDao.setUsernameAttributeProvider(usernameAttributeProvider);
    }

    @Test
    public void theDelegateIsRequired() {
        final Exception e =
                Assertions.assertThrows(
                        IllegalArgumentException.class,
                        () -> new PortalRootPersonAttributeDao(null));
        Assertions.assertEquals("delegatePersonAttributeDao can not be null", e.getMessage());
    }

    @Test
    public void applyOverridesIfPresentTest() {

        // Setup
        final Map<String, List<Object>> attributes =
                Collections.singletonMap(
                        CUSTOMARY_FIRST_NAME_ATTRIBUTE, Collections.singletonList(FIRST_NAME));
        final IPersonAttributes person = new NamedPersonImpl(USERNAME, attributes);

        // First without overrides
        portalRootPersonAttributeDao.setUserAttributeOverride(
                "somebody.else",
                Collections.singletonMap(CUSTOMARY_FIRST_NAME_ATTRIBUTE, "something"));
        final IPersonAttributes resultWithout =
                portalRootPersonAttributeDao.applyOverridesIfPresent(person);
        Assertions.assertEquals(
                FIRST_NAME, resultWithout.getAttributeValue(CUSTOMARY_FIRST_NAME_ATTRIBUTE));

        // Then with overrides
        final String overriddenFirstName = "Nebby";
        portalRootPersonAttributeDao.setUserAttributeOverride(
                USERNAME,
                Collections.singletonMap(CUSTOMARY_FIRST_NAME_ATTRIBUTE, overriddenFirstName));
        final IPersonAttributes resultWith =
                portalRootPersonAttributeDao.applyOverridesIfPresent(person);
        Assertions.assertEquals(
                overriddenFirstName, resultWith.getAttributeValue(CUSTOMARY_FIRST_NAME_ATTRIBUTE));
    }

    @Test
    public void selectUsernameIfAbsentTest() {

        // Setup
        final Map<String, List<Object>> attributes =
                Collections.singletonMap(
                        CUSTOMARY_FIRST_NAME_ATTRIBUTE, Collections.singletonList(FIRST_NAME));
        final IPersonAttributes person = new NamedPersonImpl(USERNAME, attributes);

        // Test
        final IPersonAttributes result =
                portalRootPersonAttributeDao.selectUsernameIfAbsent(person);
        Assertions.assertEquals(
                USERNAME,
                result.getAttributeValue(usernameAttributeProvider.getUsernameAttribute()));
    }

    @Test
    public void selectDisplayNameIfAbsent() {

        // Setup
        final Map<String, List<Object>> attributes = new HashMap<>();
        attributes.put(CUSTOMARY_FIRST_NAME_ATTRIBUTE, Collections.singletonList(FIRST_NAME));
        attributes.put(CUSTOMARY_LAST_NAME_ATTRIBUTE, Collections.singletonList(LAST_NAME));
        final IPersonAttributes person = new NamedPersonImpl(USERNAME, attributes);

        // Test
        final IPersonAttributes result =
                portalRootPersonAttributeDao.selectDisplayNameIfAbsent(person);
        Assertions.assertEquals(
                FIRST_NAME + " " + LAST_NAME,
                result.getAttributeValue(ILocalAccountPerson.ATTR_DISPLAY_NAME));
    }

    /** A session that is stored outside of Tomcat only gets the attributes that are set. */
    @Test
    public void aStoredSessionGetsEachChangeOfTheOverrides() {
        final Set<String> saved = new HashSet<>();
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setSession(
                new MockHttpSession() {
                    @Override
                    public void setAttribute(String name, Object value) {
                        super.setAttribute(name, value);
                        saved.add(name);
                    }
                });
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try (AnnotationConfigApplicationContext context =
                new AnnotationConfigApplicationContext()) {
            context.getBeanFactory().registerScope("session", new SessionScope());
            context.register(SessionMap.class);
            context.refresh();
            portalRootPersonAttributeDao.setAttributeOverridesMap(
                    context.getBean("sessionAttributesOverridesMap", Map.class));
            final Set<String> overrides = Set.of("scopedTarget.sessionAttributesOverridesMap");

            portalRootPersonAttributeDao.setUserAttributeOverride(USERNAME, Map.of("sn", "I"));
            saved.clear();
            portalRootPersonAttributeDao.setUserAttributeOverride(USERNAME, Map.of("sn", "II"));
            Assertions.assertEquals(overrides, saved);
            saved.clear();
            portalRootPersonAttributeDao.removeUserAttributeOverride(USERNAME);
            Assertions.assertEquals(overrides, saved);
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    /** As in PersonDirectoryConfiguration */
    @Configuration
    static class SessionMap {
        @Bean
        @Scope(value = "session", proxyMode = ScopedProxyMode.TARGET_CLASS)
        Map<?, ?> sessionAttributesOverridesMap() {
            return new ConcurrentHashMap<>();
        }
    }
}
