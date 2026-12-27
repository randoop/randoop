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
import randoop.types.ReferenceType;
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

  /**
   * A generic class with a constructor whose parameter type is a larger instantiation of the class.
   * The only instantiation that can be created without any input is a large one.
   *
   * @param <T> the type parameter
   */
  public static class Deep<T> {
    /**
     * Creates a Deep.
     *
     * @param other a Deep, which is ignored
     */
    public Deep(Deep<List<T>> other) {}

    /**
     * Creates a Deep of a large type.
     *
     * @return a new Deep
     */
    public static Deep<List<List<List<String>>>> create() {
      return new Deep<>(null);
    }
  }

  /** A class that needs a Deep both via DeepUser and via a chain of growing types. */
  public static class DeepRoot {
    /**
     * Creates a DeepRoot.
     *
     * @param user a DeepUser, which is ignored
     * @param deep a Deep, which is ignored
     */
    public DeepRoot(DeepUser user, Deep<String> deep) {}
  }

  /** A class that needs a Deep whose producer needs the result of {@link Deep#create}. */
  public static class DeepUser {
    /**
     * Creates a DeepUser.
     *
     * @param deep a Deep, which is ignored
     */
    public DeepUser(Deep<List<List<String>>> deep) {}
  }

  /**
   * A generic class with a constructor that needs both a larger instantiation of the class and a
   * type that is the same for every instantiation.
   *
   * @param <T> the type parameter
   */
  public static class DeepWithHelper<T> {
    /**
     * Creates a DeepWithHelper.
     *
     * @param helper a Helper, which is ignored
     * @param other a DeepWithHelper, which is ignored
     */
    public DeepWithHelper(Helper helper, DeepWithHelper<List<T>> other) {}

    /**
     * Creates a DeepWithHelper of a large type.
     *
     * @return a new DeepWithHelper
     */
    public static DeepWithHelper<List<List<List<String>>>> create() {
      return new DeepWithHelper<>(null, null);
    }
  }

  /** A non-generic class that needs the result of {@link DeepWithHelper#create}. */
  public static class Helper {
    /**
     * Creates a Helper.
     *
     * @param deep a DeepWithHelper, which is ignored
     */
    public Helper(DeepWithHelper<List<List<List<String>>>> deep) {}
  }

  /**
   * A generic class with a constructor whose parameter types permute the type arguments. Together,
   * the two parameter types lead to every permutation.
   *
   * @param <A> a type parameter
   * @param <B> a type parameter
   * @param <C> a type parameter
   * @param <D> a type parameter
   * @param <E> a type parameter
   * @param <F> a type parameter
   * @param <G> a type parameter
   * @param <H> a type parameter
   */
  public static class Permuting<A, B, C, D, E, F, G, H> {
    /** Creates a Permuting. */
    public Permuting() {}

    /**
     * Creates a Permuting.
     *
     * @param swapped a Permuting, which is ignored
     * @param rotated a Permuting, which is ignored
     */
    public Permuting(
        Permuting<B, A, C, D, E, F, G, H> swapped, Permuting<B, C, D, E, F, G, H, A> rotated) {}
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

  /**
   * Producer discovery processes a limited number of instantiations of a class, even if there are
   * many instantiations that do not grow.
   */
  @Test(timeout = 60000)
  public void permutedTypeArguments() {
    Type permuting =
        GenericClassType.forClass(Permuting.class)
            .instantiate(
                ReferenceType.forClass(Boolean.class),
                ReferenceType.forClass(Byte.class),
                ReferenceType.forClass(Character.class),
                ReferenceType.forClass(Double.class),
                ReferenceType.forClass(Float.class),
                ReferenceType.forClass(Integer.class),
                ReferenceType.forClass(Long.class),
                ReferenceType.forClass(Short.class));
    SequenceCollection sc = new SequenceCollection();
    DemandDrivenInputCreator creator = new DemandDrivenInputCreator(sc, IS_PUBLIC);
    sc.setDemandDrivenInputCreator(creator);
    sc.addSutParameterOnlyTypes(Collections.singleton(permuting));
    assertFalse(sc.getSequencesForType(permuting, false, false).isEmpty());
    int numVisited = creator.getVisitedTypes().size();
    assertTrue(
        "visited " + numVisited, numVisited <= DemandDrivenInputCreator.MAX_PROCESSED_PER_CLASS);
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

  /**
   * If producer discovery first reaches a type via a chain of growing types, then the limit on that
   * chain does not apply when producer discovery reaches the type via another chain.
   */
  @Test(timeout = 60000)
  public void sharedTypeInGrowingChain() {
    Type deepRoot = Type.forClass(DeepRoot.class);
    SequenceCollection sc = createSequenceCollection(deepRoot);
    // As in `sharedType`, the second request uses values that the first request creates.
    sc.getSequencesForType(deepRoot, false, false);
    assertFalse(sc.getSequencesForType(deepRoot, false, false).isEmpty());
  }

  /**
   * Like {@link #sharedTypeInGrowingChain}, but the type that two chains reach is not an
   * instantiation of the class whose instantiations grow.
   */
  @Test(timeout = 60000)
  public void sharedHelperInGrowingChain() {
    assertFalse(createSequences(instantiateWithString(DeepWithHelper.class)).isEmpty());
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
