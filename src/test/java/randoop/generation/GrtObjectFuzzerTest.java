package randoop.generation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import randoop.operation.TypedOperation;
import randoop.sequence.Sequence;
import randoop.sequence.VarAndSeq;
import randoop.sequence.Variable;
import randoop.types.ClassOrInterfaceType;
import randoop.types.GenericClassType;
import randoop.types.JavaTypes;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.util.Randomness;

/**
 * Tests that {@link GrtObjectFuzzer} instantiates a generic operation so that the operation accepts
 * the value to fuzz.
 *
 * <p>Each generic class below is the parameter type of exactly one operation, so each test fuzzes
 * with a known operation. The sequence pool contains several instantiations of each generic class.
 */
public class GrtObjectFuzzerTest {

  /** The number of times that each test fuzzes its value, because the fuzzer is random. */
  private static final int ATTEMPTS = 50;

  /**
   * A class with an instance method whose only parameter is the receiver.
   *
   * @param <E> the type parameter, which is not used
   */
  public static class Box<E> {
    /** Creates a Box. */
    public Box() {}

    /** Does nothing. */
    public void clear() {}
  }

  /** A class that is not generic but that has a generic supertype. */
  public static class IntegerBox extends Box<Integer> {
    /** Creates an IntegerBox. */
    public IntegerBox() {}
  }

  /**
   * A generic class that inherits its only method.
   *
   * @param <E> the type parameter, which is not used
   */
  public static class SubBox<E> extends Box<E> {
    /** Creates a SubBox. */
    public SubBox() {}
  }

  /**
   * A class with an instance method whose return type mentions the class's type parameter.
   *
   * @param <E> the type of the contents
   */
  public static class Slot<E> {
    /** Creates a Slot. */
    public Slot() {}

    /**
     * Returns null.
     *
     * @return null
     */
    public E take() {
      return null;
    }
  }

  /**
   * The parameter type of a static method, in which only a wildcard's bound mentions the method's
   * type parameter.
   *
   * @param <E> the type parameter, which is not used
   */
  public static class Sink<E> {
    /** Creates a Sink. */
    public Sink() {}
  }

  /**
   * The parameter type of a static method, in which the wildcard is unrelated to the method's type
   * parameter.
   *
   * @param <E> the type parameter, which is not used
   */
  public static class Cell<E> {
    /** Creates a Cell. */
    public Cell() {}
  }

  /**
   * The parameter type of an instance method of {@link Source}.
   *
   * @param <E> the type parameter, which is not used
   */
  public static class Target<E> {
    /** Creates a Target. */
    public Target() {}
  }

  /**
   * A class with an instance method in which a wildcard's bound mentions the class's type
   * parameter.
   *
   * @param <E> the type parameter
   */
  public static class Source<E> {
    /** Creates a Source. */
    public Source() {}

    /**
     * Does nothing.
     *
     * @param target ignored
     */
    public void drainTo(Target<? super E> target) {}
  }

  /**
   * Does nothing.
   *
   * @param <T> a type that the sink accepts
   * @param sink ignored
   */
  public static <T> void drain(Sink<? super T> sink) {}

  /**
   * Returns null.
   *
   * @param <T> the element type of the result
   * @param cell ignored
   * @return null
   */
  public static <T> List<T> contents(Cell<?> cell) {
    return null;
  }

  /**
   * Returns a box of an unknown type.
   *
   * @return a box
   */
  public static Box<?> wildcardBox() {
    return new Box<String>();
  }

  /**
   * Returns a box of an unknown numeric type.
   *
   * @return a box
   */
  public static Box<? extends Number> numberBox() {
    return new Box<Integer>();
  }

  /**
   * Returns a SubBox of an unknown type.
   *
   * @return a SubBox
   */
  public static SubBox<?> wildcardSubBox() {
    return new SubBox<String>();
  }

  /**
   * Returns a cell of an unknown type.
   *
   * @return a cell
   */
  public static Cell<?> wildcardCell() {
    return new Cell<String>();
  }

  /**
   * Returns a slot of an unknown type.
   *
   * @return a slot
   */
  public static Slot<?> wildcardSlot() {
    return new Slot<String>();
  }

  /** Initializes the fuzzer, which is a singleton that permits only one initialization. */
  @BeforeClass
  public static void initializeFuzzer() throws Exception {
    List<Sequence> pool = new ArrayList<>();
    for (Class<?> c :
        Arrays.asList(Box.class, Slot.class, Sink.class, Cell.class, Target.class, Source.class)) {
      for (ReferenceType typeArgument :
          Arrays.asList(
              JavaTypes.STRING_TYPE,
              ClassOrInterfaceType.forClass(Integer.class),
              JavaTypes.OBJECT_TYPE)) {
        pool.add(constructorCall(c, typeArgument));
      }
    }
    pool.add(integerBox());

    Set<TypedOperation> mutators = new LinkedHashSet<>();
    mutators.add(TypedOperation.forMethod(Box.class.getMethod("clear")));
    mutators.add(TypedOperation.forMethod(Slot.class.getMethod("take")));
    mutators.add(TypedOperation.forMethod(Source.class.getMethod("drainTo", Target.class)));
    mutators.add(
        TypedOperation.forMethod(GrtObjectFuzzerTest.class.getMethod("drain", Sink.class)));
    mutators.add(
        TypedOperation.forMethod(GrtObjectFuzzerTest.class.getMethod("contents", Cell.class)));

    GrtObjectFuzzer.getInstance()
        .initialize(
            mutators, new ComponentManager(pool, IS_PUBLIC), new UniformRandomSequenceSelection());
  }

  /** Makes the random choices of each test independent of the tests that ran before it. */
  @Before
  public void resetSeed() {
    Randomness.setSeed(0);
  }

  /** Tests that the receiver type is the type of the value to fuzz. */
  @Test
  public void testReceiver() throws Exception {
    checkFuzz(constructorCall(Box.class, JavaTypes.OBJECT_TYPE), "clear");
  }

  /** Tests that the receiver type is a supertype of the type of the value to fuzz. */
  @Test
  public void testInheritedReceiver() throws Exception {
    checkFuzz(integerBox(), "clear");
  }

  /** Tests a parameter type with a wildcard whose bound is a type parameter of the method. */
  @Test
  public void testWildcardBoundedByMethodTypeParameter() throws Exception {
    checkFuzz(constructorCall(Sink.class, JavaTypes.OBJECT_TYPE), "drain");
  }

  /** Tests a parameter type with a wildcard whose bound is a type parameter of the class. */
  @Test
  public void testWildcardBoundedByClassTypeParameter() throws Exception {
    checkFuzz(constructorCall(Target.class, JavaTypes.OBJECT_TYPE), "drainTo");
  }

  /** Tests a parameter type with a wildcard, in a method whose type parameter is elsewhere. */
  @Test
  public void testUnboundedWildcard() throws Exception {
    checkFuzz(constructorCall(Cell.class, JavaTypes.OBJECT_TYPE), "contents");
  }

  /** Tests a receiver whose type argument is a wildcard. */
  @Test
  public void testWildcardReceiver() throws Exception {
    checkFuzz(methodCall("wildcardBox"), "clear");
  }

  /** Tests a receiver whose type argument is a wildcard with a bound. */
  @Test
  public void testBoundedWildcardReceiver() throws Exception {
    checkFuzz(methodCall("numberBox"), "clear");
  }

  /** Tests a receiver whose type argument is a wildcard, for an inherited method. */
  @Test
  public void testInheritedWildcardReceiver() throws Exception {
    checkFuzz(methodCall("wildcardSubBox"), "clear");
  }

  /**
   * Tests an argument whose type argument is a wildcard, for a method whose type parameter the
   * argument does not determine.
   */
  @Test
  public void testWildcardArgument() throws Exception {
    checkFuzz(methodCall("wildcardCell"), "contents");
  }

  /**
   * Tests that the fuzzer does not call a method whose return type mentions a type parameter that
   * the receiver type instantiates by a wildcard. A test cannot name that return type.
   */
  @Test
  public void testWildcardReceiverDeterminesReturnType() throws Exception {
    Sequence sequence = methodCall("wildcardSlot");
    for (int i = 0; i < ATTEMPTS; i++) {
      assertEquals(
          sequence,
          GrtObjectFuzzer.getInstance().fuzz(sequence, sequence.getLastVariable()).getSequence());
    }
  }

  /**
   * Checks that fuzzing the value of {@code sequence} always appends a well-typed, instantiated
   * call to the given method, one of whose arguments is that value.
   *
   * @param sequence a sequence of one statement, whose value to fuzz
   * @param methodName the simple name of the only method that can fuzz the value
   */
  private static void checkFuzz(Sequence sequence, String methodName) {
    Variable variable = sequence.getLastVariable();
    for (int i = 0; i < ATTEMPTS; i++) {
      VarAndSeq fuzzed = GrtObjectFuzzer.getInstance().fuzz(sequence, variable);
      Sequence result = fuzzed.getSequence();
      assertTrue(
          "attempt " + i + " did not fuzz " + variable.getType(), result.size() > sequence.size());

      TypedOperation operation = result.getLastStatement().getOperation();
      assertTrue(operation.toString(), operation.getName().endsWith("." + methodName));
      assertFalse(operation.toString(), operation.isGeneric());

      List<Variable> arguments = result.getInputs(result.size() - 1);
      assertEquals(variable.getType(), fuzzed.getVariable().getType());
      assertTrue(result.toString(), arguments.contains(fuzzed.getVariable()));
      for (int j = 0; j < arguments.size(); j++) {
        Type parameterType = operation.getInputTypes().get(j);
        assertTrue(
            operation + " does not accept " + arguments.get(j).getType(),
            parameterType.isAssignableFrom(arguments.get(j).getType()));
      }
    }
  }

  /**
   * Returns a sequence that calls the no-argument constructor of an instantiation of {@code c}.
   *
   * @param c a generic class with one type parameter
   * @param typeArgument the type argument for {@code c}
   * @return a sequence that creates an instance of {@code c<typeArgument>}
   */
  private static Sequence constructorCall(Class<?> c, ReferenceType typeArgument)
      throws NoSuchMethodException {
    Substitution substitution =
        new Substitution(GenericClassType.forClass(c).getTypeParameters().get(0), typeArgument);
    return new Sequence()
        .extend(
            TypedOperation.forConstructor(c.getConstructor()).substitute(substitution),
            new ArrayList<Variable>());
  }

  /**
   * Returns a sequence that calls a static method of this class.
   *
   * @param methodName the name of a method that has no formal parameters
   * @return a sequence that calls the method
   */
  private static Sequence methodCall(String methodName) throws Exception {
    return new Sequence()
        .extend(
            TypedOperation.forMethod(GrtObjectFuzzerTest.class.getMethod(methodName)),
            new ArrayList<Variable>());
  }

  /**
   * Returns a sequence that creates an {@link IntegerBox}.
   *
   * @return a sequence that creates an {@link IntegerBox}
   */
  private static Sequence integerBox() throws NoSuchMethodException {
    return new Sequence()
        .extend(
            TypedOperation.forConstructor(IntegerBox.class.getConstructor()),
            new ArrayList<Variable>());
  }
}
