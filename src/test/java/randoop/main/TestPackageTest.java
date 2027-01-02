package randoop.main;

import static org.junit.Assert.assertEquals;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.checkerframework.checker.signature.qual.ClassGetName;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import randoop.main.uninitializable.GoodInitializer;

/** Tests the {@code --test-package} and {@code --testjar} command-line options. */
public class TestPackageTest {

  /** The package to test, some of whose classes cannot be initialized. */
  private static final String PACKAGE_NAME = "randoop.main.uninitializable";

  /** Holds the jar file that a test creates. */
  @Rule public TemporaryFolder tempFolder = new TemporaryFolder();

  /** The value of the {@code java.class.path} property before the test. */
  private String savedClassPath;

  /** Sets {@code --test-package}. */
  @Before
  public void setUp() {
    savedClassPath = System.getProperty("java.class.path");
    GenInputsAbstract.test_package.add(PACKAGE_NAME);
  }

  /** Restores the state that the test changed. */
  @After
  public void tearDown() {
    System.setProperty("java.class.path", savedClassPath);
    GenInputsAbstract.test_package.clear();
    GenInputsAbstract.testjar.clear();
  }

  /** Randoop ignores a class in a directory if the class cannot be initialized. */
  @Test
  public void uninitializableClassInDirectory() throws Exception {
    checkClassnames(classDirectory());
  }

  /** Randoop ignores a class in a jar file if the class cannot be initialized. */
  @Test
  public void uninitializableClassInJar() throws Exception {
    checkClassnames(createJar());
  }

  /**
   * {@code --test-package} does not select a class in a jar file merely because the argument is a
   * prefix of the class name.
   */
  @Test
  public void packageNameIsPrefixOfClassName() throws Exception {
    GenInputsAbstract.test_package.clear();
    // These are prefixes of the names of an accessible class and an inaccessible class.
    GenInputsAbstract.test_package.add(PACKAGE_NAME + ".Good");
    GenInputsAbstract.test_package.add(PACKAGE_NAME + ".Package");
    System.setProperty("java.class.path", createJar().toString());
    Set<@ClassGetName String> inaccessibleClassnames = new LinkedHashSet<>();
    assertEquals(
        Collections.emptySet(),
        GenInputsAbstract.getClassnamesFromArgs(IS_PUBLIC, inaccessibleClassnames));
    assertEquals(Collections.emptySet(), inaccessibleClassnames);
  }

  /** {@code --testjar} treats each class as {@code --test-package} does. */
  @Test
  public void testjar() throws Exception {
    GenInputsAbstract.test_package.clear();
    GenInputsAbstract.testjar.add(createJar());
    checkClassnames(classDirectory());
  }

  /**
   * Checks that the command-line options select only the accessible class that can be initialized,
   * and that they report the inaccessible class.
   *
   * @param classPath the directory or jar file that contains the package
   */
  private static void checkClassnames(Path classPath) throws RandoopClassNameError {
    System.setProperty("java.class.path", classPath.toString());
    Set<@ClassGetName String> inaccessibleClassnames = new LinkedHashSet<>();
    assertEquals(
        Collections.singleton(GoodInitializer.class.getName()),
        GenInputsAbstract.getClassnamesFromArgs(IS_PUBLIC, inaccessibleClassnames));
    assertEquals(Collections.singleton(PACKAGE_NAME + ".PackagePrivate"), inaccessibleClassnames);
  }

  /**
   * Returns the directory that contains the compiled classes of the package.
   *
   * @return the root directory of the compiled test classes
   */
  private static Path classDirectory() throws Exception {
    return Paths.get(
        GoodInitializer.class.getProtectionDomain().getCodeSource().getLocation().toURI());
  }

  /**
   * Returns a jar file that contains the package.
   *
   * @return a jar file that contains the classes in the package
   */
  private Path createJar() throws Exception {
    Path jar = tempFolder.getRoot().toPath().resolve("uninitializable.jar");
    String directory = PACKAGE_NAME.replace('.', '/');
    try (OutputStream out = Files.newOutputStream(jar);
        JarOutputStream jarOut = new JarOutputStream(out)) {
      for (String simpleName :
          new String[] {
            "BadInitializer",
            "GoodInitializer",
            "PackagePrivate",
            "ThrowsError",
            "UsesBadInitializer"
          }) {
        String entryName = directory + "/" + simpleName + ".class";
        jarOut.putNextEntry(new JarEntry(entryName));
        jarOut.write(Files.readAllBytes(classDirectory().resolve(entryName)));
        jarOut.closeEntry();
      }
    } catch (IOException e) {
      throw new AssertionError("cannot create " + jar, e);
    }
    return jar;
  }
}
