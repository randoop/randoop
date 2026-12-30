package randoop.sequence;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.annotation.ElementType;
import java.lang.annotation.Target;
import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.function.Supplier;
import javax.xml.stream.XMLInputFactory;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.junit.Test;
import randoop.DummyVisitor;
import randoop.compile.SequenceCompiler;
import randoop.condition.RandoopSpecificationError;
import randoop.main.GenInputsAbstract;
import randoop.main.GenTests;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.reflection.AccessibilityPredicate;
import randoop.reflection.OmitMethodsPredicate;
import randoop.test.ContractSet;
import randoop.test.TestCheckGenerator;
import randoop.util.MultiMap;

/**
 * Tests that {@link ExecutableSequence#castToRunTimeType} performs a cast exactly when source code
 * in a generated test can perform the cast and the run-time type is not generic.
 */
public class RunTimeCastTest {

  /** An annotation on a package, for which the compiler creates a class file. */
  @Target(ElementType.PACKAGE)
  public @interface PackageAnnotation {}

  /** The predicate for a test that is in the package of this class. */
  private static final AccessibilityPredicate SAME_PACKAGE =
      new AccessibilityPredicate.PackageAccessibilityPredicate("randoop.sequence");

  /** The simple name of a class that Randoop's class loader finds but cannot load. */
  private static final String UNLOADABLE = "UnloadableFromClasspath";

  /** The name of {@link Values}, as it appears in source code. */
  private static final String VALUES = "randoop.sequence.RunTimeCastTest.Values.";

  /** Each method returns a value whose run-time type differs from its declared type. */
  @SuppressWarnings({"rawtypes", "unchecked"}) // test input
  public static class Values {

    public static class Visible {}

    public static class StringList extends ArrayList<String> {
      private static final long serialVersionUID = 0;
    }

    public static class IntegerList extends ArrayList<Integer> {
      private static final long serialVersionUID = 0;
    }

    public static class RawList extends ArrayList {
      private static final long serialVersionUID = 0;
    }

    public static class GenericOuter<T> {
      public class Inner {}

      public static class Nested {}
    }

    static class PackagePrivate {
      public static class PublicMember {}
    }

    private static class Private {
      public static class PublicMember {}
    }

    public static Object bitSet() {
      return new BitSet();
    }

    public static Object visible() {
      return new Visible();
    }

    public static Object visibleArray() {
      return new Visible[0][0];
    }

    public static Object primitiveArray() {
      return new int[0][0];
    }

    public static Object nestedInGeneric() {
      return new GenericOuter.Nested();
    }

    public static List<String> stringList() {
      return new StringList();
    }

    public static List<String> rawList() {
      return new RawList();
    }

    public static List<String> integerList() {
      return (List) new IntegerList();
    }

    public static List<String>[] rawListArray() {
      return new RawList[0];
    }

    public static List<String>[][] rawListNestedArray() {
      return new RawList[0][];
    }

    public static List<String>[] integerListArray() {
      return (List[]) new IntegerList[0];
    }

    public static Object packagePrivate() {
      return new PackagePrivate();
    }

    public static Object packagePrivateArray() {
      return new PackagePrivate[0];
    }

    public static Object memberOfPackagePrivate() {
      return new PackagePrivate.PublicMember();
    }

    public static Object privateClass() {
      return new Private();
    }

    public static Object memberOfPrivate() {
      return new Private.PublicMember();
    }

    public static Object unexported() {
      return StandardCharsets.UTF_8;
    }

    public static Object unexportedArray() {
      return Array.newInstance(StandardCharsets.UTF_8.getClass(), 0);
    }

    /** The Java 8 compiler hides the class. Under later versions, the class is unexported. */
    public static Object hiddenByCompiler() {
      return XMLInputFactory.newInstance();
    }

    /** The compiler generates a synthetic interface, and a class file, for an annotated package. */
    public static Object syntheticArray() throws ClassNotFoundException {
      return Array.newInstance(Class.forName("randoop.sequence.annotatedpackage.package-info"), 0);
    }

    public static Object localClass() {
      class Local {}
      return new Local();
    }

    public static Object memberOfLocalClass() {
      class Local {
        class Member {}
      }
      return new Local().new Member();
    }

    public static Object localClassArray() {
      class Local {}
      return new Local[0];
    }

    public static Object anonymousClass() {
      return new Object() {};
    }

    public static Supplier<String> lambda() {
      return () -> "lambda";
    }

    public static Object proxy() {
      return Proxy.newProxyInstance(
          Values.class.getClassLoader(),
          new Class<?>[] {Runnable.class},
          (proxy, method, args) -> null);
    }

    public static Object otherLoader() throws ReflectiveOperationException {
      return new CopyingLoader()
          .loadClass(Visible.class.getName())
          .getDeclaredConstructor()
          .newInstance();
    }

    /** Returns an instance of the class {@link #UNLOADABLE}, from a different class loader. */
    public static Object unloadableFromClasspath()
        throws IOException, ReflectiveOperationException {
      try (SequenceCompiler compiler = new SequenceCompiler()) {
        byte[] byteCode =
            compiler.compileToByteCode(
                UNLOADABLE, "package randoop.sequence; public class " + UNLOADABLE + " {}");
        return new DefiningLoader().define(byteCode).getDeclaredConstructor().newInstance();
      }
    }

    public static Object generic() {
      return new ArrayList<String>();
    }

    public static Object genericArray() {
      return new ArrayList<?>[0];
    }

    public static Object memberOfGeneric() {
      return new GenericOuter<String>().new Inner();
    }

    public static Iterator<String> privateMemberOfGeneric() {
      return new ArrayList<String>().iterator();
    }
  }

  /** Each method takes an argument that is not the method's output. */
  public static class Consumers {

    public static int primitiveOutput(Object o) {
      return 1;
    }

    public static String stringOutput(Object o) {
      return "x";
    }

    public static @Nullable Integer nullOutput(Object o) {
      return null;
    }

    public static void noOutput(Object o) {}

    public static Object objectOutput(Object o) {
      return new BitSet();
    }
  }

  /**
   * A class loader that defines its own copy of {@link RunTimeCastTest} and of each member class.
   */
  private static class CopyingLoader extends ClassLoader {

    /** Creates a CopyingLoader. */
    CopyingLoader() {
      super(RunTimeCastTest.class.getClassLoader());
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
      if (!name.startsWith(RunTimeCastTest.class.getName())) {
        return super.loadClass(name, resolve);
      }
      try (InputStream in = getResourceAsStream(name.replace('.', '/') + ".class")) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int b = in.read(); b != -1; b = in.read()) {
          out.write(b);
        }
        return defineClass(name, out.toByteArray(), 0, out.size());
      } catch (IOException e) {
        throw new ClassNotFoundException(name, e);
      }
    }
  }

  /** A class loader that defines a class without first asking its parent for the class. */
  private static class DefiningLoader extends ClassLoader {

    /** Creates a DefiningLoader. */
    DefiningLoader() {
      super(RunTimeCastTest.class.getClassLoader());
    }

    /**
     * Defines a class.
     *
     * @param byteCode the contents of a class file
     * @return the class
     */
    Class<?> define(byte[] byteCode) {
      return defineClass(null, byteCode, 0, byteCode.length);
    }
  }

  /** Source code in any package can name each run-time type. */
  @Test
  public void nameable() throws ReflectiveOperationException, RandoopSpecificationError {
    for (AccessibilityPredicate accessibility :
        new AccessibilityPredicate[] {IS_PUBLIC, SAME_PACKAGE}) {
      assertEquals("java.util.BitSet", castType("bitSet", accessibility));
      assertEquals(VALUES + "Visible", castType("visible", accessibility));
      assertEquals(VALUES + "Visible[][]", castType("visibleArray", accessibility));
      assertEquals("int[][]", castType("primitiveArray", accessibility));
      assertEquals(VALUES + "GenericOuter.Nested", castType("nestedInGeneric", accessibility));
      assertEquals(VALUES + "StringList", castType("stringList", accessibility));
      assertEquals(VALUES + "RawList", castType("rawList", accessibility));
      assertEquals(VALUES + "RawList[]", castType("rawListArray", accessibility));
      assertEquals(VALUES + "RawList[][]", castType("rawListNestedArray", accessibility));
    }
  }

  /**
   * Source code can name each run-time type, even if the system class loader did not load Randoop
   * and the classes under test. A build tool might run Randoop that way.
   */
  @Test
  public void nameableInOtherClassLoader() throws IOException, ReflectiveOperationException {
    List<URL> classpath = new ArrayList<>();
    for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
      classpath.add(Paths.get(entry).toUri().toURL());
    }
    // The parent loads only JDK classes, so `loader` defines its own copy of every other class.
    ClassLoader parent = ClassLoader.getSystemClassLoader().getParent();
    try (URLClassLoader loader = new URLClassLoader(classpath.toArray(new URL[0]), parent)) {
      Class<?> testClass = loader.loadClass(RunTimeCastTest.class.getName());
      assertSame(loader, testClass.getClassLoader());
      testClass.getMethod("nameable").invoke(testClass.getDeclaredConstructor().newInstance());
    }
  }

  /** Only source code in the same package can name each run-time type. */
  @Test
  public void packagePrivate() throws ReflectiveOperationException, RandoopSpecificationError {
    assertNull(castType("packagePrivate", IS_PUBLIC));
    assertNull(castType("packagePrivateArray", IS_PUBLIC));
    assertNull(castType("memberOfPackagePrivate", IS_PUBLIC));
    assertEquals(VALUES + "PackagePrivate", castType("packagePrivate", SAME_PACKAGE));
    assertEquals(VALUES + "PackagePrivate[]", castType("packagePrivateArray", SAME_PACKAGE));
    assertEquals(
        VALUES + "PackagePrivate.PublicMember", castType("memberOfPackagePrivate", SAME_PACKAGE));
  }

  /** No source code can name the run-time type, or its type arguments are not known. */
  @Test
  public void notNameable() throws ReflectiveOperationException, RandoopSpecificationError {
    for (String methodName :
        new String[] {
          "privateClass",
          "memberOfPrivate",
          "unexported",
          "unexportedArray",
          "hiddenByCompiler",
          "syntheticArray",
          "localClass",
          "memberOfLocalClass",
          "localClassArray",
          "anonymousClass",
          "lambda",
          "proxy",
          "otherLoader",
          "generic",
          "genericArray",
          "memberOfGeneric",
          "privateMemberOfGeneric"
        }) {
      assertNull(methodName, castType(methodName, IS_PUBLIC));
      assertNull(methodName, castType(methodName, SAME_PACKAGE));
    }
  }

  /** The classpath contains a copy of the run-time class, but the copy cannot be loaded. */
  @Test
  public void unloadableFromClasspath()
      throws IOException,
          RandoopSpecificationError,
          ReflectiveOperationException,
          URISyntaxException {
    Path classpathDir =
        Paths.get(
            RunTimeCastTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    Path classFile = classpathDir.resolve("randoop/sequence/" + UNLOADABLE + ".class");
    Files.write(classFile, new byte[] {0}); // a malformed class file
    try {
      assertThrows(
          LinkageError.class,
          () ->
              Class.forName(
                  "randoop.sequence." + UNLOADABLE,
                  false,
                  ExecutableSequence.class.getClassLoader()));
      assertNull(castType("unloadableFromClasspath", IS_PUBLIC));
    } finally {
      Files.delete(classFile);
    }
  }

  /** Even source code in the package of a synthetic class cannot name the class. */
  @Test
  public void synthetic() throws ReflectiveOperationException, RandoopSpecificationError {
    AccessibilityPredicate annotatedPackage =
        new AccessibilityPredicate.PackageAccessibilityPredicate(
            "randoop.sequence.annotatedpackage");
    assertNull(castType("syntheticArray", annotatedPackage));
  }

  /** The value does not belong to its declared type, so Java forbids the cast. */
  @Test
  public void illegalCast() throws ReflectiveOperationException, RandoopSpecificationError {
    assertNull(castType("integerList", IS_PUBLIC));
    assertNull(castType("integerListArray", IS_PUBLIC));
  }

  /**
   * {@code castToRunTimeType} casts only the output of the last statement, never an input, even if
   * the input's run-time type differs from the input's declared type.
   */
  @Test
  public void castsOnlyOutput() throws ReflectiveOperationException, RandoopSpecificationError {
    for (String methodName :
        new String[] {"primitiveOutput", "stringOutput", "nullOutput", "noOutput"}) {
      assertNull(methodName, consumerCastType(methodName));
    }
    assertEquals("java.util.BitSet", consumerCastType("objectOutput"));
  }

  /**
   * Calls a method of {@link Consumers} on the result of {@link Values#visible}, then casts the
   * output of the call to its run-time type.
   *
   * @param methodName the name of a method of {@link Consumers}
   * @return the type of the cast, as it appears in source code, or null if there is no cast
   */
  private static @Nullable String consumerCastType(String methodName)
      throws ReflectiveOperationException, RandoopSpecificationError {
    Sequence sequence =
        new Sequence()
            .extend(
                TypedOperation.forMethod(Values.class.getMethod("visible")),
                Collections.emptyList());
    sequence =
        sequence.extend(
            TypedOperation.forMethod(Consumers.class.getMethod(methodName, Object.class)),
            Collections.singletonList(sequence.getLastVariable()));
    return castType(methodName, sequence, IS_PUBLIC);
  }

  /**
   * Calls a method of {@link Values}, then casts the result to its run-time type.
   *
   * @param methodName the name of a method of {@link Values} that has no formal parameters
   * @param accessibility decides which classes a generated test can name
   * @return the type of the cast, as it appears in source code, or null if there is no cast
   */
  private static @Nullable String castType(String methodName, AccessibilityPredicate accessibility)
      throws ReflectiveOperationException, RandoopSpecificationError {
    Method method = Values.class.getMethod(methodName);
    TypedClassOperation operation = TypedOperation.forMethod(method);
    Sequence sequence = new Sequence().extend(operation, Collections.emptyList());
    return castType(methodName, sequence, accessibility);
  }

  /**
   * Executes a sequence, then casts its output to its run-time type.
   *
   * @param description a description of {@code sequence}; used for diagnostics
   * @param sequence a sequence that executes normally
   * @param accessibility decides which classes a generated test can name
   * @return the type of the cast, as it appears in source code, or null if there is no cast
   */
  private static @Nullable String castType(
      String description, Sequence sequence, AccessibilityPredicate accessibility)
      throws RandoopSpecificationError {
    ExecutableSequence es = new ExecutableSequence(sequence);
    TestCheckGenerator gen =
        GenTests.createTestCheckGenerator(
            accessibility, new ContractSet(), new MultiMap<>(), OmitMethodsPredicate.NO_OMISSION);
    es.execute(new DummyVisitor(), gen);
    assertTrue(description, es.isNormalExecution());

    boolean savedCastToRunTimeType = GenInputsAbstract.cast_to_run_time_type;
    GenInputsAbstract.cast_to_run_time_type = true;
    boolean isCast;
    try {
      isCast = es.castToRunTimeType(accessibility);
    } finally {
      GenInputsAbstract.cast_to_run_time_type = savedCastToRunTimeType;
    }
    assertEquals(description, sequence.size() + (isCast ? 1 : 0), es.sequence.size());
    if (!isCast) {
      return null;
    }
    int castIndex = sequence.size();
    // The cast applies to the output of the last statement of `sequence`.
    assertEquals(
        description,
        Collections.singletonList(es.sequence.getVariable(castIndex - 1)),
        es.sequence.getInputs(castIndex));
    return es.sequence.getStatement(castIndex).getOutputType().getFqName();
  }
}
