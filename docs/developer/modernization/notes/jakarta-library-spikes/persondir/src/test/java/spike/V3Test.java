package spike;

import static org.junit.Assert.*;

import com.unboundid.ldap.listener.InMemoryDirectoryServer;
import java.util.*;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributeDaoFilter;
import org.apereo.services.persondir.IPersonAttributes;
import org.apereo.services.persondir.support.*;
import org.apereo.services.persondir.support.jdbc.SingleRowJdbcPersonAttributeDao;
import org.apereo.services.persondir.support.ldap.LdaptivePersonAttributeDao;
import org.apereo.services.persondir.support.merger.NoncollidingAttributeAdder;
import org.junit.*;
import org.ldaptive.DefaultConnectionFactory;
import org.springframework.context.support.GenericXmlApplicationContext;
import org.springframework.core.SpringVersion;

/** person-directory 3.0.1: what is left of uPortal's DAO graph, and the LDAP DAO that replaces the documented one. */
public class V3Test {
    static final IPersonAttributeDaoFilter ALL = IPersonAttributeDaoFilter.alwaysChoose();
    static InMemoryDirectoryServer ldap;

    @BeforeClass
    public static void up() throws Exception {
        ldap = Fixtures.ldap();
        System.out.println("spring=" + SpringVersion.getVersion() + " persondir=" + System.getProperty("pdVersion")
                + " java=" + System.getProperty("java.version"));
    }

    @AfterClass
    public static void down() {
        ldap.shutDown(true);
    }

    static SimpleUsernameAttributeProvider usernameProvider() {
        SimpleUsernameAttributeProvider p = new SimpleUsernameAttributeProvider();
        p.setUsernameAttribute("username");
        return p;
    }

    static IPersonAttributeDao jdbcSource() {
        SingleRowJdbcPersonAttributeDao dao =
                new SingleRowJdbcPersonAttributeDao(Fixtures.portalDb(), "SELECT USER_NAME FROM UP_USER WHERE {0}");
        dao.setUsernameAttributeProvider(usernameProvider());
        dao.setQueryAttributeMapping(Collections.singletonMap("username", "USER_NAME"));
        Map<String, Set<String>> result = new HashMap<>();
        result.put("USER_NAME", new HashSet<>(Arrays.asList("username", "uid", "user.login.id")));
        dao.setResultAttributeMapping(result);
        return dao;
    }

    static LdaptivePersonAttributeDao ldaptive(String filter) {
        LdaptivePersonAttributeDao dao = new LdaptivePersonAttributeDao();
        dao.setConnectionFactory(new DefaultConnectionFactory("ldap://localhost:" + ldap.getListenPort()));
        dao.setBaseDN("ou=people,dc=example,dc=edu");
        dao.setSearchFilter(filter);
        javax.naming.directory.SearchControls sc = new javax.naming.directory.SearchControls();
        sc.setSearchScope(javax.naming.directory.SearchControls.SUBTREE_SCOPE);
        dao.setSearchControls(sc);
        dao.setUsernameAttributeProvider(usernameProvider());
        Map<String, Object> query = new HashMap<>();
        query.put("username", "uid");
        query.put("cn", "cn");
        dao.setQueryAttributeMapping(query);
        Map<String, Set<String>> result = new HashMap<>();
        result.put("uid", new HashSet<>(Arrays.asList("uid", "username", "user.login.id")));
        result.put("givenName", new HashSet<>(Arrays.asList("givenName", "user.name.given")));
        result.put("mail", Collections.singleton("mail"));
        result.put("cn", Collections.singleton("cn"));
        dao.setResultAttributeMapping(result);
        return dao;
    }

    @Test
    public void jdbcSourceAndMergingStillWork() {
        MergingPersonAttributeDaoImpl merging = new MergingPersonAttributeDaoImpl();
        merging.setUsernameAttributeProvider(usernameProvider());
        merging.setMerger(new NoncollidingAttributeAdder());
        merging.setPersonAttributeDaos(Arrays.asList(jdbcSource(), ldaptive("(uid={user})")));
        IPersonAttributes p = merging.getPerson("student", null, ALL);
        assertNotNull(p);
        assertEquals("student", p.getAttributeValue("user.login.id"));
        assertEquals("Sam", p.getAttributeValue("user.name.given"));
    }

    /** The bean the uPortal docs tell sites to add no longer exists. */
    @Test
    public void documentedLdapBeanFails() {
        GenericXmlApplicationContext ctx = new GenericXmlApplicationContext();
        try {
            ctx.getEnvironment().getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("t",
                    Collections.singletonMap("ldap.url", "ldap://localhost:" + ldap.getListenPort())));
            ctx.load("classpath:v1-ldap-context.xml");
            ctx.refresh();
            fail("expected the docs' LdapPersonAttributeDao bean to fail");
        } catch (org.springframework.beans.BeansException e) {
            Throwable root = e;
            while (root.getCause() != null) root = root.getCause();
            System.out.println("docs bean on 3.0.1: " + root);
            assertTrue(root.toString(), root instanceof ClassNotFoundException);
        } finally {
            ctx.close();
        }
    }

    /**
     * Directory search, as uPortal's Directory portlet and people search send it. An exact value
     * matches. A wildcard value matches nobody: FilterTemplate escapes the '*'. 1.8.16's
     * LdapPersonAttributeDao turns it into a substring filter (V1Test.ldapSourceFromDocsXml).
     */
    @Test
    public void exactSearchWorksWildcardSearchFindsNobody() {
        assertEquals(Collections.singleton("student"), search("Sam Student"));
        assertEquals(Collections.emptySet(), search("S*"));
    }

    static Set<String> search(String cn) {
        Map<String, List<Object>> q = new HashMap<>();
        q.put("cn", Collections.singletonList(cn));
        Set<String> names = new HashSet<>();
        for (IPersonAttributes f : ldaptive("(cn={cn})").getPeopleWithMultivaluedAttributes(q, ALL)) {
            names.add(String.valueOf(f.getAttributeValue("uid")));
        }
        System.out.println("3.0.1 search cn=" + cn + " found " + names);
        return names;
    }
}
