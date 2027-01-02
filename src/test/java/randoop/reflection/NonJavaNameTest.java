package randoop.reflection;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.apache.commons.io.IOUtils;
import org.junit.Test;
import randoop.DummyVisitor;
import randoop.condition.RandoopSpecificationError;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.test.Check;
import randoop.test.DummyCheckGenerator;
import randoop.test.ExpectedExceptionCheckGen;
import randoop.test.RegressionCaptureGenerator;
import randoop.types.ClassOrInterfaceType;
import randoop.types.Type;
import randoop.util.MultiMap;

/**
 * Tests that Randoop ignores a method, field, or enum constant whose name cannot appear in Java
 * source code, but uses the other members of the class.
 *
 * <p>A Java compiler cannot create such a name, but a compiler for another language can. For
 * example, the Kotlin compiler creates method names such as {@code foo-impl}. This test loads its
 * input, {@link NonJavaNameInput}, after replacing {@code hyphen_} by {@code hyphen-}, {@code gotX}
 * by {@code goto}, {@code acute} by {@link #ACUTE}, and {@code ign__} by {@link #IGNORABLE} in each
 * class file.
 */
public class NonJavaNameTest {

  /** A legal Java identifier that contains a non-ASCII character. */
  private static final String ACUTE = "\u00e9t\u00e9";

  /** A name that contains a soft hyphen, which a Java compiler ignores within an identifier. */
  private static final String IGNORABLE = "ign\u00ad";

  /**
   * A predicate that omits no method. Unlike {@link OmitMethodsPredicate#NO_OMISSION}, it has a
   * pattern. Comparing a method to a pattern requires a signature of the method.
   */
  private static final OmitMethodsPredicate OMIT_NOTHING =
      new OmitMethodsPredicate(Collections.singletonList(Pattern.compile("^nothing$")));

  @Test
  public void testMethodsAndFields() throws Exception {
    assertEquals(
        operationNames("<init>", ACUTE, "<get>(" + ACUTE + ")", "<set>(" + ACUTE + ")", "usable"),
        extractNames(NonJavaNameInput.Members.class));
  }

  @Test
  public void testEnumConstants() throws Exception {
    assertEquals(
        operationNames(ACUTE, "USABLE", "usable", "makeArray", "makeHyphen", "makeUsable"),
        extractNames(NonJavaNameInput.Constants.class));
  }

  /** Tests that no assertion names an enum constant whose name cannot appear in source code. */
  @Test
  public void testEnumAssertion() throws Exception {
    Class<?> renamed = new RenamingLoader().loadClass(NonJavaNameInput.Constants.class.getName());
    assertFalse(assertionCode(renamed.getMethod("makeHyphen")).contains("hyphen-constant"));
    assertFalse(assertionCode(renamed.getMethod("makeArray")).contains("hyphen-constant"));
    assertTrue(assertionCode(renamed.getMethod("makeUsable")).contains("USABLE"));
  }

  /**
   * Tests that no assertion calls a side-effect-free method whose name cannot appear in source
   * code. A user can list such a method in the file for {@code --side-effect-free-methods}.
   */
  @Test
  public void testSideEffectFreeMethod() throws Exception {
    Class<?> renamed = new RenamingLoader().loadClass(NonJavaNameInput.Members.class.getName());
    MultiMap<Type, TypedClassOperation> sideEffectFreeMethods = new MultiMap<>();
    for (String name : Arrays.asList("goto", "usable")) {
      sideEffectFreeMethods.add(
          Type.forClass(renamed), TypedOperation.forMethod(renamed.getMethod(name)));
    }
    String code =
        assertionCode(
            TypedOperation.forConstructor(renamed.getConstructor()), sideEffectFreeMethods);
    assertFalse(code, code.contains("goto"));
    assertTrue(code, code.contains("usable"));
  }

  /**
   * Returns the code of the regression assertions for a call to {@code method}.
   *
   * @param method a static method that has no formal parameters
   * @return the code of the regression assertions for a call to {@code method}
   */
  private static String assertionCode(Method method) throws RandoopSpecificationError {
    return assertionCode(TypedOperation.forMethod(method), new MultiMap<>());
  }

  /**
   * Returns the code of the regression assertions for a call to {@code operation}.
   *
   * @param operation an operation that has no inputs
   * @param sideEffectFreeMethods the methods that an assertion can call, indexed by receiver type
   * @return the code of the regression assertions for a call to {@code operation}
   */
  private static String assertionCode(
      TypedClassOperation operation, MultiMap<Type, TypedClassOperation> sideEffectFreeMethods)
      throws RandoopSpecificationError {
    ExecutableSequence eseq =
        new ExecutableSequence(new Sequence().extend(operation, new ArrayList<>()));
    eseq.execute(new DummyVisitor(), new DummyCheckGenerator());
    RegressionCaptureGenerator generator =
        new RegressionCaptureGenerator(
            new ExpectedExceptionCheckGen(IS_PUBLIC),
            sideEffectFreeMethods,
            IS_PUBLIC,
            OMIT_NOTHING,
            true);
    StringJoiner code = new StringJoiner(System.lineSeparator());
    for (Check check : generator.generateTestChecks(eseq).checks()) {
      code.add(check.toCodeStringPostStatement());
    }
    return code.toString();
  }

  /**
   * Returns a set of the elements of {@code names}.
   *
   * @param names names of operations
   * @return the set of {@code names}
   */
  private static Set<String> operationNames(String... names) {
    return new TreeSet<>(Arrays.asList(names));
  }

  /**
   * Returns the names of the operations that Randoop extracts from {@code c}, after renaming the
   * members of {@code c}.
   *
   * @param c an input class
   * @return the names, without the class name, of the operations that Randoop extracts from {@code
   *     c}; omits the operations of {@code Object} and the methods of {@code Enum}
   */
  private static Set<String> extractNames(Class<?> c)
      throws ClassNotFoundException, RandoopSpecificationError {
    Class<?> renamed = new RenamingLoader().loadClass(c.getName());
    OperationExtractor extractor =
        OperationExtractor.extract(
            new ReflectionManager(IS_PUBLIC),
            ClassOrInterfaceType.forClass(renamed),
            new DefaultReflectionPredicate(),
            OMIT_NOTHING,
            IS_PUBLIC,
            null);
    Set<String> result = new TreeSet<>();
    for (TypedOperation operation : extractor.getOperations()) {
      String name = operation.getName();
      int lastDot = name.lastIndexOf('.');
      if (name.substring(0, lastDot).endsWith(c.getSimpleName())) {
        result.add(name.substring(lastDot + 1));
      }
    }
    return result;
  }

  /** Loads the input classes, after renaming their members. */
  private static class RenamingLoader extends ClassLoader {

    /** Creates a RenamingLoader. */
    RenamingLoader() {
      super(NonJavaNameTest.class.getClassLoader());
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
      if (!name.startsWith(NonJavaNameInput.class.getName())) {
        return super.loadClass(name, resolve);
      }
      Class<?> loaded = findLoadedClass(name);
      if (loaded != null) {
        return loaded;
      }
      try (InputStream in = getResourceAsStream(name.replace('.', '/') + ".class")) {
        // ISO_8859_1 maps each byte to one character and back.
        String contents = new String(IOUtils.toByteArray(in), ISO_8859_1);
        // Each replacement has the same number of bytes as the original.
        byte[] bytes =
            contents
                .replace("hyphen_", "hyphen-")
                .replace("gotX", "goto")
                .replace("acute", new String(ACUTE.getBytes(UTF_8), ISO_8859_1))
                .replace("ign__", new String(IGNORABLE.getBytes(UTF_8), ISO_8859_1))
                .getBytes(ISO_8859_1);
        return defineClass(name, bytes, 0, bytes.length);
      } catch (IOException e) {
        throw new ClassNotFoundException(name, e);
      }
    }
  }
}
