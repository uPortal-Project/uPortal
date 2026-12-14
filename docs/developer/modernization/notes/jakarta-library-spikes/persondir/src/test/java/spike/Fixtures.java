package spike;

import com.unboundid.ldap.listener.InMemoryDirectoryServer;
import com.unboundid.ldap.listener.InMemoryDirectoryServerConfig;
import com.unboundid.ldap.listener.InMemoryListenerConfig;
import java.io.File;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** An in-memory LDAP server and an HSQLDB UP_USER table, shaped like uPortal's sources. */
final class Fixtures {
    private Fixtures() {}

    static InMemoryDirectoryServer ldap() throws Exception {
        InMemoryDirectoryServerConfig config = new InMemoryDirectoryServerConfig("dc=example,dc=edu");
        config.setListenerConfigs(InMemoryListenerConfig.createLDAPConfig("ldap", 0));
        config.setSchema(null);
        InMemoryDirectoryServer server = new InMemoryDirectoryServer(config);
        server.importFromLDIF(true, new File(Fixtures.class.getResource("/ldap.ldif").toURI()));
        server.startListening();
        return server;
    }

    static DataSource portalDb() {
        DriverManagerDataSource ds =
                new DriverManagerDataSource("jdbc:hsqldb:mem:spike;shutdown=false", "sa", "");
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        jdbc.execute("DROP TABLE UP_USER IF EXISTS");
        jdbc.execute("CREATE TABLE UP_USER (USER_ID INT, USER_NAME VARCHAR(100))");
        jdbc.update("INSERT INTO UP_USER VALUES (1, 'admin')");
        jdbc.update("INSERT INTO UP_USER VALUES (2, 'student')");
        return ds;
    }
}
