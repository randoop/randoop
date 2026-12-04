package randoop.reflection;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Test;
import randoop.condition.RandoopSpecificationError;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.types.ClassOrInterfaceType;
import randoop.types.GenericClassType;
import randoop.types.InstantiatedType;
import randoop.types.JavaTypes;
import randoop.types.ReferenceArgument;
import randoop.types.ReferenceType;
import randoop.types.Type;
import randoop.util.Randomness;

/** Tests that {@link TypeInstantiator} favors comparable type arguments. */
public class ComparableTypeArgumentTest {

  /** How many times to instantiate an operation, since instantiation is random. */
  private static final int TRIALS = 200;

  /**
   * Resets the random seed, which some tests of this class set and then advance, so that the random
   * choices of a later test do not depend on which tests of this class ran before it.
   */
  @After
  public void resetSeed() {
    Randomness.setSeed(0);
  }

  @Test
  public void testComparableIsFavoredForClass() throws NoSuchMethodException {
    assertComparableIsFavored(TypedOperation.forConstructor(ArrayList.class.getConstructor()));
  }

  @Test
  public void testComparableIsFavoredForMethod()
      throws NoSuchMethodException, RandoopSpecificationError {
    assertComparableIsFavored(TypedOperation.forMethod(Collections.class.getMethod("emptyList")));
  }

  /**
   * Asserts that instantiating the given operation, whose output type has one type argument,
   * chooses a comparable type argument more often than choosing uniformly among the input types
   * would, but still sometimes chooses a non-comparable type argument.
   *
   * @param operation an operation whose output type is a generic class with one type parameter
   */
  private void assertComparableIsFavored(TypedClassOperation operation) {
    // Make the result independent of the random choices of other tests.
    Randomness.setSeed(0);
    // Only one of these input types, String, is comparable.
    Set<Type> inputTypes = new LinkedHashSet<>();
    for (Class<?> c : new Class<?>[] {String.class, Thread.class, BitSet.class}) {
      inputTypes.addAll(ClassOrInterfaceType.forClass(c).getSupertypesInclusive());
    }
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);

    int comparableCount = 0;
    for (int i = 0; i < TRIALS; i++) {
      TypedClassOperation instantiated = instantiator.instantiate(operation);
      assertNotNull("instantiation of " + operation, instantiated);
      InstantiatedType outputType = (InstantiatedType) instantiated.getOutputType();
      ReferenceType typeArgument =
          ((ReferenceArgument) outputType.getTypeArguments().get(0)).getReferenceType();
      if (TypeInstantiator.isComparable(typeArgument)) {
        comparableCount++;
      }
    }
    // Choosing uniformly would yield about 10% comparable type arguments.
    assertTrue(
        "Comparable type arguments: " + comparableCount + " of " + TRIALS,
        comparableCount > TRIALS * 0.4);
    // Non-comparable candidates remain selectable.
    assertTrue(
        "Comparable type arguments: " + comparableCount + " of " + TRIALS,
        comparableCount < TRIALS);
  }

  @Test
  public void testIsComparable() {
    assertTrue(TypeInstantiator.isComparable(JavaTypes.STRING_TYPE));
    assertTrue(TypeInstantiator.isComparable(ClassOrInterfaceType.forClass(Integer.class)));
    assertTrue(TypeInstantiator.isComparable(ClassOrInterfaceType.forClass(TimeUnit.class)));
    assertFalse(TypeInstantiator.isComparable(JavaTypes.OBJECT_TYPE));
    assertFalse(TypeInstantiator.isComparable(ClassOrInterfaceType.forClass(Thread.class)));
    // A Comparable<String> can be compared to a String, but not to another Comparable<String>.
    assertFalse(
        TypeInstantiator.isComparable(
            JavaTypes.COMPARABLE_TYPE.instantiate(JavaTypes.STRING_TYPE)));
  }

  /**
   * A subclass of a member class whose enclosing type is parameterized, comparable to instances of
   * that member class.
   *
   * @param <U> a type parameter
   */
  @SuppressWarnings("ComparableType") // tests a comparable supertype
  public static class ComparableInner<U> extends MemberTypeOuter<String>.Inner
      implements Comparable<MemberTypeOuter<String>.Inner> {

    /**
     * Creates a ComparableInner.
     *
     * @param outer the enclosing instance of the superclass
     */
    public ComparableInner(MemberTypeOuter<String> outer) {
      outer.super();
    }

    @Override
    public int compareTo(MemberTypeOuter<String>.Inner other) {
      return 0;
    }
  }

  /**
   * Tests {@link TypeInstantiator#isComparable} on a type that is comparable to a member class
   * whose enclosing type is parameterized, and that it does not prevent selecting other types.
   */
  @Test
  public void testIsComparableMemberType() throws NoSuchMethodException {
    InstantiatedType comparableInner =
        GenericClassType.forClass(ComparableInner.class).instantiate(JavaTypes.STRING_TYPE);
    assertTrue(TypeInstantiator.isComparable(comparableInner));

    Randomness.setSeed(0);
    Set<Type> inputTypes = new LinkedHashSet<>(comparableInner.getSupertypesInclusive());
    inputTypes.addAll(JavaTypes.STRING_TYPE.getSupertypesInclusive());
    TypedClassOperation operation = TypedOperation.forConstructor(ArrayList.class.getConstructor());
    assertNotNull(new TypeInstantiator(inputTypes).instantiate(operation));
  }

  /**
   * A generic class whose type argument is an array type in a subclass.
   *
   * @param <T> a type parameter
   */
  public static class ArrayBase<T> {}

  /**
   * A class that substitutes an array of its type parameter for the type parameter of its
   * superclass, and is comparable to its superclass.
   *
   * @param <T> a type parameter
   */
  @SuppressWarnings("ComparableType") // tests a comparable supertype
  public static class ArraySub<T> extends ArrayBase<T[]> implements Comparable<ArrayBase<T[]>> {
    @Override
    public int compareTo(ArrayBase<T[]> other) {
      return 0;
    }
  }

  /**
   * Returns an element of the given list.
   *
   * @param <K> the type of the result
   * @param list a list
   * @return an element of {@code list}
   */
  public static <K> K pick(List<? extends K> list) {
    return list.get(0);
  }

  /**
   * Has a parameter of type {@code List<ArraySub<?>>}, from which tests obtain that type.
   *
   * @param list a list
   */
  public static void takesListOfWildcardArraySub(List<ArraySub<?>> list) {}

  /**
   * A class whose instances are comparable to instances with the same type argument.
   *
   * @param <T> a type parameter
   */
  public static class Ranked<T> implements Comparable<Ranked<T>> {
    @Override
    public int compareTo(Ranked<T> other) {
      return 0;
    }
  }

  /**
   * Has a parameter of type {@code List<Ranked<?>>}, from which tests obtain that type.
   *
   * @param list a list
   */
  public static void takesListOfWildcardRanked(List<Ranked<?>> list) {}

  /**
   * Tests that {@link TypeInstantiator#isComparable} does not treat a type with a wildcard argument
   * as comparable merely because one capture of it is comparable to itself: a {@code Ranked<?>} can
   * be a {@code Ranked<Integer>} or a {@code Ranked<String>}.
   */
  @Test
  public void testIsComparableWildcard() throws NoSuchMethodException {
    ClassOrInterfaceType listOfWildcardRanked =
        ClassOrInterfaceType.forType(
            ComparableTypeArgumentTest.class.getMethod("takesListOfWildcardRanked", List.class)
                .getGenericParameterTypes()[0]);
    ReferenceType wildcardRanked =
        ((ReferenceArgument) ((InstantiatedType) listOfWildcardRanked).getTypeArguments().get(0))
            .getReferenceType();
    assertFalse(TypeInstantiator.isComparable(wildcardRanked));
    assertTrue(
        TypeInstantiator.isComparable(
            GenericClassType.forClass(Ranked.class).instantiate(JavaTypes.STRING_TYPE)));
  }

  /**
   * Tests {@link TypeInstantiator#isComparable} on a type with a wildcard argument whose type
   * parameter is the component type of an array type in a supertype, and tests instantiating an
   * operation for which that type is a candidate type argument. The type is not comparable, because
   * the type that it is comparable to depends on the wildcard.
   */
  @Test
  public void testIsComparableWildcardArraySupertype()
      throws NoSuchMethodException, RandoopSpecificationError {
    ClassOrInterfaceType listOfWildcardArraySub =
        ClassOrInterfaceType.forType(
            ComparableTypeArgumentTest.class.getMethod("takesListOfWildcardArraySub", List.class)
                .getGenericParameterTypes()[0]);
    ReferenceType wildcardArraySub =
        ((ReferenceArgument) ((InstantiatedType) listOfWildcardArraySub).getTypeArguments().get(0))
            .getReferenceType();
    assertFalse(TypeInstantiator.isComparable(wildcardArraySub));

    Randomness.setSeed(0);
    Set<Type> inputTypes = new LinkedHashSet<>(listOfWildcardArraySub.getSupertypesInclusive());
    TypedClassOperation operation =
        TypedOperation.forMethod(ComparableTypeArgumentTest.class.getMethod("pick", List.class));
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    for (int i = 0; i < TRIALS; i++) {
      assertNotNull(instantiator.instantiate(operation));
    }
  }
}
