package org.apereo.portal.persondir;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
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

    private static final PersonAttributeSource DELEGATE = Mockito.mock(PersonAttributeSource.class);

    private static final String USERNAME = "nebuchadnezzar";
    private static final String FIRST_NAME = "Nebuchadnezzar";
    private static final String LAST_NAME = "II";

    private final PortalRootPersonAttributeDao portalRootPersonAttributeDao =
            new PortalRootPersonAttributeDao(DELEGATE);

    public PortalRootPersonAttributeDaoTest() {
        super(DELEGATE);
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
        final PersonAttributes person = new SimplePersonAttributes(USERNAME, attributes);

        // First without overrides
        portalRootPersonAttributeDao.setUserAttributeOverride(
                "somebody.else",
                Collections.singletonMap(CUSTOMARY_FIRST_NAME_ATTRIBUTE, "something"));
        final PersonAttributes resultWithout =
                portalRootPersonAttributeDao.applyOverridesIfPresent(person);
        Assertions.assertEquals(
                FIRST_NAME, resultWithout.getAttributeValue(CUSTOMARY_FIRST_NAME_ATTRIBUTE));

        // Then with overrides
        final String overriddenFirstName = "Nebby";
        portalRootPersonAttributeDao.setUserAttributeOverride(
                USERNAME,
                Collections.singletonMap(CUSTOMARY_FIRST_NAME_ATTRIBUTE, overriddenFirstName));
        final PersonAttributes resultWith =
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
        final PersonAttributes person = new SimplePersonAttributes(USERNAME, attributes);

        // Test
        final PersonAttributes result = portalRootPersonAttributeDao.selectUsernameIfAbsent(person);
        Assertions.assertEquals(USERNAME, result.getAttributeValue("username"));
    }

    @Test
    public void selectDisplayNameIfAbsent() {

        // Setup
        final Map<String, List<Object>> attributes = new HashMap<>();
        attributes.put(CUSTOMARY_FIRST_NAME_ATTRIBUTE, Collections.singletonList(FIRST_NAME));
        attributes.put(CUSTOMARY_LAST_NAME_ATTRIBUTE, Collections.singletonList(LAST_NAME));
        final PersonAttributes person = new SimplePersonAttributes(USERNAME, attributes);

        // Test
        final PersonAttributes result =
                portalRootPersonAttributeDao.selectDisplayNameIfAbsent(person);
        Assertions.assertEquals(
                FIRST_NAME + " " + LAST_NAME,
                result.getAttributeValue(ILocalAccountPerson.ATTR_DISPLAY_NAME));
    }

    @Test
    public void attributesWithoutAValueAreLeftOut() {
        final PersonAttributeSource sources = mock(PersonAttributeSource.class);
        when(sources.getPerson(USERNAME))
                .thenReturn(
                        new SimplePersonAttributes(
                                USERNAME,
                                Map.of(
                                        CUSTOMARY_FIRST_NAME_ATTRIBUTE,
                                        List.of(),
                                        CUSTOMARY_LAST_NAME_ATTRIBUTE,
                                        Collections.singletonList(null),
                                        "username",
                                        List.of(),
                                        "role",
                                        Arrays.asList(null, "staff"))));
        final PortalRootPersonAttributeDao root = new PortalRootPersonAttributeDao(sources);

        Assertions.assertEquals(
                Map.of(
                        "role",
                        List.of("staff"),
                        "username",
                        List.of(USERNAME),
                        ILocalAccountPerson.ATTR_DISPLAY_NAME,
                        List.of(USERNAME)),
                root.getPerson(USERNAME).getAttributes());
    }

    /** A class of a site can have null in place of the list. */
    @Test
    public void noListIsNoValue() {
        final Map<String, List<Object>> attributes = new HashMap<>();
        attributes.put("mail", null);
        final PersonAttributes person = mock(PersonAttributes.class);
        when(person.getName()).thenReturn(USERNAME);
        when(person.getAttributes()).thenReturn(attributes);
        final PersonAttributeSource source = mock(PersonAttributeSource.class);
        when(source.getPerson(USERNAME)).thenReturn(person);

        Assertions.assertFalse(
                new PortalRootPersonAttributeDao(source)
                        .getPerson(USERNAME)
                        .getAttributes()
                        .containsKey("mail"));
        Assertions.assertEquals(
                List.of(),
                new SimplePersonAttributes(USERNAME, attributes).getAttributeValues("mail"));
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
