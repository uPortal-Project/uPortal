package spike;

import static org.junit.Assert.*;

import com.unboundid.ldap.listener.InMemoryDirectoryServer;
import java.util.*;
import org.apereo.services.persondir.IPersonAttributeDao;
import org.apereo.services.persondir.IPersonAttributeDaoFilter;
import org.apereo.services.persondir.IPersonAttributes;
import org.apereo.services.persondir.support.*;
import org.apereo.services.persondir.support.jdbc.SingleRowJdbcPersonAttributeDao;
import org.apereo.services.persondir.support.merger.NoncollidingAttributeAdder;
import org.apereo.services.persondir.support.merger.ReplacingAttributeAdder;
import org.junit.*;
import org.springframework.context.support.GenericXmlApplicationContext;
import org.springframework.core.SpringVersion;
import org.springframework.core.env.MapPropertySource;

/**
 * person-directory 1.8.16 on the Spring line given by -PspringVersion: the DAO graph that
 * uPortal's PersonDirectoryConfiguration builds, with the LDAP source an adopter adds from the
 * uPortal docs.
 */
public class V1Test {
    static final IPersonAttributeDaoFilter ALL = IPersonAttributeDaoFilter.alwaysChoose();
    static InMemoryDirectoryServer ldap;
    static GenericXmlApplicationContext ctx;

    @BeforeClass
    public static void up() throws Exception {
        ldap = Fixtures.ldap();
        ctx = new GenericXmlApplicationContext();
        ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource("t",
                Collections.singletonMap("ldap.url", "ldap://localhost:" + ldap.getListenPort())));
        ctx.load("classpath:v1-ldap-context.xml");
        ctx.refresh();
        System.out.println("spring=" + SpringVersion.getVersion() + " persondir=" + System.getProperty("pdVersion")
                + " java=" + System.getProperty("java.version"));
    }

    @AfterClass
    public static void down() {
        ctx.close();
        ldap.shutDown(true);
    }

    static SimpleUsernameAttributeProvider usernameProvider() {
        SimpleUsernameAttributeProvider p = new SimpleUsernameAttributeProvider();
        p.setUsernameAttribute("username");
        return p;
    }

    /** As PersonDirectoryConfiguration.getUPortalJdbcUserSource(). */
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

    @Test
    public void jdbcSourceFindsPortalUser() {
        IPersonAttributes p = jdbcSource().getPerson("student", ALL);
        assertNotNull(p);
        assertEquals("student", p.getName());
        assertEquals("student", p.getAttributeValue("user.login.id"));
        assertNull(jdbcSource().getPerson("nobody", ALL));
    }

    @Test
    public void ldapSourceFromDocsXml() {
        IPersonAttributeDao dao = ctx.getBean("uPortalLdapAttributeSource", IPersonAttributeDao.class);
        IPersonAttributes p = dao.getPerson("student", ALL);
        assertNotNull(p);
        assertEquals("Sam", p.getAttributeValue("user.name.given"));
        assertEquals(new HashSet<>(Arrays.asList("student@example.edu", "sam@example.edu")),
                new HashSet<>(p.getAttributeValues("mail")));
        // directory search, as the Directory portlet does it
        Map<String, List<Object>> q = new HashMap<>();
        q.put("cn", Collections.singletonList("S*"));
        Set<IPersonAttributes> found = dao.getPeopleWithMultivaluedAttributes(q, ALL);
        Set<String> names = new HashSet<>();
        for (IPersonAttributes f : found) names.add(f.getName());
        assertEquals(new HashSet<>(Arrays.asList("student", "staff")), names);
    }

    /** The request-attributes chain uPortal builds from the five classes 3.x dropped. */
    @Test
    public void additionalDescriptorsChainAndMerging() {
        AdditionalDescriptors session = new AdditionalDescriptors();
        AdditionalDescriptors request = new AdditionalDescriptors();
        MediatingAdditionalDescriptors mediating = new MediatingAdditionalDescriptors();
        mediating.setDelegateDescriptors(Arrays.<IAdditionalDescriptors>asList(session, request));
        // what RequestAttributeSourceFilter does with a header and REMOTE_USER
        mediating.setName("student");
        mediating.addAttributes(Collections.singletonMap("agentDevice", Collections.<Object>singletonList("Mozilla/5.0")));

        AdditionalDescriptorsPersonAttributeDao requestDao = new AdditionalDescriptorsPersonAttributeDao();
        requestDao.setDescriptors(mediating);
        requestDao.setUsernameAttributeProvider(usernameProvider());
        requestDao.setCurrentUserProvider(() -> "student");

        MergingPersonAttributeDaoImpl inner = new MergingPersonAttributeDaoImpl();
        inner.setUsernameAttributeProvider(usernameProvider());
        inner.setMerger(new NoncollidingAttributeAdder());
        inner.setPersonAttributeDaos(Arrays.asList(jdbcSource(),
                ctx.getBean("uPortalLdapAttributeSource", IPersonAttributeDao.class)));

        MergingPersonAttributeDaoImpl outer = new MergingPersonAttributeDaoImpl();
        outer.setUsernameAttributeProvider(usernameProvider());
        outer.setMerger(new ReplacingAttributeAdder());
        outer.setPersonAttributeDaos(Arrays.<IPersonAttributeDao>asList(requestDao, inner));

        IPersonAttributes p = outer.getPerson("student", ALL);
        assertNotNull(p);
        assertEquals("Mozilla/5.0", p.getAttributeValue("agentDevice"));
        assertEquals("Sam", p.getAttributeValue("user.name.given"));
        assertEquals("student", p.getAttributeValue("user.login.id"));
        // session-scoped values survive a cleared request-scoped bean
        request.setAttributes(new HashMap<>());
        assertEquals("Mozilla/5.0", outer.getPerson("student", ALL).getAttributeValue("agentDevice"));
    }
}
