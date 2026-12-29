package randoop.output;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import randoop.Globals;
import randoop.execution.TestEnvironment;
import randoop.main.RandoopBug;

/**
 * Tests how {@link FailingAssertionCommentWriter} handles a {@code catch} clause that becomes
 * illegal because the writer comments out a flaky call.
 */
public class FlakyCatchClauseTest {

  /** The directory for the output of the writer. */
  @Rule public TemporaryFolder outputDir = new TemporaryFolder();

  /**
   * Tests a {@code catch} block that uses the exception, as the block for an anonymous exception
   * does. The output must still declare the variable that holds the exception.
   */
  @Test
  public void catchBlockUsesException() throws IOException {
    String source =
        String.join(
            Globals.lineSep,
            "public class FlakyCatch {",
            "    @org.junit.Test",
            "    public void test1() throws Throwable {",
            "        try {",
            // The call throws NullPointerException, so the test fails.
            "            new java.io.FileInputStream((String) null).close();",
            "            org.junit.Assert.fail(\"Expected anonymous exception\");",
            "        } catch (java.io.IOException e) {",
            "            if (!e.getClass().isAnonymousClass()) {",
            "                org.junit.Assert.fail(\"Got \" + e.getClass().getCanonicalName());",
            "            }",
            "        }",
            "    }",
            "}",
            "");
    FailingAssertionCommentWriter writer =
        new FailingAssertionCommentWriter(
            new TestEnvironment(System.getProperty("junit.classpath")),
            new JavaFileWriter(outputDir.getRoot().toString()));

    Path file = writer.writeClassCode(null, "FlakyCatch", source);

    String output = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    assertEquals(Collections.singleton("test1"), writer.getFlakyTestNames());
    // The writer comments out the call, and also the assertion that the call throws an exception.
    assertTrue(output, output.matches("(?s).*// flaky [^\n]*FileInputStream.*"));
    assertTrue(output, output.matches("(?s).*// flaky [^\n]*Expected anonymous exception.*"));
    assertTrue(output, output.contains("} catch (java.lang.Exception e) {"));
  }

  /**
   * Tests a {@code catch} block that rethrows an exception whose stack trace does not mention the
   * test method. The writer cannot determine which line failed, so it comments out the body of the
   * test method, and it leaves every other test method unchanged unless that method also fails.
   */
  @Test
  public void stackTraceLacksTestMethod() throws IOException {
    String source =
        String.join(
            Globals.lineSep,
            "@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)",
            "public class FlakyTrace {",
            "    static final RuntimeException CACHED = new RuntimeException(\"cached\");",
            "",
            "    static {",
            "        CACHED.setStackTrace(new StackTraceElement[0]);",
            "    }",
            "",
            "    static void throwsCached() throws Exception {",
            "        throw CACHED;",
            "    }",
            "",
            "    @org.junit.Test",
            "    public void test1() throws Throwable {",
            "        int first = 1;",
            "        try {",
            "            throwsCached();",
            "            org.junit.Assert.fail(\"Expected exception\");",
            "        } catch (java.lang.Exception e) {",
            "            if (!e.getClass().getName().equals(\"pkg.Inaccessible\")) {",
            "                throw e;",
            "            }",
            "        }",
            "    }",
            "",
            "    @org.junit.Test",
            "    public void test2() throws Throwable {",
            "        int second = 2;",
            "        org.junit.Assert.assertTrue(second == 3);",
            "    }",
            "}",
            "");
    FailingAssertionCommentWriter writer =
        new FailingAssertionCommentWriter(
            new TestEnvironment(System.getProperty("junit.classpath")),
            new JavaFileWriter(outputDir.getRoot().toString()));

    Path file = writer.writeClassCode(null, "FlakyTrace", source);

    String output = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    assertEquals(new HashSet<>(Arrays.asList("test1", "test2")), writer.getFlakyTestNames());
    assertTrue(output, output.matches("(?s).*// flaky [^\n]*throwsCached\\(\\);.*"));
    assertTrue(output, output.matches("(?s).*// flaky [^\n]*throw e;.*"));
    // The writer comments out only the failing line of a test method that the stack trace mentions.
    assertTrue(output, output.contains(Globals.lineSep + "        int second = 2;"));
    assertTrue(output, output.matches("(?s).*// flaky [^\n]*assertTrue\\(second == 3\\);.*"));
  }

  /**
   * Tests assertions whose messages contain a line that looks like the header that JUnit prints for
   * a failure. The writer must comment out only the failing line of each test method.
   */
  @Test
  public void messageLooksLikeFailureHeader() throws IOException {
    String source =
        String.join(
            Globals.lineSep,
            "@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)",
            "public class FlakyMessage {",
            "    @org.junit.Test",
            "    public void test1() throws Throwable {",
            "        int first = 1;",
            "        org.junit.Assert.fail(\"one\\n2) test3(FlakyMessage)\\nend\");",
            "    }",
            "",
            "    @org.junit.Test",
            "    public void test2() throws Throwable {",
            "        int second = 2;",
            "        org.junit.Assert.fail(\"two\\n3) test3(FlakyMessage)\\nend\");",
            "    }",
            "",
            "    @org.junit.Test",
            "    public void test3() throws Throwable {",
            "        int third = 3;",
            "    }",
            "}",
            "");
    FailingAssertionCommentWriter writer =
        new FailingAssertionCommentWriter(
            new TestEnvironment(System.getProperty("junit.classpath")),
            new JavaFileWriter(outputDir.getRoot().toString()));

    Path file = writer.writeClassCode(null, "FlakyMessage", source);

    String output = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    assertEquals(new HashSet<>(Arrays.asList("test1", "test2")), writer.getFlakyTestNames());
    assertTrue(output, output.contains(Globals.lineSep + "        int first = 1;"));
    assertTrue(output, output.contains(Globals.lineSep + "        int second = 2;"));
    assertTrue(output, output.contains(Globals.lineSep + "        int third = 3;"));
    assertTrue(output, output.matches("(?s).*// flaky [^\n]*fail\\(\"one.*"));
    assertTrue(output, output.matches("(?s).*// flaky [^\n]*fail\\(\"two.*"));
  }

  /**
   * Tests an exception whose cause has a message that contains a line that looks like the header
   * that JUnit prints for the next failure. JUnit prints the message of the cause after the stack
   * frame of the test method. The writer must comment out only the failing line of each test
   * method.
   */
  @Test
  public void causeMessageLooksLikeFailureHeader() throws IOException {
    String source =
        String.join(
            Globals.lineSep,
            "@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)",
            "public class FlakyCause {",
            "    static void throwsCause() {",
            "        Exception cause = new Exception(\"cause\\n2) test3(FlakyCause)\\nend\");",
            "        throw new RuntimeException(\"one\", cause);",
            "    }",
            "",
            "    @org.junit.Test",
            "    public void test1() throws Throwable {",
            "        int first = 1;",
            "        throwsCause();",
            "    }",
            "",
            "    @org.junit.Test",
            "    public void test2() throws Throwable {",
            "        int second = 2;",
            "        org.junit.Assert.fail(\"two\");",
            "    }",
            "",
            "    @org.junit.Test",
            "    public void test3() throws Throwable {",
            "        int third = 3;",
            "    }",
            "}",
            "");
    FailingAssertionCommentWriter writer =
        new FailingAssertionCommentWriter(
            new TestEnvironment(System.getProperty("junit.classpath")),
            new JavaFileWriter(outputDir.getRoot().toString()));

    Path file = writer.writeClassCode(null, "FlakyCause", source);

    String output = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    assertEquals(new HashSet<>(Arrays.asList("test1", "test2")), writer.getFlakyTestNames());
    assertTrue(output, output.contains(Globals.lineSep + "        int first = 1;"));
    assertTrue(output, output.contains(Globals.lineSep + "        int second = 2;"));
    assertTrue(output, output.contains(Globals.lineSep + "        int third = 3;"));
    assertTrue(output, output.matches("(?s).*// flaky [^\n]*throwsCause\\(\\);.*"));
    assertTrue(output, output.matches("(?s).*// flaky [^\n]*fail\\(\"two.*"));
  }

  /**
   * Tests a failure whose stack trace is empty, followed by a failure whose message contains a line
   * that looks like the header of the latter failure. The writer must not comment out any line of a
   * test method that passes.
   */
  @Test
  public void messageLooksLikeFailureHeaderAfterEmptyStackTrace() throws IOException {
    String source =
        String.join(
            Globals.lineSep,
            "@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)",
            "public class FlakyEmptyTrace {",
            "    static final RuntimeException CACHED = new RuntimeException(\"cached\");",
            "",
            "    static {",
            "        CACHED.setStackTrace(new StackTraceElement[0]);",
            "    }",
            "",
            "    @org.junit.Test",
            "    public void test1() throws Throwable {",
            "        int first = 1;",
            "        throw CACHED;",
            "    }",
            "",
            "    @org.junit.Test",
            "    public void test2() throws Throwable {",
            "        int second = 2;",
            "        org.junit.Assert.fail(\"two\\n2) test3(FlakyEmptyTrace)\\nend\");",
            "    }",
            "",
            "    @org.junit.Test",
            "    public void test3() throws Throwable {",
            "        int third = 3;",
            "    }",
            "}",
            "");
    FailingAssertionCommentWriter writer =
        new FailingAssertionCommentWriter(
            new TestEnvironment(System.getProperty("junit.classpath")),
            new JavaFileWriter(outputDir.getRoot().toString()));

    Path file = writer.writeClassCode(null, "FlakyEmptyTrace", source);

    String output = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    assertEquals(new HashSet<>(Arrays.asList("test1", "test2")), writer.getFlakyTestNames());
    assertTrue(output, output.matches("(?s).*// flaky [^\n]*throw CACHED;.*"));
    assertTrue(output, output.contains(Globals.lineSep + "        int second = 2;"));
    assertTrue(output, output.contains(Globals.lineSep + "        int third = 3;"));
    assertTrue(output, output.matches("(?s).*// flaky [^\n]*fail\\(\"two.*"));
  }

  /**
   * Tests a failure whose stack trace is empty and whose message contains lines that look like
   * headers for other test methods that fail. The writer must not use the stack trace of a later
   * failure for the former one.
   */
  @Test
  public void emptyStackTraceMessageLooksLikeFailureHeader() throws IOException {
    String source =
        String.join(
            Globals.lineSep,
            "@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)",
            "public class FlakyBorrowed {",
            "    @org.junit.Test",
            "    public void test1() throws Throwable {",
            "        String message = \"1\\n1) test2(FlakyBorrowed)\\n2) test3(FlakyBorrowed)\";",
            "        RuntimeException e = new RuntimeException(message);",
            "        e.setStackTrace(new StackTraceElement[0]);",
            "        throw e;",
            "    }",
            "",
            "    @org.junit.Test",
            "    public void test2() throws Throwable {",
            "        int second = 2;",
            "        org.junit.Assert.fail(\"two\");",
            "    }",
            "",
            "    @org.junit.Test",
            "    public void test3() throws Throwable {",
            "        int third = 3;",
            "        org.junit.Assert.fail(\"three\");",
            "    }",
            "}",
            "");
    FailingAssertionCommentWriter writer =
        new FailingAssertionCommentWriter(
            new TestEnvironment(System.getProperty("junit.classpath")),
            new JavaFileWriter(outputDir.getRoot().toString()));

    Path file = writer.writeClassCode(null, "FlakyBorrowed", source);

    String output = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    assertEquals(
        new HashSet<>(Arrays.asList("test1", "test2", "test3")), writer.getFlakyTestNames());
    assertTrue(output, output.matches("(?s).*// flaky [^\n]*throw e;.*"));
    assertTrue(output, output.contains(Globals.lineSep + "        int second = 2;"));
    assertTrue(output, output.contains(Globals.lineSep + "        int third = 3;"));
    assertTrue(output, output.matches("(?s).*// flaky [^\n]*fail\\(\"two.*"));
    assertTrue(output, output.matches("(?s).*// flaky [^\n]*fail\\(\"three.*"));
  }

  /**
   * Tests an exception whose stack trace mentions a different test method, but whose cause has a
   * stack trace that mentions the failing test method. The writer must comment out only the failing
   * line.
   */
  @Test
  public void causeStackTraceMentionsTestMethod() throws IOException {
    String source =
        String.join(
            Globals.lineSep,
            "@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)",
            "public class FlakyCachedCause {",
            "    static int state = 0;",
            "    static Throwable cached;",
            "",
            "    @org.junit.Test",
            "    public void test1() throws Throwable {",
            "        cached = new RuntimeException(\"cached\");",
            "    }",
            "",
            "    @org.junit.Test",
            "    public void test2() throws Throwable {",
            "        state = 2;",
            "        throw cached.initCause(new RuntimeException(\"cause\"));",
            "    }",
            "",
            "    @org.junit.Test",
            "    public void test3() throws Throwable {",
            "        org.junit.Assert.assertEquals(2, state);",
            "    }",
            "}",
            "");
    FailingAssertionCommentWriter writer =
        new FailingAssertionCommentWriter(
            new TestEnvironment(System.getProperty("junit.classpath")),
            new JavaFileWriter(outputDir.getRoot().toString()));

    Path file = writer.writeClassCode(null, "FlakyCachedCause", source);

    String output = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    assertEquals(Collections.singleton("test2"), writer.getFlakyTestNames());
    assertTrue(output, output.contains(Globals.lineSep + "        state = 2;"));
    assertTrue(output, output.matches("(?s).*// flaky [^\n]*throw cached.*"));
    assertTrue(output, output.contains(Globals.lineSep + "        org.junit.Assert.assertEquals"));
  }

  /**
   * Tests a fixture method that throws an exception. Commenting out the body of the test method
   * does not prevent the failure, so the writer must fail rather than run the test again and again.
   */
  @Test(timeout = 60000)
  public void fixtureThrows() {
    String source =
        String.join(
            Globals.lineSep,
            "public class FlakyFixture {",
            "    @org.junit.Before",
            "    public void setUp() {",
            "        throw new RuntimeException(\"in fixture\");",
            "    }",
            "",
            "    @org.junit.Test",
            "    public void test1() throws Throwable {",
            "        int first = 1;",
            "    }",
            "}",
            "");
    FailingAssertionCommentWriter writer =
        new FailingAssertionCommentWriter(
            new TestEnvironment(System.getProperty("junit.classpath")),
            new JavaFileWriter(outputDir.getRoot().toString()));

    RandoopBug e =
        assertThrows(RandoopBug.class, () -> writer.writeClassCode(null, "FlakyFixture", source));
    assertTrue(e.getMessage(), e.getMessage().contains("test1"));
  }
}
