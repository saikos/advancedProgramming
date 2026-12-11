package gr.uoa.di.retry.processor;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;

import javax.tools.JavaFileObject;

import org.junit.jupiter.api.Test;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;

/**
 * Basic tests for the processor, using Google's compile-testing library: each
 * test compiles a small source file with RetryProcessor enabled and asserts on
 * the diagnostics.
 *
 * <p>For every rule A1-A8 there is one test where the rule must fire, on the
 * right line, and one where it must not. The assertions check a keyword of the
 * message, not its exact text, so you are free to word your messages.
 *
 * <p>These tests are the minimum. Add your own for the harder cases listed in
 * the README (Part A, Testing).
 */
class RetryProcessorTest {

    private static Compilation compile(JavaFileObject source) {
        return javac().withProcessors(new RetryProcessor()).compile(source);
    }

    /** An interface Api with one method annotated with the given @Retry, on line 4. */
    private static JavaFileObject apiWith(String retry) {
        return JavaFileObjects.forSourceLines("test.Api",
                "package test;",
                "import gr.uoa.di.retry.Retry;",
                "public interface Api {",
                "    " + retry,
                "    String fetch();",
                "}");
    }

    @Test
    void validUseCompilesWithoutWarnings() {
        Compilation compilation = compile(apiWith("@Retry(times = 3, delay = 100)"));

        assertThat(compilation).succeededWithoutWarnings();
    }

    // ---- A1: times < 1 is an error --------------------------------------------

    @Test
    void ruleA1_timesBelowOneIsAnError() {
        JavaFileObject source = apiWith("@Retry(times = 0)");

        Compilation compilation = compile(source);

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorContaining("times").inFile(source).onLine(4);
    }

    @Test
    void ruleA1_timesOneIsNotAnError() {
        // times = 1 is legal (rule A4 only warns about it).
        Compilation compilation = compile(apiWith("@Retry(times = 1)"));

        assertThat(compilation).succeeded();
    }

    // ---- A2: delay < 0 is an error --------------------------------------------

    @Test
    void ruleA2_negativeDelayIsAnError() {
        JavaFileObject source = apiWith("@Retry(delay = -1)");

        Compilation compilation = compile(source);

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorContaining("delay").inFile(source).onLine(4);
    }

    @Test
    void ruleA2_zeroDelayIsAccepted() {
        Compilation compilation = compile(apiWith("@Retry(delay = 0)"));

        assertThat(compilation).succeededWithoutWarnings();
    }

    // ---- A3: an empty 'on' is an error ----------------------------------------

    @Test
    void ruleA3_emptyOnIsAnError() {
        JavaFileObject source = apiWith("@Retry(on = {})");

        Compilation compilation = compile(source);

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorContaining("on").inFile(source).onLine(4);
    }

    @Test
    void ruleA3_nonEmptyOnIsAccepted() {
        Compilation compilation = compile(apiWith("@Retry(on = IllegalStateException.class)"));

        assertThat(compilation).succeededWithoutWarnings();
    }

    // ---- A4: times = 1 is a warning -------------------------------------------

    @Test
    void ruleA4_timesOneIsAWarning() {
        JavaFileObject source = apiWith("@Retry(times = 1)");

        Compilation compilation = compile(source);

        assertThat(compilation).succeeded();
        assertThat(compilation).hadWarningContaining("times").inFile(source).onLine(4);
    }

    @Test
    void ruleA4_timesTwoIsNotAWarning() {
        Compilation compilation = compile(apiWith("@Retry(times = 2)"));

        assertThat(compilation).succeededWithoutWarnings();
    }

    // ---- A5: a static method is a warning -------------------------------------

    @Test
    void ruleA5_staticMethodIsAWarning() {
        JavaFileObject source = JavaFileObjects.forSourceLines("test.Api",
                "package test;",
                "import gr.uoa.di.retry.Retry;",
                "public interface Api {",
                "    @Retry",
                "    static String fetch() { return \"\"; }",
                "}");

        Compilation compilation = compile(source);

        assertThat(compilation).succeeded();
        assertThat(compilation).hadWarningContaining("static").inFile(source).onLine(4);
    }

    @Test
    void ruleA5_instanceInterfaceMethodIsNotAWarning() {
        Compilation compilation = compile(apiWith("@Retry"));

        assertThat(compilation).succeededWithoutWarnings();
    }

    // ---- A6: a class method that implements no interface method ---------------

    @Test
    void ruleA6_methodImplementingNoInterfaceMethodIsAWarning() {
        JavaFileObject source = JavaFileObjects.forSourceLines("test.Impl",
                "package test;",
                "import gr.uoa.di.retry.Retry;",
                "interface Api { String fetch(); }",
                "public class Impl implements Api {",
                "    public String fetch() { return helper(); }",
                "    @Retry",
                "    private String helper() { return \"\"; }",
                "}");

        Compilation compilation = compile(source);

        assertThat(compilation).succeeded();
        assertThat(compilation).hadWarningContaining("interface").inFile(source).onLine(6);
    }

    @Test
    void ruleA6_methodImplementingAnInterfaceMethodIsNotAWarning() {
        JavaFileObject source = JavaFileObjects.forSourceLines("test.Impl",
                "package test;",
                "import gr.uoa.di.retry.Retry;",
                "interface Api { String fetch(); }",
                "public class Impl implements Api {",
                "    @Retry",
                "    public String fetch() { return \"\"; }",
                "}");

        Compilation compilation = compile(source);

        assertThat(compilation).succeededWithoutWarnings();
    }

    // ---- A7: both interface and implementation annotated ----------------------

    @Test
    void ruleA7_annotationOnBothIsAWarning() {
        JavaFileObject source = JavaFileObjects.forSourceLines("test.Impl",
                "package test;",
                "import gr.uoa.di.retry.Retry;",
                "interface Api { @Retry String fetch(); }",
                "public class Impl implements Api {",
                "    @Retry(times = 5)",
                "    public String fetch() { return \"\"; }",
                "}");

        Compilation compilation = compile(source);

        assertThat(compilation).succeeded();
        assertThat(compilation).hadWarningContaining("ignored").inFile(source).onLine(5);
    }

    @Test
    void ruleA7_annotationOnInterfaceOnlyIsNotAWarning() {
        JavaFileObject source = JavaFileObjects.forSourceLines("test.Impl",
                "package test;",
                "import gr.uoa.di.retry.Retry;",
                "interface Api { @Retry String fetch(); }",
                "public class Impl implements Api {",
                "    public String fetch() { return \"\"; }",
                "}");

        Compilation compilation = compile(source);

        assertThat(compilation).succeededWithoutWarnings();
    }

    // ---- A8: a checked exception in 'on' that can never be thrown -------------

    @Test
    void ruleA8_checkedExceptionNotThrownIsAWarning() {
        JavaFileObject source = apiWith("@Retry(on = java.io.IOException.class)");

        Compilation compilation = compile(source);

        assertThat(compilation).succeeded();
        assertThat(compilation).hadWarningContaining("IOException").inFile(source).onLine(4);
    }

    @Test
    void ruleA8_checkedExceptionDeclaredInThrowsIsNotAWarning() {
        JavaFileObject source = JavaFileObjects.forSourceLines("test.Api",
                "package test;",
                "import gr.uoa.di.retry.Retry;",
                "public interface Api {",
                "    @Retry(on = java.io.IOException.class)",
                "    String fetch() throws java.io.IOException;",
                "}");

        Compilation compilation = compile(source);

        assertThat(compilation).succeededWithoutWarnings();
    }
}
