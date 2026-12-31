package randoop.test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.io.Serializable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.StringJoiner;
import org.junit.Test;
import randoop.DummyVisitor;
import randoop.compile.SequenceCompiler;
import randoop.condition.RandoopSpecificationError;
import randoop.main.GenInputsAbstract;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.reflection.OmitMethodsPredicate;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Sequence;
import randoop.types.Type;
import randoop.util.MultiMap;

/** Tests for {@link RegressionCaptureGenerator}. */
public class RegressionCaptureGeneratorTest {

  /** Methods whose results are arrays. */
  public static class ArrayProducers {

    /**
     * Returns an array, as its declared type.
     *
     * @return an array
     */
    public static int[] asArray() {
      return new int[] {1, 2};
    }

    /**
     * Returns an array, as a non-array type.
     *
     * @return an array
     */
    public static Serializable asSerializable() {
      return new int[] {1, 2};
    }

    /**
     * Returns an array that contains a string that is longer than {@code --string-maxlen}.
     *
     * @return an array that contains a long string
     */
    public static String[] longString() {
      char[] chars = new char[GenInputsAbstract.string_maxlen + 1];
      Arrays.fill(chars, 'a');
      return new String[] {"short", new String(chars)};
    }

    /**
     * Returns an array that contains a string that looks like the result of {@code
     * Object.toString()}, which differs from run to run.
     *
     * @return an array that contains a string that looks like the result of {@code
     *     Object.toString()}
     */
    public static String[] objectToString() {
      return new String[] {"java.lang.Object@1b2c3d4e"};
    }

    /**
     * Returns an array of strings, each of which can appear in an assertion.
     *
     * @return an array of short strings
     */
    public static String[] shortStrings() {
      return new String[] {"short", null};
    }
  }

  /**
   * A class that has overloaded observers.
   *
   * @param <T> the type of an element
   */
  @SuppressWarnings({"rawtypes", "serial"})
  public static class Observed<T> extends ArrayList<T> {

    /**
     * Returns a new Observed, as a raw type.
     *
     * @return a new Observed
     */
    public static Observed make() {
      return new Observed();
    }

    /**
     * Returns "1". The compiler rejects each call as ambiguous.
     *
     * @param x a value, which is ignored
     * @return "1"
     */
    public static String ambiguous(Observed x) {
      return "1";
    }

    /**
     * Returns "2".
     *
     * @param <E> the type of an element
     * @param x a value, which is ignored
     * @return "2"
     */
    public static <E> String ambiguous(Collection<E> x) {
      return "2";
    }

    /**
     * Returns "1". The compiler rejects a call as ambiguous unless the call casts the argument.
     *
     * @param x a value, which is ignored
     * @return "1"
     */
    public static String needsCast(Observed x) {
      return "1";
    }

    /**
     * Returns "2".
     *
     * @param x a value, which is ignored
     * @return "2"
     */
    public static String needsCast(Collection<String> x) {
      return "2";
    }
  }

  /** A class that has generic observers. */
  public static class GenericObserved {

    /**
     * Returns a new GenericObserved.
     *
     * @return a new GenericObserved
     */
    public static GenericObserved make() {
      return new GenericObserved();
    }

    /**
     * Returns "1".
     *
     * @param <T> the type of the argument
     * @param x a value, which is ignored
     * @return "1"
     */
    public static <T extends GenericObserved> String bounded(T x) {
      return "1";
    }

    /**
     * Returns "1". The compiler rejects a call whose argument has type {@code GenericObserved},
     * which is not a subtype of {@code Serializable}.
     *
     * @param <T> the type of the argument
     * @param x a value, which is ignored
     * @return "1"
     */
    public static <T extends GenericObserved & Serializable> String unsatisfiedBound(T x) {
      return "1";
    }
  }

  /** A class whose observers return primitives and boxed primitives. */
  public static class ScalarObserved {

    /**
     * Returns a new ScalarObserved.
     *
     * @return a new ScalarObserved
     */
    public static ScalarObserved make() {
      return new ScalarObserved();
    }

    /**
     * Returns a value of type {@code boolean}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code boolean}
     */
    public static boolean booleanObserver(ScalarObserved x) {
      return true;
    }

    /**
     * Returns a value of type {@code Boolean}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code Boolean}
     */
    public static Boolean boxedBooleanObserver(ScalarObserved x) {
      return true;
    }

    /**
     * Returns a value of type {@code byte}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code byte}
     */
    public static byte byteObserver(ScalarObserved x) {
      return (byte) -1;
    }

    /**
     * Returns a value of type {@code Byte}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code Byte}
     */
    public static Byte boxedByteObserver(ScalarObserved x) {
      return (byte) -1;
    }

    /**
     * Returns a value of type {@code char}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code char}
     */
    public static char charObserver(ScalarObserved x) {
      return 'a';
    }

    /**
     * Returns a value of type {@code Character}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code Character}
     */
    public static Character boxedCharObserver(ScalarObserved x) {
      return 'a';
    }

    /**
     * Returns a value of type {@code double}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code double}
     */
    public static double doubleObserver(ScalarObserved x) {
      return -1.5;
    }

    /**
     * Returns a value of type {@code Double}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code Double}
     */
    public static Double boxedDoubleObserver(ScalarObserved x) {
      return -1.5;
    }

    /**
     * Returns a value of type {@code float}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code float}
     */
    public static float floatObserver(ScalarObserved x) {
      return 1.5f;
    }

    /**
     * Returns a value of type {@code Float}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code Float}
     */
    public static Float boxedFloatObserver(ScalarObserved x) {
      return 1.5f;
    }

    /**
     * Returns a value of type {@code int}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code int}
     */
    public static int intObserver(ScalarObserved x) {
      return 5;
    }

    /**
     * Returns a value of type {@code Integer}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code Integer}
     */
    public static Integer boxedIntObserver(ScalarObserved x) {
      return 5;
    }

    /**
     * Returns a value of type {@code long}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code long}
     */
    public static long longObserver(ScalarObserved x) {
      return 5L;
    }

    /**
     * Returns a value of type {@code Long}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code Long}
     */
    public static Long boxedLongObserver(ScalarObserved x) {
      return 5L;
    }

    /**
     * Returns a value of type {@code short}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code short}
     */
    public static short shortObserver(ScalarObserved x) {
      return (short) 5;
    }

    /**
     * Returns a value of type {@code Short}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code Short}
     */
    public static Short boxedShortObserver(ScalarObserved x) {
      return (short) 5;
    }

    /**
     * Returns a value of type {@code double}.
     *
     * @param x a value, which is ignored
     * @return a value of type {@code double}
     */
    public static double nanObserver(ScalarObserved x) {
      return Double.NaN;
    }
  }

  /** A class whose hash code depends on an identity hash code. */
  public static class HashCodeObserved {

    /** An object whose hash code is its identity hash code. */
    private final Object element = new Object();

    /**
     * Returns a new HashCodeObserved.
     *
     * @return a new HashCodeObserved
     */
    public static HashCodeObserved make() {
      return new HashCodeObserved();
    }

    /**
     * Returns 1.
     *
     * @return 1
     */
    public int size() {
      return 1;
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof HashCodeObserved
          && element.equals(((HashCodeObserved) other).element);
    }

    @Override
    public int hashCode() {
      return element.hashCode();
    }
  }

  /**
   * Returns the code of the regression assertions that call an observer.
   *
   * @param observedClass a class that has a static method {@code make()} that returns an instance
   *     of the class
   * @param observerName the name of an observer in {@code observedClass}, which has a parameter
   *     whose erased type is {@code observedClass}
   * @return the code of the assertions that call the observer
   */
  private static String observerCode(Class<?> observedClass, String observerName)
      throws NoSuchMethodException, RandoopSpecificationError {
    TypedClassOperation make = TypedOperation.forMethod(observedClass.getMethod("make"));
    TypedClassOperation observer =
        TypedOperation.forMethod(observedClass.getMethod(observerName, observedClass));
    MultiMap<Type, TypedClassOperation> observers = new MultiMap<>();
    observers.add(make.getOutputType(), observer);
    StringJoiner code = new StringJoiner(System.lineSeparator());
    for (String line : assertionCode(make, observers).split(System.lineSeparator())) {
      if (line.contains(observerName)) {
        code.add(line);
      }
    }
    return code.toString();
  }

  /**
   * Returns the code of the regression assertions for a sequence that calls the given method of
   * {@link ArrayProducers}.
   *
   * @param methodName the name of a method of {@link ArrayProducers}
   * @return the code of the assertions for a call to the method
   */
  private static String assertionCode(String methodName)
      throws NoSuchMethodException, RandoopSpecificationError {
    return assertionCode(
        TypedOperation.forMethod(ArrayProducers.class.getMethod(methodName)), new MultiMap<>());
  }

  /**
   * Returns the code of the regression assertions for a sequence that calls an operation.
   *
   * @param op an operation that has no inputs
   * @param observers the side-effect-free methods for each type
   * @return the code of the assertions for a call to {@code op}
   */
  private static String assertionCode(
      TypedOperation op, MultiMap<Type, TypedClassOperation> observers)
      throws RandoopSpecificationError {
    Sequence sequence = new Sequence().extend(op, new ArrayList<>());
    ExecutableSequence eseq = new ExecutableSequence(sequence);
    eseq.execute(new DummyVisitor(), new DummyCheckGenerator());
    RegressionCaptureGenerator gen =
        new RegressionCaptureGenerator(
            new ExpectedExceptionCheckGen(IS_PUBLIC),
            observers,
            IS_PUBLIC,
            OmitMethodsPredicate.NO_OMISSION,
            true);
    StringJoiner code = new StringJoiner(System.lineSeparator());
    for (Check check : gen.generateTestChecks(eseq).checks()) {
      code.add(check.toCodeStringPostStatement());
    }
    return code.toString();
  }

  /**
   * Tests that an array-equality assertion is generated only for a variable whose declared type is
   * an array type. For another variable, such as one of type {@code Serializable}, the assertion
   * would not compile.
   */
  @Test
  public void testArrayAssertionRequiresArrayType()
      throws NoSuchMethodException, RandoopSpecificationError {
    assertTrue(assertionCode("asArray").contains("assertArrayEquals"));
    assertFalse(assertionCode("asSerializable").contains("assertArrayEquals"));
  }

  /**
   * Tests that no array-equality assertion is generated for an array that contains a string that
   * cannot appear in an assertion. Other assertions about the array are generated.
   */
  @Test
  public void testArrayWithUnassertableString()
      throws NoSuchMethodException, RandoopSpecificationError {
    assertTrue(assertionCode("shortStrings").contains("assertArrayEquals"));
    for (String methodName : Arrays.asList("longString", "objectToString")) {
      String code = assertionCode(methodName);
      assertFalse(code, code.contains("assertArrayEquals"));
      assertTrue(code, code.contains("assertNotNull"));
    }
  }

  /** Tests an observer that source code can call only with a cast. */
  @Test
  public void testOverloadedObserver() throws NoSuchMethodException, RandoopSpecificationError {
    String className = Observed.class.getCanonicalName();
    String code = observerCode(Observed.class, "needsCast");
    assertTrue(code, code.contains(className + ".needsCast((" + className + "<?>) observed0)"));
  }

  /** Tests an observer that source code cannot call. */
  @Test
  public void testAmbiguousObserver() throws NoSuchMethodException, RandoopSpecificationError {
    assertEquals("", observerCode(Observed.class, "ambiguous"));
  }

  /** Tests an observer whose parameter type is a type variable, which a cast cannot name. */
  @Test
  public void testGenericObserver() throws NoSuchMethodException, RandoopSpecificationError {
    String className = GenericObserved.class.getCanonicalName();
    String code = observerCode(GenericObserved.class, "bounded");
    assertTrue(code, code.contains(className + ".bounded(genericObserved0)"));
  }

  /**
   * Tests a generic observer that source code cannot call, because the observed value does not
   * satisfy the bounds of the type parameter.
   */
  @Test
  public void testUnsatisfiedBoundObserver()
      throws NoSuchMethodException, RandoopSpecificationError {
    assertEquals("", observerCode(GenericObserved.class, "unsatisfiedBound"));
  }

  /**
   * Tests that Randoop asserts the result of each observer that returns a primitive or a boxed
   * primitive, and that each assertion compiles and succeeds.
   */
  @Test
  public void testScalarObservers() throws Exception {
    String className = ScalarObserved.class.getCanonicalName();
    try (SequenceCompiler compiler = new SequenceCompiler()) {
      for (Method observer : ScalarObserved.class.getDeclaredMethods()) {
        String name = observer.getName();
        // JaCoCo adds a synthetic method.
        if (name.equals("make") || observer.isSynthetic()) {
          continue;
        }
        String code = observerCode(ScalarObserved.class, name);
        assertFalse("no assertion calls " + name, code.isEmpty());

        String testClassName = name + "Test";
        String source =
            String.format(
                "public class %s { public static void test() { %s scalarObserved0 = %s.make(); %s }"
                    + " }",
                testClassName, className, className, code);
        assertNull(
            "does not compile: " + code, compiler.getCompilationError(testClassName, source));
        compiler.compileAndLoad(null, testClassName, source).getMethod("test").invoke(null);
      }
    }
  }

  /**
   * Tests that Randoop does not assert the result of {@code hashCode()}, which might differ in each
   * execution of the test, but does assert the result of another observer of the same class.
   */
  @Test
  public void testHashCodeObserver() throws NoSuchMethodException, RandoopSpecificationError {
    TypedClassOperation make = TypedOperation.forMethod(HashCodeObserved.class.getMethod("make"));
    MultiMap<Type, TypedClassOperation> observers = new MultiMap<>();
    for (String observerName : new String[] {"hashCode", "size"}) {
      observers.add(
          make.getOutputType(),
          TypedOperation.forMethod(HashCodeObserved.class.getMethod(observerName)));
    }
    String code = assertionCode(make, observers);
    assertTrue(code, code.contains(".size()"));
    assertFalse(code, code.contains(".hashCode()"));
  }
}
