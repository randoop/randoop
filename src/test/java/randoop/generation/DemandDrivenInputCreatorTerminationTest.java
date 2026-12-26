package randoop.generation;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static randoop.reflection.AccessibilityPredicate.IS_PUBLIC;

import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.plumelib.util.SIList;
import randoop.main.GenInputsAbstract;
import randoop.sequence.Sequence;
import randoop.sequence.SequenceCollection;
import randoop.types.GenericClassType;
import randoop.types.JavaTypes;
import randoop.types.Type;

/**
 * Tests that demand-driven input creation terminates, and that the limit that makes it terminate
 * does not prevent it from creating a value that needs only finitely many types.
 */
public class DemandDrivenInputCreatorTerminationTest {

  /** The value of {@link GenInputsAbstract#call_non_sut_methods} before the test. */
  private boolean savedCallNonSutMethods;

  /**
   * A generic class with a constructor whose parameter type is a larger instantiation of the class.
   *
   * @param <T> the type parameter
   */
  public static class Expanding<T> {
    /** Creates an Expanding. */
    public Expanding() {}

    /**
     * Creates an Expanding.
     *
     * @param other an Expanding, which is ignored
     */
    public Expanding(Expanding<List<T>> other) {}
  }

  /**
   * A generic class with a constructor whose parameter type grows only within the component type of
   * an array.
   *
   * @param <T> the type parameter
   */
  public static class ExpandingArray<T> {
    /** Creates an ExpandingArray. */
    public ExpandingArray() {}

    /**
     * Creates an ExpandingArray.
     *
     * @param other an ExpandingArray, which is ignored
     */
    public ExpandingArray(ExpandingArray<List<T>[]> other) {}
  }

  /**
   * A generic class with a constructor whose parameter type grows only within the bound of a
   * wildcard.
   *
   * @param <T> the type parameter
   */
  public static class ExpandingWildcard<T> {
    /** Creates an ExpandingWildcard. */
    public ExpandingWildcard() {}

    /**
     * Creates an ExpandingWildcard.
     *
     * @param other an ExpandingWildcard, which is ignored
     */
    public ExpandingWildcard(ExpandingWildcard<List<? extends T>> other) {}
  }

  /**
   * A container of one value.
   *
   * @param <T> the type of the value
   */
  public static class Box<T> {
    /**
     * Creates a Box.
     *
     * @param value the value, which is ignored
     */
    public Box(T value) {}
  }

  /** The start of a chain of types that contains 4 instantiations of Box. */
  public static class Chain1 {
    /**
     * Creates a Chain1.
     *
     * @param box a Box, which is ignored
     */
    public Chain1(Box<Chain2> box) {}
  }

  /** The type argument of the first Box in the chain. */
  public static class Chain2 {
    /**
     * Creates a Chain2.
     *
     * @param box a Box, which is ignored
     */
    public Chain2(Box<Chain3> box) {}
  }

  /** The type argument of the second Box in the chain. */
  public static class Chain3 {
    /**
     * Creates a Chain3.
     *
     * @param box a Box, which is ignored
     */
    public Chain3(Box<Chain4> box) {}
  }

  /** The type argument of the third Box in the chain. */
  public static class Chain4 {
    /**
     * Creates a Chain4.
     *
     * @param box a Box, which is ignored
     */
    public Chain4(Box<Leaf> box) {}
  }

  /** A class that can be created without any input. */
  public static class Leaf {
    /** Creates a Leaf. */
    public Leaf() {}
  }

  /** A class that needs a Shared both directly and via a chain that contains 3 Boxes. */
  public static class SharedRoot {
    /**
     * Creates a SharedRoot.
     *
     * @param user a SharedUser, which is ignored
     * @param box a Box, which is ignored
     */
    public SharedRoot(SharedUser user, Box<Shared1> box) {}
  }

  /** A class that needs a Shared directly. */
  public static class SharedUser {
    /**
     * Creates a SharedUser.
     *
     * @param shared a Shared, which is ignored
     */
    public SharedUser(Shared shared) {}
  }

  /** The type argument of the first Box in the chain from SharedRoot to Shared. */
  public static class Shared1 {
    /**
     * Creates a Shared1.
     *
     * @param box a Box, which is ignored
     */
    public Shared1(Box<Shared2> box) {}
  }

  /** The type argument of the second Box in the chain from SharedRoot to Shared. */
  public static class Shared2 {
    /**
     * Creates a Shared2.
     *
     * @param box a Box, which is ignored
     */
    public Shared2(Box<Shared3> box) {}
  }

  /** The type argument of the third Box in the chain from SharedRoot to Shared. */
  public static class Shared3 {
    /**
     * Creates a Shared3.
     *
     * @param shared a Shared, which is ignored
     */
    public Shared3(Shared shared) {}
  }

  /** A class that two chains of different lengths reach. */
  public static class Shared {
    /**
     * Creates a Shared.
     *
     * @param box a Box, which is ignored
     */
    public Shared(Box<Leaf> box) {}
  }

  /** A class that needs nested Boxes. */
  public static class NestedBoxes {
    /**
     * Creates a NestedBoxes.
     *
     * @param box a Box, which is ignored
     */
    public NestedBoxes(Box<Box<Box<Box<Leaf>>>> box) {}
  }

  /** Enables demand-driven input creation. */
  @Before
  public void enableDemandDriven() {
    savedCallNonSutMethods = GenInputsAbstract.call_non_sut_methods;
    GenInputsAbstract.call_non_sut_methods = true;
  }

  /** Restores {@link GenInputsAbstract#call_non_sut_methods}. */
  @After
  public void restore() {
    GenInputsAbstract.call_non_sut_methods = savedCallNonSutMethods;
  }

  /** Producer discovery terminates even if each producer needs a larger type. */
  @Test(timeout = 60000)
  public void expandingParameterType() {
    // One sequence calls the nullary constructor, and another calls the other constructor.
    assertTrue(createSequences(instantiateWithString(Expanding.class)).size() >= 2);
  }

  /** Producer discovery terminates even if each producer needs an array of a larger type. */
  @Test(timeout = 60000)
  public void expandingArrayParameterType() {
    // One sequence calls the nullary constructor, and another calls the other constructor.
    assertTrue(createSequences(instantiateWithString(ExpandingArray.class)).size() >= 2);
  }

  /** Producer discovery terminates even if each producer needs a wildcard with a larger bound. */
  @Test(timeout = 60000)
  public void expandingWildcardParameterType() {
    // One sequence calls the nullary constructor, and another calls the other constructor.
    assertTrue(createSequences(instantiateWithString(ExpandingWildcard.class)).size() >= 2);
  }

  /** A chain of types can contain many instantiations of a class, if they do not grow. */
  @Test(timeout = 60000)
  public void finiteChain() {
    assertFalse(createSequences(Type.forClass(Chain1.class)).isEmpty());
  }

  /** A type is creatable even if producer discovery first reaches it via a long chain. */
  @Test(timeout = 60000)
  public void sharedType() {
    Type sharedRoot = Type.forClass(SharedRoot.class);
    SequenceCollection sc = createSequenceCollection(sharedRoot);
    // The first request creates a Shared, but only after it tries to create a SharedUser, which
    // needs a Shared.  The second request uses the Shared to create a SharedUser and a SharedRoot.
    sc.getSequencesForType(sharedRoot, false, false);
    assertFalse(sc.getSequencesForType(sharedRoot, false, false).isEmpty());
  }

  /** A chain of types can contain many instantiations of a class, if they shrink. */
  @Test(timeout = 60000)
  public void shrinkingChain() {
    assertFalse(createSequences(Type.forClass(NestedBoxes.class)).isEmpty());
  }

  /**
   * Returns the instantiation of {@code genericClass} by {@code String}.
   *
   * @param genericClass a generic class with one type parameter
   * @return the instantiation of {@code genericClass} by {@code String}
   */
  private static Type instantiateWithString(Class<?> genericClass) {
    return GenericClassType.forClass(genericClass).instantiate(JavaTypes.STRING_TYPE);
  }

  /**
   * Returns the sequences that demand-driven input creation creates for {@code type}, starting with
   * an empty sequence collection.
   *
   * @param type a type
   * @return the sequences that demand-driven input creation creates for {@code type}
   */
  private static SIList<Sequence> createSequences(Type type) {
    return createSequenceCollection(type).getSequencesForType(type, false, false);
  }

  /**
   * Returns a new, empty sequence collection that uses demand-driven input creation for {@code
   * type}.
   *
   * @param type a type
   * @return a new, empty sequence collection that uses demand-driven input creation for {@code
   *     type}
   */
  private static SequenceCollection createSequenceCollection(Type type) {
    SequenceCollection result = new SequenceCollection();
    result.setDemandDrivenInputCreator(new DemandDrivenInputCreator(result, IS_PUBLIC));
    result.addSutParameterOnlyTypes(Collections.singleton(type));
    return result;
  }
}
