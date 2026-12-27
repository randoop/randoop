package randoop.output;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import randoop.Globals;
import randoop.execution.TestEnvironment;
import randoop.main.RandoopBug;

/** Tests how {@link FailingAssertionCommentWriter} handles a test class that does not compile. */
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
