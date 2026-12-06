import java.nio.file.*;
import java.util.*;

/** Reads javap constant pool refs (owner.name:descriptor) and checks each against the classpath. */
public class RefCheck {
    public static void main(String[] a) throws Exception {
        int ok = 0, bad = 0;
        for (String line : Files.readAllLines(Path.of(a[0]))) {
            if (!line.startsWith("org/springframework")) continue;
            String owner = line.contains(".") ? line.substring(0, line.indexOf('.')) : line;
            String cn = owner.replace('/', '.');
            try {
                Class<?> c = Class.forName(cn, false, RefCheck.class.getClassLoader());
                if (line.contains(".")) {
                    String name = line.substring(line.indexOf('.') + 1, line.indexOf(':')).replace("\"", "");
                    String desc = line.substring(line.indexOf(':') + 1);
                    if (!desc.startsWith("(")) { c.getField(name); }
                    else {
                        Class<?>[] params = params(desc);
                        if (name.equals("<init>")) c.getConstructor(params); else find(c, name, params);
                    }
                }
                ok++;
            } catch (Throwable t) {
                bad++;
                System.out.println("MISSING " + line + " -> " + t);
            }
        }
        System.out.println("ok=" + ok + " missing=" + bad);
    }
    static void find(Class<?> c, String n, Class<?>[] p) throws NoSuchMethodException {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            try { k.getDeclaredMethod(n, p); return; } catch (NoSuchMethodException e) { }
        }
        c.getMethod(n, p);
    }
    static Class<?>[] params(String d) throws Exception {
        List<Class<?>> r = new ArrayList<>();
        int i = 1;
        while (d.charAt(i) != ')') {
            int dims = 0;
            while (d.charAt(i) == '[') { dims++; i++; }
            Class<?> t;
            char ch = d.charAt(i);
            if (ch == 'L') { int e = d.indexOf(';', i); t = Class.forName(d.substring(i + 1, e).replace('/', '.'), false, RefCheck.class.getClassLoader()); i = e + 1; }
            else { t = Map.of('I', int.class, 'Z', boolean.class, 'J', long.class, 'V', void.class, 'B', byte.class, 'C', char.class, 'D', double.class, 'F', float.class, 'S', short.class).get(ch); i++; }
            for (int k = 0; k < dims; k++) t = java.lang.reflect.Array.newInstance(t, 0).getClass();
            r.add(t);
        }
        return r.toArray(new Class<?>[0]);
    }
}
