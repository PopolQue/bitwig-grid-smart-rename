package patchbaymods.gridsmartrename;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Objects;

/** A dependency-free test runner: runs every {@code static void test*()} method of the listed classes. */
public final class TestRunner {
    private static final Class<?>[] SUITES = { RenameEngineTest.class, RenameSessionTest.class };

    public static void main(String[] args) {
        int passed = 0, failed = 0;
        for (Class<?> suite : SUITES) {
            for (Method m : suite.getDeclaredMethods()) {
                if (!m.getName().startsWith("test") || !Modifier.isStatic(m.getModifiers()) || m.getParameterCount() != 0) continue;
                try {
                    m.invoke(null);
                    passed++;
                } catch (InvocationTargetException e) {
                    failed++;
                    Throwable cause = e.getCause();
                    System.out.println("FAIL " + suite.getSimpleName() + "." + m.getName() + ": " + cause);
                    if (!(cause instanceof AssertionError)) cause.printStackTrace(System.out);
                } catch (IllegalAccessException e) {
                    failed++;
                    System.out.println("FAIL " + m.getName() + ": " + e);
                }
            }
        }
        System.out.println((failed == 0 ? "TESTS_OK" : "TESTS_FAILED") + " passed=" + passed + " failed=" + failed);
        System.exit(failed == 0 ? 0 : 1);
    }

    static void eq(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
    }

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
