package randoop.output;

import static org.junit.Assert.assertEquals;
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
}
