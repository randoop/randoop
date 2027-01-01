package randoop.output;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import randoop.Globals;
import randoop.execution.TestEnvironment;
import randoop.main.RandoopBug;

/**
 * Tests how {@link FailingAssertionCommentWriter} handles a test class that does not compile, that
 * times out, or that contains a flaky statement.
 */
public class FailingAssertionCommentWriterTest {

  /** The directory for the output of the writer. */
  @Rule public TemporaryFolder outputDir = new TemporaryFolder();

  /**
   * A {@code catch} clause that is illegal in the original test class indicates a bug in Randoop,
   * so the writer reports it. The writer does not leave the uncompilable class in the output
   * directory.
   */
  @Test
  public void illegalCatchClauseInOriginalClass() {
    String source = testClass("IllegalCatch", "boolean boolean0 = \"a\".isEmpty();");
    RandoopBug e =
        assertThrows(
            RandoopBug.class, () -> newWriter().writeClassCode(null, "IllegalCatch", source));
    assertTrue(
        e.getMessage(),
        e.getMessage().contains("is never thrown in body of corresponding try statement"));
    assertArrayEquals(new String[0], outputDir.getRoot().list());
  }

  /**
   * If the writer replaces a call by a comment, then a {@code catch} clause can become illegal. The
   * writer makes the clause catch {@code Exception}.
   */
  @Test
  public void catchClauseThatBecomesIllegal() throws IOException {
    // The call throws NullPointerException, so the test fails.
    String source =
        testClass(
            "FlakyCatch",
            "boolean boolean0 = new java.io.FileInputStream((String) null).markSupported();");
    FailingAssertionCommentWriter writer = newWriter();
    Path file = writer.writeClassCode(null, "FlakyCatch", source);
    String output = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    assertTrue(output, output.contains("// flaky (is never thrown in body"));
    assertEquals(Collections.singleton("test1"), writer.getFlakyTestNames());
  }

  /**
   * If a flaky statement declares a variable, then the writer retains the declaration, because a
   * later statement might use the variable. The writer replaces only the initializer.
   */
  @Test
  public void flakyDeclaration() throws IOException {
    assertFlakyDeclaration("int", "0");
    assertFlakyDeclaration("double[][]", "null");
    assertFlakyDeclaration("java.util.Map<String,? extends int[]>[]", "null");
    assertFlakyDeclaration("Outer<String>.Inner", "null");
    assertFlakyDeclaration("Outer<String>.Inner[][]", "null");
    assertFlakyDeclaration("Outer<? super Integer>.Inner.Innermost", "null");
    assertFlakyDeclaration("Outer<String>.Generic<Integer>", "null");
    assertFlakyDeclaration("Outer<String>.Generic<Integer>.Innermost", "null");
    assertFlakyDeclaration("Outer<Outer<String>.Inner>.Inner", "null");
    assertFlakyDeclaration("java.util.List<Outer<String>.Inner>", "null");
  }

  /** If a flaky statement is not a declaration, then the writer comments out the statement. */
  @Test
  public void flakyAssignment() throws IOException {
    String statement = "Outer.field = Outer.fail(\"Outer<String>.Inner x = y;\");";
    String output = writeFlakyClass(statement);
    assertTrue(output, output.contains("// flaky \"1) test1(Flaky)\":         " + statement));
  }

  /**
   * Asserts that the writer replaces the initializer of a flaky declaration.
   *
   * @param type the type of the variable that the declaration declares
   * @param newInitializer the initializer that the writer should create
   * @throws IOException if the output of the writer cannot be read
   */
  private void assertFlakyDeclaration(String type, String newInitializer) throws IOException {
    String initializer = "Outer.fail(\"a<b>.c d = e; '>'\");";
    String output =
        writeFlakyClass(
            type + " x = " + initializer, "java.util.Objects.requireNonNull(\"\" + x);");
    String expected =
        type + " x = " + newInitializer + "; // flaky \"1) test1(Flaky)\": " + initializer;
    assertTrue(output, output.contains(expected));
  }

  /**
   * Returns the output of the writer for a JUnit test class whose only test executes {@code
   * statements}. The statements can use the generic class {@code Outer}, whose method {@code fail}
   * throws an exception.
   *
   * @param statements statements, each of which fits on one line
   * @return the source code that the writer writes
   * @throws IOException if the output of the writer cannot be read
   */
  private String writeFlakyClass(String... statements) throws IOException {
    String source =
        String.join(
            Globals.lineSep,
            "public class Flaky {",
            "    @org.junit.Test",
            "    public void test1() throws Throwable {",
            "        " + String.join(Globals.lineSep + "        ", statements),
            "    }",
            "}",
            "class Outer<T> {",
            "    static Object field;",
            "    static <R> R fail(String message) {",
            "        throw new IllegalStateException(message);",
            "    }",
            "    class Inner {",
            "        class Innermost {}",
            "    }",
            "    class Generic<U> {",
            "        class Innermost {}",
            "    }",
            "}",
            "");
    Path file = newWriter().writeClassCode(null, "Flaky", source);
    return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
  }

  /**
   * If a test class times out, then the writer retains the source code of the test class and prints
   * the name of the directory that contains it, so that a user can determine which call hangs. The
   * writer does not write the test class to the output directory.
   */
  @Test
  public void timeoutRetainsSource() throws IOException {
    String source =
        testClass("Hang", "new java.io.StringReader(\"\").read(); Thread.sleep(Long.MAX_VALUE);");
    TestEnvironment testEnvironment = new TestEnvironment(System.getProperty("junit.classpath"));
    testEnvironment.setTimeoutMillis(2000);
    FailingAssertionCommentWriter writer =
        new FailingAssertionCommentWriter(
            testEnvironment, new JavaFileWriter(outputDir.getRoot().toString()));

    ByteArrayOutputStream stdoutBytes = new ByteArrayOutputStream();
    PrintStream originalStdout = System.out;
    Error e;
    try (PrintStream capture = new PrintStream(stdoutBytes, true, "UTF-8")) {
      System.setOut(capture);
      e = assertThrows(Error.class, () -> writer.writeClassCode(null, "Hang", source));
    } finally {
      System.setOut(originalStdout);
    }
    assertTrue(e.getMessage(), e.getMessage().contains("timed out"));

    String stdout = stdoutBytes.toString("UTF-8");
    Matcher matcher = Pattern.compile("test class Hang are in directory (.*)").matcher(stdout);
    assertTrue(stdout, matcher.find());
    Path retained = Paths.get(matcher.group(1).trim(), "Hang.java");
    String retainedSource = new String(Files.readAllBytes(retained), StandardCharsets.UTF_8);
    assertEquals(source.trim(), retainedSource.trim());
    assertArrayEquals(new String[0], outputDir.getRoot().list());
  }

  /**
   * Returns a writer that writes to {@link #outputDir}.
   *
   * @return a writer that writes to {@link #outputDir}
   */
  private FailingAssertionCommentWriter newWriter() {
    return new FailingAssertionCommentWriter(
        new TestEnvironment(System.getProperty("junit.classpath")),
        new JavaFileWriter(outputDir.getRoot().toString()));
  }

  /**
   * Returns the source code of a JUnit test class whose only test executes {@code statement} within
   * a {@code try} statement that catches {@code java.io.IOException}.
   *
   * @param className the simple name of the test class
   * @param statement a statement that fits on one line
   * @return the source code of a JUnit test class
   */
  private static String testClass(String className, String statement) {
    return String.join(
        Globals.lineSep,
        "public class " + className + " {",
        "    @org.junit.Test",
        "    public void test1() throws Throwable {",
        "        try {",
        "            " + statement,
        "        } catch (java.io.IOException e) {",
        "        }",
        "    }",
        "}",
        "");
  }
}
