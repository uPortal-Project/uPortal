package org.apereo.portal.portlets.lookup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.attribute.PeopleFound;
import org.apereo.portal.attribute.PersonAttributeSource;
import org.apereo.portal.attribute.PersonAttributes;
import org.apereo.portal.attribute.SimplePersonAttributes;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPerson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link PersonLookupHelperImpl}.
 *
 * @since 5.0
 */
public class PersonLookupHelperImplTest extends PersonLookupHelperImpl {

    private static final String GENERALLY_PERMITTED_ATTRIBUTE = "generally.permitted.attribute";
    private static final String PERMITTED_OWN_ATTRIBUTE = "permitted.own.attribute";
    private static final String NEVER_PERMITTED_ATTRIBUTE = "never.permitted.attribute";

    private static final Set<String> ALL_ATTRIBUTES =
            Collections.unmodifiableSet(
                    new HashSet<>(
                            Arrays.asList(
                                    new String[] {
                                        GENERALLY_PERMITTED_ATTRIBUTE,
                                        PERMITTED_OWN_ATTRIBUTE,
                                        NEVER_PERMITTED_ATTRIBUTE
                                    })));

    private IAuthorizationPrincipal principal;

    @BeforeEach
    public void init() {

        // Must make the superclass use our collection of attribute names
        PersonAttributeSource personAttributeDao = mock(PersonAttributeSource.class);
        when(personAttributeDao.getAttributeNames()).thenReturn(ALL_ATTRIBUTES);
        setPersonAttributeDao(personAttributeDao);

        principal = mock(IAuthorizationPrincipal.class);

        // Generally permitted
        when(principal.hasPermission(
                        IPermission.PORTAL_USERS,
                        IPermission.VIEW_USER_ATTRIBUTE_ACTIVITY,
                        GENERALLY_PERMITTED_ATTRIBUTE))
                .thenReturn(true);
        when(principal.hasPermission(
                        IPermission.PORTAL_USERS,
                        IPermission.VIEW_USER_ATTRIBUTE_ACTIVITY,
                        PERMITTED_OWN_ATTRIBUTE))
                .thenReturn(false);
        when(principal.hasPermission(
                        IPermission.PORTAL_USERS,
                        IPermission.VIEW_USER_ATTRIBUTE_ACTIVITY,
                        NEVER_PERMITTED_ATTRIBUTE))
                .thenReturn(false);

        // Own attributes
        when(principal.hasPermission(
                        IPermission.PORTAL_USERS,
                        IPermission.VIEW_OWN_USER_ATTRIBUTE_ACTIVITY,
                        GENERALLY_PERMITTED_ATTRIBUTE))
                .thenReturn(true);
        when(principal.hasPermission(
                        IPermission.PORTAL_USERS,
                        IPermission.VIEW_OWN_USER_ATTRIBUTE_ACTIVITY,
                        PERMITTED_OWN_ATTRIBUTE))
                .thenReturn(true);
        when(principal.hasPermission(
                        IPermission.PORTAL_USERS,
                        IPermission.VIEW_OWN_USER_ATTRIBUTE_ACTIVITY,
                        NEVER_PERMITTED_ATTRIBUTE))
                .thenReturn(false);
    }

    @Override
    protected IAuthorizationPrincipal getPrincipalForUser(IPerson person) {
        return principal;
    }

    /** People p00 to p(count - 1), of whom the searcher sees the ones in visible. */
    private PeopleShown search(int count, boolean complete, boolean displayNames, int... visible) {
        final Set<PersonAttributes> people = new HashSet<>();
        for (int i = 0; i < count; i++) {
            final String name = String.format("p%02d", i);
            people.add(
                    new SimplePersonAttributes(
                            name, displayNames ? Map.of("displayName", List.of(name)) : Map.of()));
        }
        for (final int i : visible) {
            when(principal.hasPermission(
                            IPermission.PORTAL_USERS,
                            IPermission.VIEW_USER_ACTIVITY,
                            String.format("p%02d", i)))
                    .thenReturn(true);
        }
        final PersonAttributeSource source = mock(PersonAttributeSource.class);
        final Set<String> names = new HashSet<>(ALL_ATTRIBUTES);
        names.add("displayName");
        when(source.getAttributeNames()).thenReturn(names);
        when(source.search(any())).thenReturn(new PeopleFound(people, complete));
        setPersonAttributeDao(source);
        setMaxResults(2);
        initializeSearchExecutor();
        try {
            return findPeople(mock(IPerson.class), Map.of(GENERALLY_PERMITTED_ATTRIBUTE, "p"));
        } finally {
            shutdownSearchExecutor();
        }
    }

    @Test
    public void morePeopleAreOnesWhomTheSearcherSees() {
        for (final boolean displayNames : new boolean[] {true, false}) {
            init();
            assertShown(false, search(20, true, displayNames), new String[0]);
            assertShown(false, search(20, true, displayNames, 17), "p17");
            assertShown(false, search(20, true, displayNames, 3, 17), "p03", "p17");
        }
        assertShown(true, search(20, true, true, 3, 17, 19), "p03", "p17");
    }

    @Test
    public void aSourceWithALimitCanHaveMore() {
        assertShown(false, search(5, false, true), new String[0]);
        assertShown(true, search(5, false, true, 1), "p01");
    }

    @Test
    public void onlyAsManyAreCheckedAsNeeded() {
        search(20, true, true, 0, 1, 2, 3, 4, 5, 6);
        verify(principal, never())
                .hasPermission(IPermission.PORTAL_USERS, IPermission.VIEW_USER_ACTIVITY, "p03");
    }

    @Test
    public void theChecksHaveALimit() {
        assertShown(true, search(60, true, true, 1, 29, 30, 31), "p01", "p29");
        verify(principal, never())
                .hasPermission(IPermission.PORTAL_USERS, IPermission.VIEW_USER_ACTIVITY, "p30");
        init();
        assertShown(false, search(60, true, true), new String[0]);
    }

    /** Whoever sees only their own displayName stays in the place that it gives them. */
    @Test
    public void theOrderCountsNamesThatTheSearcherDoesNotSee() {
        when(principal.getKey()).thenReturn("p00");
        when(principal.hasPermission(
                        IPermission.PORTAL_USERS,
                        IPermission.VIEW_OWN_USER_ATTRIBUTE_ACTIVITY,
                        "displayName"))
                .thenReturn(true);
        assertShown(true, search(5, true, true, 0, 1, 2, 3, 4), "p00", "p01");
    }

    private static void assertShown(boolean more, PeopleShown shown, String... names) {
        assertEquals(
                List.of(names), shown.people().stream().map(PersonAttributes::getName).toList());
        assertEquals(more, shown.more());
    }

    @Test
    public void testGetPermittedAttributes() {

        final Set<String> permittedAttributes = getPermittedAttributes(principal, ALL_ATTRIBUTES);

        assertTrue(permittedAttributes.contains(GENERALLY_PERMITTED_ATTRIBUTE));
        assertFalse(permittedAttributes.contains(PERMITTED_OWN_ATTRIBUTE));
        assertFalse(permittedAttributes.contains(NEVER_PERMITTED_ATTRIBUTE));
    }

    @Test
    public void testGetPermittedOwnAttributes() {

        final Set<String> permittedAttributes = getPermittedAttributes(principal, ALL_ATTRIBUTES);
        final Set<String> permittedOwnAttributes =
                getPermittedOwnAttributes(principal, permittedAttributes);

        assertTrue(permittedOwnAttributes.contains(GENERALLY_PERMITTED_ATTRIBUTE));
        assertTrue(permittedOwnAttributes.contains(PERMITTED_OWN_ATTRIBUTE));
        assertFalse(permittedOwnAttributes.contains(NEVER_PERMITTED_ATTRIBUTE));
    }
}
