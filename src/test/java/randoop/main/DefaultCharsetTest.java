package randoop.main;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.apache.commons.io.IOUtils;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import randoop.compile.FileCompiler;

/**
 * Tests that Randoop compiles a test that contains a non-ASCII identifier, even if the default
 * charset is not UTF-8. Randoop writes each test in UTF-8.
 *
 * <p>A JVM's default charset is fixed when the JVM starts, so each test runs Randoop in a new JVM.
 */
public class DefaultCharsetTest {

  /** A JUnit test class that contains a non-ASCII identifier and a failing test method. */
  private static final String SOURCE =
      String.join(
          System.lineSeparator(),
          "import org.junit.Assert;",
          "import org.junit.Test;",
          "public class NonAscii {",
          "  static int \u00e9t\u00e9() { return 1; }",
          "  @Test public void test1() { Assert.assertEquals(2, \u00e9t\u00e9()); }",
          "}");

  /** The directory that contains the source file and the class files. */
  @Rule public TemporaryFolder tempDir = new TemporaryFolder();

  /** Tests {@link FileCompiler}. */
  @Test
  public void testFileCompiler() throws Exception {
    Path source = writeSource();
    runInAsciiJvm(CompileFile.class, source.toString());
    assertTrue(Files.exists(source.resolveSibling("NonAscii.class")));
  }

  /** Tests {@link Minimize}. */
  @Test
  public void testMinimize() throws Exception {
    Path source = writeSource();
    runInAsciiJvm(
        Main.class,
        "minimize",
        "--suitepath=" + source,
        "--suiteclasspath=" + System.getProperty("java.class.path"));
    Path minimized = source.resolveSibling("NonAsciiMinimized.java");
    assertTrue(new String(Files.readAllBytes(minimized), UTF_8).contains("\u00e9t\u00e9()"));
  }

  /** A program that compiles a Java file. */
  public static class CompileFile {

    /**
     * Compiles a Java file, writing the class files to the directory that contains the Java file.
     *
     * @param args the name of a Java file
     */
    public static void main(String[] args) {
      Path source = Paths.get(args[0]);
      new FileCompiler(Arrays.asList("-classpath", System.getProperty("java.class.path")))
          .compile(source, source.getParent());
    }
  }

  /**
   * Writes {@link #SOURCE} to a file, in UTF-8.
   *
   * @return the file
   */
  private Path writeSource() throws IOException {
    Path source = tempDir.getRoot().toPath().resolve("NonAscii.java");
    Files.write(source, SOURCE.getBytes(UTF_8));
    return source;
  }

  /**
   * Runs a program in a new JVM whose default charset is US-ASCII. Each JVM that the program starts
   * has the same default charset. Fails if the program's exit status is not 0.
   *
   * @param mainClass the class whose {@code main} method to run
   * @param args the arguments to {@code mainClass}
   */
  private static void runInAsciiJvm(Class<?> mainClass, String... args)
      throws IOException, InterruptedException {
    List<String> command = new ArrayList<>();
    command.add(Paths.get(System.getProperty("java.home"), "bin", "java").toString());
    command.add("-classpath");
    command.add(System.getProperty("java.class.path"));
    command.add(mainClass.getName());
    command.addAll(Arrays.asList(args));
    ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
    // Unlike a command-line option, this affects a `javac` process that the program starts.
    builder.environment().put("JAVA_TOOL_OPTIONS", "-Dfile.encoding=US-ASCII");
    builder.directory(new File(System.getProperty("java.io.tmpdir")));
    Process process = builder.start();
    String output;
    try (InputStream in = process.getInputStream()) {
      output = IOUtils.toString(in, UTF_8);
    }
    assertEquals(output, 0, process.waitFor());
  }
}
