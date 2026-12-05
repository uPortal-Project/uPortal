package spike;

import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.TreeSet;
import org.danann.cernunnos.Grammar;
import org.danann.cernunnos.runtime.ScriptRunner;
import org.danann.cernunnos.runtime.XmlGrammar;
import org.junit.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Spike: compile every .crn script uPortal ships and resolve every phrase they use. To run it, copy
 * it to uPortal-webapp/src/test/java/spike (see the note).
 */
public class CrnCompileAllTest {
    @Test
    public void compileAll() throws Exception {
        Resource[] scripts = new PathMatchingResourcePatternResolver().getResources("classpath*:**/*.crn");
        TreeSet<String> names = new TreeSet<>();
        ScriptRunner runner = new ScriptRunner();
        for (Resource r : scripts) {
            runner.compileTask(r.getURL().toExternalForm());
            names.add(r.getURL().toExternalForm().replaceAll(".*/(org/.*)", "$1"));
        }
        System.out.println("CRN compiled " + names.size() + ": " + names);
        Grammar g = XmlGrammar.getMainGrammar();
        for (String p : Arrays.asList("groovy", "valueOf", "jexl", "singleNode", "crn", "attributeNode", "newDoc", "sql")) {
            g.newPhrase("${" + p + "(x)}");
        }
        assertTrue(names.size() >= 26);
    }
}
