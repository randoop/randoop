package randoop.instrument;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import com.beust.jcommander.internal.Console;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.bcel.classfile.JavaClass;
import org.junit.Test;

/** Tests for {@link CallReplacementTransformer}. */
public class CallReplacementTransformerTest {

  /** Calls {@code readPassword} through the {@code Console} interface, as JCommander does. */
  public static class PasswordReader {
    /**
     * Reads a password from the given console.
     *
     * @param console the console
     * @return the password
     */
    public static char[] read(Console console) {
      return console.readPassword(false);
    }
  }

  /** A console whose {@code readPassword} must not be called, because it should be replaced. */
  public static class UnreadableConsole implements Console {
    @Override
    public void print(String msg) {}

    @Override
    public void println(String msg) {}

    @Override
    public char[] readPassword(boolean echoInput) {
      throw new AssertionError("Console.readPassword was not replaced");
    }
  }

  /**
   * A class whose constructor contains a {@code new} expression for its superclass, within the
   * arguments to another constructor call.
   */
  public static class NestedNew {
    /** A reference to an Object. */
    public final AtomicReference<Object> ref;

    /** Creates a NestedNew. */
    public NestedNew() {
      ref = new AtomicReference<>(new Object());
    }

    /**
     * Reads a password from the given console.
     *
     * @param console the console
     * @return the password
     */
    public static char[] read(Console console) {
      return console.readPassword(false);
    }
  }

  /** A class each of whose constructors creates a Random and also calls another constructor. */
  @SuppressWarnings("serial")
  public static class RandomSubclass extends Random {
    /** A Random that was created by a call that should be replaced. */
    public final Random field;

    /**
     * Creates a RandomSubclass.
     *
     * @param field the value for {@link #field}
     */
    public RandomSubclass(Random field) {
      // Not a `new` expression, so this call must not be replaced.
      super();
      this.field = field;
    }

    /** Creates a RandomSubclass. The {@code this()} call has a {@code new} expression in it. */
    public RandomSubclass() {
      this(new Random());
    }

    /**
     * Creates a RandomSubclass, using {@code new} expressions for its superclass and for itself.
     *
     * @param ignored ignored
     */
    public RandomSubclass(int ignored) {
      super(new Random().nextLong());
      this.field = new RandomSubclass(new Random()).field;
    }
  }

  /** A class loader that defines a class from given bytes. */
  private static class BytesClassLoader extends ClassLoader {
    /**
     * Creates a class loader.
     *
     * @param parent the parent class loader
     */
    BytesClassLoader(ClassLoader parent) {
      super(parent);
    }

    /**
     * Defines a class from the given bytes.
     *
     * @param name the binary name of the class
     * @param bytes the class file
     * @return the class
     */
    Class<?> define(String name, byte[] bytes) {
      return defineClass(name, bytes, 0, bytes.length);
    }
  }

  /**
   * Transforms a class, then loads the result.
   *
   * @param original the class to transform
   * @param replacementFile the simple name of a replacement file in the test resources
   * @return the transformed class
   */
  private static Class<?> transformAndLoad(Class<?> original, String replacementFile)
      throws Exception {
    Path file = Paths.get("build/resources/test/randoop/instrument", replacementFile);
    Map<MethodSignature, MethodSignature> map = ReplacementFileReader.readReplacements(file);
    CallReplacementTransformer transformer =
        new CallReplacementTransformer(map, Collections.emptySet());

    String className = original.getName();
    JavaClass javaClass = ReplacementFileReader.getJavaClassFromClassname(className);
    assertNotNull("Cannot find " + className, javaClass);
    ClassLoader loader = original.getClassLoader();
    byte[] transformed =
        transformer.transform(
            loader, className.replace('.', '/'), null, null, javaClass.getBytes());
    assertNotNull("No call was replaced", transformed);
    return new BytesClassLoader(loader).define(className, transformed);
  }

  @Test
  public void jcommanderReadPasswordTest() throws Exception {
    Class<?> c = transformAndLoad(PasswordReader.class, "jcommanderreplacement.txt");
    char[] password =
        (char[]) c.getMethod("read", Console.class).invoke(null, new UnreadableConsole());
    assertArrayEquals(new char[0], password);
  }

  /**
   * Tests a constructor that creates an instance of the superclass within the arguments to another
   * constructor call.
   */
  @Test
  public void nestedNewOfSuperclassTest() throws Exception {
    Class<?> c = transformAndLoad(NestedNew.class, "jcommanderreplacement.txt");
    assertNotNull(c.getConstructor().newInstance());
    char[] password =
        (char[]) c.getMethod("read", Console.class).invoke(null, new UnreadableConsole());
    assertArrayEquals(new char[0], password);
  }

  /**
   * Tests that, within a constructor, the transformer replaces a {@code new} expression for the
   * superclass, but not a call to {@code super()} or {@code this()}.
   */
  @Test
  public void replacedNewOfSuperclassTest() throws Exception {
    Class<?> c = transformAndLoad(RandomSubclass.class, "constructorreplacement.txt");
    Field field = c.getField("field");
    // The replacement for `new Random()` uses the seed 0.
    long expected = new Random(0).nextLong();
    Random viaThis = (Random) field.get(c.getConstructor().newInstance());
    assertEquals(expected, viaThis.nextLong());
    Random viaNew = (Random) c.getConstructor(int.class).newInstance(0);
    assertEquals(new Random(expected).nextLong(), viaNew.nextLong());
    assertEquals(expected, ((Random) field.get(viaNew)).nextLong());
  }
}
