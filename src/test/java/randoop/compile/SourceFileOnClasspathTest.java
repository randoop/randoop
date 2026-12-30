package randoop.compile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import javax.tools.ToolProvider;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Tests that Randoop's compilers use the class file of a class on the classpath, even if the
 * classpath also contains a newer source file for the class. The source file might not compile, and
 * Randoop tests the class file.
 */
public class SourceFileOnClasspathTest {

  /** Source code that compiles against the class file of {@code p.A}. */
  private static final String CLIENT = "public class Client { int i = new p.A().f(); }";

  /** The directory that contains the classpath directory and the output directory. */
  @Rule public TemporaryFolder tempDir = new TemporaryFolder();

  /** Compiler options that set the classpath to a directory that contains {@code p.A}. */
  private List<String> compilerOptions;

  /** Creates a class file for {@code p.A}, and a newer source file that does not compile. */
  @Before
  public void createClassAndNewerSource() throws IOException {
    Path classpathDir = tempDir.newFolder("classpath").toPath();
    compilerOptions = Arrays.asList("-classpath", classpathDir.toString());
    Path source = Files.createDirectory(classpathDir.resolve("p")).resolve("A.java");
    write(source, "package p; public class A { public int f() { return 1; } }");
    int status =
        ToolProvider.getSystemJavaCompiler()
            .run(null, null, null, "-d", classpathDir.toString(), source.toString());
    assertEquals(0, status);
    write(source, "package p; public class A { public int f() { return \"edited\"; } }");
    File classFile = classpathDir.resolve("p").resolve("A.class").toFile();
    assertTrue(source.toFile().setLastModified(classFile.lastModified() + 10000));
  }

  /** Tests {@link SequenceCompiler}. */
  @Test
  public void sequenceCompilerIgnoresSourceFile() throws IOException {
    try (SequenceCompiler compiler = new SequenceCompiler(compilerOptions)) {
      CompilationError error = compiler.getCompilationError("Client", CLIENT);
      assertNull(error == null ? null : error.message, error);
    }
  }

  /** Tests {@link FileCompiler}. */
  @Test
  public void fileCompilerIgnoresSourceFile() throws IOException {
    Path outputDir = tempDir.newFolder("output").toPath();
    Path client = outputDir.resolve("Client.java");
    write(client, CLIENT);
    new FileCompiler(compilerOptions).compile(client, outputDir);
    assertTrue(Files.exists(outputDir.resolve("Client.class")));
  }

  /**
   * Writes text to a file.
   *
   * @param file the file to write
   * @param text the new contents of {@code file}
   */
  private static void write(Path file, String text) throws IOException {
    Files.write(file, text.getBytes(StandardCharsets.UTF_8));
  }
}
