package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

/** Tests {@link ParameterBound} and the construction of type parameters and their bounds. */
public class ParameterBoundTest {

  /** The bound whose type is the null type. */
  private static final ParameterBound nullBound = new EagerReferenceBound(JavaTypes.NULL_TYPE);

  /** The bound whose type is {@code Integer}. */
  private static final ParameterBound integerBound =
      ParameterBound.forType(ReferenceType.forClass(Integer.class));

  /** The bound whose type is {@code Number}. */
  private static final ParameterBound numberBound =
      ParameterBound.forType(ReferenceType.forClass(Number.class));

  /** The bound whose type is {@code String}. */
  private static final ParameterBound stringBound = ParameterBound.forType(JavaTypes.STRING_TYPE);

  /** The bound of the type parameter of {@link SelfComparable}, which is lazy. */
  private static final ParameterBound selfComparableBound =
      GenericClassType.forClass(SelfComparable.class)
          .getTypeParameters()
          .get(0)
          .getUpperTypeBound();

  /** The type parameter {@code T} of {@link ArrayHolder}. */
  private static final TypeVariable arrayHolderVariable =
      TypeVariable.forType(ArrayHolder.class.getTypeParameters()[0]);

  /** The bound {@code T[]}, where {@code T} is the type parameter of {@link ArrayHolder}. */
  private static final ParameterBound arrayBound;

  static {
    try {
      arrayBound =
          new LazyParameterBound(
              ArrayHolder.class.getDeclaredMethod("array").getGenericReturnType());
    } catch (NoSuchMethodException e) {
      throw new Error(e);
    }
  }

  /**
   * A type parameter bounded by its declaring class applied to a wildcard (issue #1889).
   *
   * @param <T> the type parameter
   */
  interface WildcardSelfBound<T extends WildcardSelfBound<?>> {}

  /** An implementation of {@link WildcardSelfBound}. */
  static class ConcreteWildcardSelfBound implements WildcardSelfBound<ConcreteWildcardSelfBound> {}

  /**
   * A type parameter whose bound refers to {@link MutualB}, which refers back to this class.
   *
   * @param <T> the type parameter
   */
  interface MutualA<T extends MutualB<?>> {}

  /**
   * A type parameter whose bound refers to {@link MutualA}, which refers back to this class.
   *
   * @param <U> the type parameter
   */
  interface MutualB<U extends MutualA<?>> {}

  /** An implementation of {@link MutualA}, whose type argument implements {@link MutualB}. */
  static class ConcreteMutualA implements MutualA<ConcreteMutualB> {}

  /** An implementation of {@link MutualB}, whose type argument implements {@link MutualA}. */
  static class ConcreteMutualB implements MutualB<ConcreteMutualA> {}

  /**
   * A type parameter whose bound is a class nested in this class.
   *
   * @param <T> the type parameter
   */
  static class EnclosingBound<T extends EnclosingBound.Inner> {
    /** A class nested in {@link EnclosingBound}. */
    static class Inner {}
  }

  /**
   * A class whose type parameter has a bound with a wildcard bounded by the class itself.
   *
   * @param <T> the type parameter
   */
  static class SelfBound<T extends List<? extends SelfBound<?>>> {}

  /**
   * A class whose type parameter has a bound with a wildcard bounded by an array of the class
   * itself.
   *
   * @param <T> the type parameter
   */
  static class SelfArrayBound<T extends List<? extends SelfArrayBound<?>[]>> {}

  @Test
  public void testWildcardSelfBound() {
    assertEquals(1, GenericClassType.forClass(WildcardSelfBound.class).getTypeParameters().size());
  }

  @Test
  public void testWildcardSelfBoundInstantiateArray() {
    GenericClassType genericType = GenericClassType.forClass(WildcardSelfBound.class);
    ReferenceType concrete = ClassOrInterfaceType.forClass(ConcreteWildcardSelfBound.class);
    assertEquals(genericType, genericType.instantiate(concrete).getGenericClassType());
    assertThrows(
        IllegalArgumentException.class, () -> genericType.instantiate(JavaTypes.STRING_TYPE));
  }

  @Test
  public void testWildcardSelfBoundInstantiateList() {
    GenericClassType genericType = GenericClassType.forClass(WildcardSelfBound.class);
    ReferenceType concrete = ClassOrInterfaceType.forClass(ConcreteWildcardSelfBound.class);
    assertEquals(
        genericType,
        genericType.instantiate(Collections.singletonList(concrete)).getGenericClassType());
    assertThrows(
        IllegalArgumentException.class,
        () -> genericType.instantiate(Collections.singletonList(JavaTypes.STRING_TYPE)));
  }

  // Converting the bound must not recurse infinitely by re-creating the class.
  @Test
  public void testSelfArrayBound() {
    assertEquals(1, GenericClassType.forClass(SelfArrayBound.class).getTypeParameters().size());
  }

  // Converting the bound must not recurse infinitely by re-creating the class.
  @Test
  public void testSelfBound() {
    List<TypeVariable> parameters = GenericClassType.forClass(SelfBound.class).getTypeParameters();
    assertEquals(1, parameters.size());
    ReferenceType boundType =
        ((ReferenceBound) parameters.get(0).getUpperTypeBound()).getBoundType();
    assertEquals(
        "java.util.List<? extends randoop.types.ParameterBoundTest$SelfBound<?>>",
        boundType.toString());
  }

  @Test
  public void testMutuallyRecursiveBounds() {
    assertEquals(1, GenericClassType.forClass(MutualA.class).getTypeParameters().size());
    assertEquals(1, GenericClassType.forClass(MutualB.class).getTypeParameters().size());
  }

  @Test
  public void testMutuallyRecursiveBoundsInstantiate() {
    GenericClassType mutualA = GenericClassType.forClass(MutualA.class);
    GenericClassType mutualB = GenericClassType.forClass(MutualB.class);
    ReferenceType concreteA = ClassOrInterfaceType.forClass(ConcreteMutualA.class);
    ReferenceType concreteB = ClassOrInterfaceType.forClass(ConcreteMutualB.class);
    assertEquals(mutualA, mutualA.instantiate(concreteB).getGenericClassType());
    assertEquals(mutualB, mutualB.instantiate(concreteA).getGenericClassType());
    assertThrows(IllegalArgumentException.class, () -> mutualA.instantiate(JavaTypes.STRING_TYPE));
    assertThrows(IllegalArgumentException.class, () -> mutualA.instantiate(concreteA));
  }

  @Test
  public void testEnclosingBound() {
    assertEquals(1, GenericClassType.forClass(EnclosingBound.class).getTypeParameters().size());
  }

  /**
   * Returns the generic type of the given field of the given class.
   *
   * @param c a class
   * @param fieldName the name of a field declared in {@code c}
   * @return the generic type of the field
   */
  private static java.lang.reflect.Type fieldType(Class<?> c, String fieldName) {
    try {
      return c.getDeclaredField(fieldName).getGenericType();
    } catch (NoSuchFieldException e) {
      throw new Error(e);
    }
  }

  /** A field whose type is a generic array type that contains no type variable. */
  @SuppressWarnings("unused")
  private static List<String>[] concreteGenericArray;

  @Test
  public void testConcreteGenericArrayBoundWithEmptySubstitution() {
    java.lang.reflect.Type arrayType = fieldType(ParameterBoundTest.class, "concreteGenericArray");
    ParameterBound bound = ParameterBound.forType(Collections.emptySet(), arrayType);
    Type argType = Type.forType(arrayType);
    Substitution empty = Substitution.EMPTY;
    assertTrue(bound.isUpperBound(argType, empty));
    assertTrue(bound.isLowerBound(argType, empty));
  }

  /**
   * A generic class whose supertype has a nested type argument that mentions the type parameter.
   *
   * @param <T> the type parameter
   */
  static class NestedList<T> extends ArrayList<List<T>> {
    /** ID for serializing this class. */
    private static final long serialVersionUID = 20261122;
  }

  /** A field whose type is {@code NestedList<?>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private NestedList<?> wildcardNestedList;

  /** A field whose type is {@code List<List<?>>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private List<List<?>> listOfWildcardLists;

  /**
   * An eager bound captures the type whose supertype it finds. The supertype of {@code
   * NestedList<?>} is {@code List<List<CAP>>}, not {@code List<List<?>>}.
   */
  @Test
  public void testEagerBoundCapturesBeforeSupertypeSearch() {
    ReferenceType wildcardNested =
        (ReferenceType) Type.forType(fieldType(ParameterBoundTest.class, "wildcardNestedList"));
    ReferenceType listOfLists =
        (ReferenceType) Type.forType(fieldType(ParameterBoundTest.class, "listOfWildcardLists"));
    Substitution empty = Substitution.EMPTY;
    assertFalse(new EagerReferenceBound(listOfLists).isUpperBound(wildcardNested, empty));
    assertFalse(new EagerReferenceBound(wildcardNested).isLowerBound(listOfLists, empty));

    InstantiatedType stringNested =
        GenericClassType.forClass(NestedList.class).instantiate(JavaTypes.STRING_TYPE);
    InstantiatedType listOfStringLists =
        GenericClassType.forClass(List.class)
            .instantiate(GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE));
    assertTrue(new EagerReferenceBound(listOfStringLists).isUpperBound(stringNested, empty));
    assertTrue(new EagerReferenceBound(stringNested).isLowerBound(listOfStringLists, empty));
  }

  /**
   * The type variables of an eager bound stand for themselves when it is compared with a possible
   * lower bound, as for a {@link LazyReferenceBound}.
   */
  @Test
  public void testEagerGenericBoundHasFixedVariables() {
    GenericClassType listType = GenericClassType.forClass(List.class);
    ParameterBound eagerListBound =
        new EagerReferenceBound(listType.instantiate(arrayHolderVariable));
    ParameterBound stringListBound =
        new EagerReferenceBound(listType.instantiate(JavaTypes.STRING_TYPE));
    ParameterBound arrayListBound =
        new EagerReferenceBound(
            GenericClassType.forClass(ArrayList.class).instantiate(arrayHolderVariable));
    assertFalse(stringListBound.isLowerBound(eagerListBound, Substitution.EMPTY));
    assertTrue(eagerListBound.isLowerBound(eagerListBound, Substitution.EMPTY));
    assertTrue(arrayListBound.isLowerBound(eagerListBound, Substitution.EMPTY));
    assertTrue(nullBound.isLowerBound(eagerListBound, Substitution.EMPTY));
  }

  /** An intersection is a lower bound of a {@link LazyReferenceBound} if any of its members is. */
  @Test
  public void testIntersectionLowerBoundOfLazyReferenceBound() {
    InstantiatedType listOfT =
        GenericClassType.forClass(List.class).instantiate(arrayHolderVariable);
    ParameterBound lazyListBound = new LazyReferenceBound(listOfT);
    ParameterBound serializableBound =
        ParameterBound.forType(ReferenceType.forClass(Serializable.class));
    ParameterBound listAndSerializable =
        new IntersectionTypeBound(Arrays.asList(lazyListBound, serializableBound));
    ParameterBound integerAndSerializable =
        new IntersectionTypeBound(Arrays.asList(integerBound, serializableBound));
    assertTrue(listAndSerializable.isLowerBound(lazyListBound, Substitution.EMPTY));
    assertFalse(integerAndSerializable.isLowerBound(lazyListBound, Substitution.EMPTY));
  }

  @Test
  public void testLowerBoundOfOtherBounds() {
    ParameterBound intersection =
        new IntersectionTypeBound(
            Arrays.asList(
                numberBound, ParameterBound.forType(ReferenceType.forClass(Serializable.class))));

    assertTrue(selfComparableBound instanceof LazyParameterBound);
    assertTrue(nullBound.isLowerBound(intersection, Substitution.EMPTY));
    assertTrue(nullBound.isLowerBound(selfComparableBound, Substitution.EMPTY));
    assertTrue(integerBound.isLowerBound(intersection, Substitution.EMPTY));
    assertFalse(stringBound.isLowerBound(intersection, Substitution.EMPTY));
    assertFalse(integerBound.isLowerBound(selfComparableBound, Substitution.EMPTY));
    // An intersection is a lower bound of a type if any of its members is.
    assertTrue(intersection.isLowerBound(numberBound, Substitution.EMPTY));
    assertFalse(intersection.isLowerBound(integerBound, Substitution.EMPTY));
    assertFalse(intersection.isLowerBound(stringBound, Substitution.EMPTY));
    // A member other than the first can make the intersection a lower bound.
    ParameterBound runnableBound = ParameterBound.forType(ReferenceType.forClass(Runnable.class));
    ParameterBound numberAndRunnable =
        new IntersectionTypeBound(Arrays.asList(numberBound, runnableBound));
    assertTrue(numberAndRunnable.isLowerBound(runnableBound, Substitution.EMPTY));
  }

  /**
   * A lazy bound that the substitution does not instantiate is not a lower bound of anything except
   * itself.
   */
  @Test
  public void testUninstantiatedLazyParameterBoundAsLowerBound() {
    Substitution unrelated = new Substitution(arrayHolderVariable, JavaTypes.STRING_TYPE);
    for (Substitution substitution : Arrays.asList(Substitution.EMPTY, unrelated)) {
      assertFalse(selfComparableBound.isLowerBound(nullBound, substitution));
      assertFalse(selfComparableBound.isLowerBound(integerBound, substitution));
      // The substitution leaves T unchanged on both sides, so each side is Comparable<T> for the
      // same T, and a type is a lower bound of itself.
      assertTrue(selfComparableBound.isLowerBound(selfComparableBound, substitution));
    }
    Substitution noArrayVariable =
        new Substitution(
            GenericClassType.forClass(SelfComparable.class).getTypeParameters().get(0),
            JavaTypes.STRING_TYPE);
    assertFalse(arrayBound.isLowerBound(nullBound, Substitution.EMPTY));
    assertFalse(arrayBound.isLowerBound(nullBound, noArrayVariable));
  }

  /** A lazy generic array bound can be instantiated by a substitution. */
  @Test
  public void testInstantiatedLazyArrayBoundAsLowerBound() {
    Substitution substitution =
        new Substitution(arrayHolderVariable, ReferenceType.forClass(Integer.class));
    ParameterBound numberArrayBound =
        ParameterBound.forType(ArrayType.ofComponentType(ReferenceType.forClass(Number.class)));
    ParameterBound stringArrayBound =
        ParameterBound.forType(ArrayType.ofComponentType(JavaTypes.STRING_TYPE));
    assertTrue(arrayBound.isLowerBound(numberArrayBound, substitution));
    assertFalse(arrayBound.isLowerBound(stringArrayBound, substitution));
  }

  /**
   * The substitution is applied to the possible lower bound, but not to a lazy bound that it is
   * compared with.
   */
  @Test
  public void testLowerBoundDoesNotSubstituteLazyTarget() {
    Substitution substitution = new Substitution(arrayHolderVariable, JavaTypes.STRING_TYPE);
    ParameterBound stringArrayBound =
        new EagerReferenceBound(ArrayType.ofComponentType(JavaTypes.STRING_TYPE));
    // T[] is not substituted when it is the bound compared with.
    assertFalse(stringArrayBound.isLowerBound(arrayBound, substitution));
    // T[] becomes String[] when it is the possible lower bound.
    assertTrue(arrayBound.isLowerBound(stringArrayBound, substitution));
  }

  /**
   * The substitution is applied to the possible lower bound, but not to the bound that it is
   * compared with, even if that bound is an eager bound that contains a type variable.
   */
  @Test
  public void testLowerBoundDoesNotSubstituteTarget() {
    TypeVariable e = GenericClassType.forClass(List.class).getTypeParameters().get(0);
    ParameterBound eArrayBound = new EagerReferenceBound(ArrayType.ofComponentType(e));
    ParameterBound stringArrayBound =
        new EagerReferenceBound(ArrayType.ofComponentType(JavaTypes.STRING_TYPE));
    Substitution substitution = new Substitution(e, JavaTypes.STRING_TYPE);
    // E[] is not substituted when it is the bound compared with.
    assertFalse(stringArrayBound.isLowerBound(eArrayBound, substitution));
    assertFalse(
        new EagerReferenceBound(ArrayType.ofComponentType(ReferenceType.forClass(Integer.class)))
            .isLowerBound(eArrayBound, substitution));
    // E[] becomes String[] when it is the possible lower bound.
    assertTrue(eArrayBound.isLowerBound(stringArrayBound, substitution));
    assertTrue(stringArrayBound.isLowerBound(stringArrayBound, substitution));
  }

  /**
   * The type variables in the bound compared with a possible lower bound stand for themselves, even
   * if that bound is a parameterized type: {@code List<String>} is not a lower bound of {@code
   * List<E>}.
   */
  @Test
  public void testParameterizedLowerBoundDoesNotBindTarget() {
    GenericClassType listType = GenericClassType.forClass(List.class);
    TypeVariable e = listType.getTypeParameters().get(0);
    ParameterBound eListBound = new EagerReferenceBound(listType.instantiate(e));
    ParameterBound stringListBound =
        new EagerReferenceBound(listType.instantiate(JavaTypes.STRING_TYPE));
    Substitution empty = Substitution.EMPTY;
    assertFalse(stringListBound.isLowerBound(eListBound, empty));
    assertTrue(eListBound.isLowerBound(eListBound, empty));
    assertTrue(stringListBound.isLowerBound(stringListBound, empty));
  }

  /**
   * A type variable that a substitution fixes, because it occurs in the type that the substitution
   * maps another type variable to, stands for itself in an upper bound: with {@code [E := K]},
   * {@code List<Integer>} is not within the bound {@code List<K>}.
   */
  @Test
  public void testFixedVariableInUpperBoundIsNotBound() {
    GenericClassType listType = GenericClassType.forClass(List.class);
    TypeVariable e = listType.getTypeParameters().get(0);
    TypeVariable k = GenericClassType.forClass(java.util.Map.class).getTypeParameters().get(0);
    ParameterBound kListBound = new EagerReferenceBound(listType.instantiate(k));
    Substitution substitution = new Substitution(e, k);
    assertTrue(substitution.isFixed(k));
    assertFalse(
        kListBound.isUpperBound(
            listType.instantiate(JavaTypes.INT_TYPE.toBoxedPrimitive()), substitution));
    assertTrue(kListBound.isUpperBound(listType.instantiate(k), substitution));
  }

  /** A {@link LazyReferenceBound} is a type with free type variables, not one instantiation. */
  @Test
  public void testLazyReferenceBoundHasOnlyNullLowerBound() {
    GenericClassType listType = GenericClassType.forClass(List.class);
    ParameterBound lazyListBound =
        new LazyReferenceBound(listType.instantiate(arrayHolderVariable));
    ParameterBound stringListBound =
        ParameterBound.forType(listType.instantiate(JavaTypes.STRING_TYPE));

    assertFalse(stringListBound.isLowerBound(lazyListBound, Substitution.EMPTY));
    assertTrue(nullBound.isLowerBound(lazyListBound, Substitution.EMPTY));
  }

  /**
   * A subtype of the type of a {@link LazyReferenceBound}, with the same type variables, is a lower
   * bound of it.
   */
  @Test
  public void testSubtypeWithSameVariableIsLowerBoundOfLazyReferenceBound() {
    ParameterBound lazyListBound =
        new LazyReferenceBound(
            GenericClassType.forClass(List.class).instantiate(arrayHolderVariable));
    ParameterBound arrayListBound =
        new EagerReferenceBound(
            GenericClassType.forClass(ArrayList.class).instantiate(arrayHolderVariable));
    ParameterBound stringArrayListBound =
        new EagerReferenceBound(
            GenericClassType.forClass(ArrayList.class).instantiate(JavaTypes.STRING_TYPE));
    assertTrue(arrayListBound.isLowerBound(lazyListBound, Substitution.EMPTY));
    assertFalse(stringArrayListBound.isLowerBound(lazyListBound, Substitution.EMPTY));
    assertFalse(lazyListBound.isLowerBound(arrayListBound, Substitution.EMPTY));
  }

  /** A {@link LazyReferenceBound} is a lower bound of itself, but not of another type variable. */
  @Test
  public void testLazyReferenceBoundIsLowerBoundOfItself() {
    GenericClassType listType = GenericClassType.forClass(List.class);
    TypeVariable selfComparableVariable =
        GenericClassType.forClass(SelfComparable.class).getTypeParameters().get(0);
    ParameterBound lazyListBound =
        new LazyReferenceBound(listType.instantiate(arrayHolderVariable));
    ParameterBound otherLazyListBound =
        new LazyReferenceBound(listType.instantiate(selfComparableVariable));
    assertTrue(lazyListBound.isLowerBound(lazyListBound, Substitution.EMPTY));
    assertFalse(otherLazyListBound.isLowerBound(lazyListBound, Substitution.EMPTY));
  }

  /** The substitution is applied to the lower bound when the other bound is lazy. */
  @Test
  public void testSubstitutionAppliedToLowerBoundOfLazyBound() {
    ParameterBound variableBound = new EagerReferenceBound(arrayHolderVariable);
    assertTrue(
        variableBound.isLowerBound(
            selfComparableBound, new Substitution(arrayHolderVariable, JavaTypes.NULL_TYPE)));
    assertFalse(
        variableBound.isLowerBound(
            selfComparableBound, new Substitution(arrayHolderVariable, JavaTypes.STRING_TYPE)));
  }

  /** The substitution is not applied to a lazy bound whose lower bound is being checked. */
  @Test
  public void testSubstitutionNotAppliedToLazyTarget() {
    ParameterBound stringArrayBound =
        new EagerReferenceBound(ArrayType.ofComponentType(JavaTypes.STRING_TYPE));
    ParameterBound variableArrayBound =
        new EagerReferenceBound(ArrayType.ofComponentType(arrayHolderVariable));
    ParameterBound nullArrayBound =
        new EagerReferenceBound(ArrayType.ofComponentType(JavaTypes.NULL_TYPE));
    // In the target T[], T stands for itself, even though the substitution maps it to String.
    assertFalse(
        stringArrayBound.isLowerBound(
            arrayBound, new Substitution(arrayHolderVariable, JavaTypes.STRING_TYPE)));
    assertTrue(variableArrayBound.isLowerBound(arrayBound, Substitution.EMPTY));
    assertTrue(nullArrayBound.isLowerBound(arrayBound, Substitution.EMPTY));
  }

  /** An intersection is a lower bound of a lazy bound if any of its members is. */
  @Test
  public void testIntersectionAsLowerBoundOfLazyBound() {
    InstantiatedType listOfT =
        GenericClassType.forClass(List.class).instantiate(arrayHolderVariable);
    ParameterBound listAndSerializable =
        new IntersectionTypeBound(
            Arrays.<ParameterBound>asList(
                new EagerReferenceBound(listOfT),
                new EagerReferenceBound(JavaTypes.SERIALIZABLE_TYPE)));
    assertTrue(
        listAndSerializable.isLowerBound(new LazyReferenceBound(listOfT), Substitution.EMPTY));
    // List<String> is not a subtype of every instantiation of List<T>.
    ParameterBound listOfStringAndSerializable =
        new IntersectionTypeBound(
            Arrays.<ParameterBound>asList(
                new EagerReferenceBound(
                    GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE)),
                new EagerReferenceBound(JavaTypes.SERIALIZABLE_TYPE)));
    assertFalse(
        listOfStringAndSerializable.isLowerBound(
            new LazyReferenceBound(listOfT), Substitution.EMPTY));
  }

  /** An intersection is a subtype of a type if any of its members is. */
  @Test
  public void testIntersectionAsLowerBound() {
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    ParameterBound integerAndComparable =
        new IntersectionTypeBound(
            Arrays.asList(
                integerBound,
                ParameterBound.forType(
                    GenericClassType.forClass(Comparable.class).instantiate(integerType))));

    assertTrue(integerAndComparable.isLowerBound(numberBound, Substitution.EMPTY));
    assertTrue(
        integerAndComparable.isLowerBound(
            ReferenceType.forClass(Number.class), Substitution.EMPTY));
    assertFalse(integerAndComparable.isLowerBound(stringBound, Substitution.EMPTY));
    assertFalse(integerAndComparable.isLowerBound(selfComparableBound, Substitution.EMPTY));
  }

  /**
   * A class whose type parameter has a self-referential bound.
   *
   * @param <T> the type parameter
   */
  static class SelfComparable<T extends Comparable<T>> {}

  /**
   * A class with a method whose return type is a generic array.
   *
   * @param <T> the type parameter
   */
  abstract static class ArrayHolder<T> {
    /**
     * Returns an array.
     *
     * @return an array
     */
    abstract T[] array();

    /**
     * Has a parameter whose type argument is a wildcard with a lower bound.
     *
     * @param list a list
     */
    abstract void superNumbers(List<? super Number> list);
  }

  /**
   * A class whose fields have types that contain an array of its type parameter.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("unused")
  private static class ArraysOfVariable<T> {
    /** A field whose type is an array of the type parameter. */
    T[] array;

    /** A field whose type has an array of the type parameter as a type argument. */
    List<T[]> listOfArrays;
  }

  /**
   * Returns true if the bound for the given field's type, created with no type variables bound, is
   * an upper bound of {@code Object} after the type parameter of {@link ArraysOfVariable} is
   * replaced by the null type.
   *
   * @param fieldName a simple name, such as {@code array}, of a field declared in {@link
   *     ArraysOfVariable}
   * @return true if the substituted bound is an upper bound of {@code Object}
   */
  private static boolean isUpperBoundWithNullComponent(String fieldName) {
    java.lang.reflect.Type type = fieldType(ArraysOfVariable.class, fieldName);
    ParameterBound bound = ParameterBound.forType(Collections.emptySet(), type);
    TypeVariable t = GenericClassType.forClass(ArraysOfVariable.class).getTypeParameters().get(0);
    return bound.isUpperBound(JavaTypes.OBJECT_TYPE, new Substitution(t, JavaTypes.NULL_TYPE));
  }

  @Test
  public void testArrayOfTypeVariableWithNullComponent() {
    // Object is not a subtype of the array type NullType[].
    assertFalse(isUpperBoundWithNullComponent("array"));
  }

  @Test
  public void testNestedArrayOfTypeVariableWithNullComponent() {
    // Object is not a subtype of List<NullType[]>.
    assertFalse(isUpperBoundWithNullComponent("listOfArrays"));
  }

  @Test
  public void testArrayOfTypeVariableWithNullComponentAsLowerBound() {
    java.lang.reflect.Type type = fieldType(ArraysOfVariable.class, "array");
    ParameterBound bound = ParameterBound.forType(Collections.emptySet(), type);
    TypeVariable t = GenericClassType.forClass(ArraysOfVariable.class).getTypeParameters().get(0);
    Substitution nullSubstitution = new Substitution(t, JavaTypes.NULL_TYPE);
    ArrayType stringArray = ArrayType.ofComponentType(JavaTypes.STRING_TYPE);
    // NullType[] is a subtype of String[], and String[] is not a subtype of NullType[].
    assertTrue(bound.isLowerBound(stringArray, nullSubstitution));
    assertFalse(bound.isUpperBound(stringArray, nullSubstitution));
  }

  /**
   * A generic class with an inner class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class Outer<T> {
    /**
     * An inner class, whose owner type has a type variable.
     *
     * @param <U> the type parameter
     */
    class Inner<U> {}

    /**
     * A field whose type is a generic array type in which a type variable occurs only in an owner
     * type.
     */
    Inner<String>[] innerArray;

    /** A field whose type has an owner type in declaration form. */
    Inner<String> inner;

    /**
     * An inner class whose type parameter has a recursive bound that mentions {@link Inner}, whose
     * owner type is {@code Outer<T>}.
     *
     * @param <V> the type parameter
     */
    class SelfInnerBound<V extends List<Inner<V>>> {}

    /**
     * A class whose type parameter has a self-referential bound that contains a generic member
     * class whose owner type is in declaration form, {@code Outer<T>}.
     *
     * @param <V> the type parameter
     */
    class DeclarationOwnerBound<V extends Map<V, Inner<String>>> {}

    /**
     * A class whose type parameter has a self-referential bound that contains a generic member
     * class whose owner type is fixed, {@code Outer<String>}.
     *
     * @param <V> the type parameter
     */
    class FixedOwnerBound<V extends Map<V, Outer<String>.Inner<String>>> {}
  }

  /**
   * A lazy bound for a member class whose owner type is in declaration form keeps the owner type
   * when it is converted, so that a later substitution reaches the owner's type parameter.
   */
  @Test
  public void testConvertedBoundKeepsDeclarationFormOwner() {
    java.lang.reflect.Type innerType = fieldType(Outer.class, "inner");
    ReferenceBound converted = new LazyParameterBound(innerType).toReferenceBound();
    assertNotNull(converted);
    ClassOrInterfaceType convertedType = (ClassOrInterfaceType) converted.getBoundType();
    assertTrue(convertedType.isMemberClass());
    assertEquals(Type.forType(innerType), convertedType);
    GenericClassType outer = GenericClassType.forClass(Outer.class);
    TypeVariable t = outer.getTypeParameters().get(0);
    ClassOrInterfaceType substituted =
        convertedType.substitute(new Substitution(t, JavaTypes.STRING_TYPE));
    assertEquals(outer.instantiate(JavaTypes.STRING_TYPE), substituted.enclosingType);
  }

  /**
   * A generic class whose type parameter has a bound, with an inner class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class BoundedOuter<T extends Number> {
    /**
     * An inner class, whose owner type has a type variable.
     *
     * @param <U> the type parameter
     */
    class Inner<U> {}

    /** A field whose type has an owner type in declaration form. */
    Inner<String> inner;
  }

  /**
   * A substitution that changes only the bound of the type parameter of a declaration-form owner
   * changes the owner.
   */
  @Test
  public void testSubstitutionChangingOwnerVariableBound() {
    TypeVariable t = GenericClassType.forClass(BoundedOuter.class).getTypeParameters().get(0);
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    TypeVariable integerBoundedT =
        t.createCopyWithBounds(t.getLowerTypeBound(), ParameterBound.forType(integerType));
    ParameterBound substituted =
        new LazyParameterBound(fieldType(BoundedOuter.class, "inner"))
            .substitute(new Substitution(t, integerBoundedT));
    assertTrue(substituted instanceof ReferenceBound);
    ClassOrInterfaceType innerType =
        (ClassOrInterfaceType) ((ReferenceBound) substituted).getBoundType();
    assertTrue(innerType.isMemberClass());
    InstantiatedType ownerType = (InstantiatedType) innerType.enclosingType;
    TypeVariable ownerArgument =
        (TypeVariable) ((ReferenceArgument) ownerType.getTypeArguments().get(0)).getReferenceType();
    assertEquals(integerType, ((ReferenceBound) ownerArgument.getUpperTypeBound()).getBoundType());
  }

  /** Converting a lazy bound keeps the declaration-form owner type of a member class in it. */
  @Test
  public void testLazyBoundKeepsDeclarationFormOwner() {
    TypeVariable v = TypeVariable.forType(Outer.SelfInnerBound.class.getTypeParameters()[0]);
    ParameterBound bound = v.getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    ReferenceBound converted = ((LazyParameterBound) bound).toReferenceBound();
    assertNotNull(converted);
    InstantiatedType listType = (InstantiatedType) converted.getBoundType();
    ClassOrInterfaceType inner =
        (ClassOrInterfaceType)
            ((ReferenceArgument) listType.getTypeArguments().get(0)).getReferenceType();
    assertTrue(inner.isMemberClass());
    assertEquals(Outer.class, inner.enclosingType.getRuntimeClass());
    // The owner type is Outer<T>, not raw Outer.
    assertTrue(inner.enclosingType.isGenericForm());
    // The owner type is the declaration of Outer itself, not an equivalent InstantiatedType.
    assertSame(GenericClassType.forClass(Outer.class), inner.enclosingType);
  }

  /**
   * A generic array type in which a type variable occurs only in an owner type is within itself as
   * a bound. The conversion of a reflection type to a {@link ReferenceType} keeps the owner type,
   * and a substitution applies to it.
   */
  @Test
  public void testGenericArrayWithVariableInOwnerType() {
    java.lang.reflect.Type arrayType = fieldType(Outer.class, "innerArray");
    ParameterBound bound = ParameterBound.forType(Collections.emptySet(), arrayType);
    Type argType = Type.forType(arrayType);
    // The conversion retains the owner type, Outer<T>, so T is a type parameter of the result.
    TypeVariable t = TypeVariable.forType(Outer.class.getTypeParameters()[0]);
    assertTrue(((ReferenceType) argType).getTypeParameters().contains(t));
    Substitution empty = Substitution.EMPTY;
    assertTrue(bound.isUpperBound(argType, empty));
    assertTrue(bound.isLowerBound(argType, empty));

    // The owner type, Outer<T>, is kept and substituted:  with T := String, the bound is
    // Outer<String>.Inner<String>[], which is independent of the field that the bound came from.
    Substitution tIsString = new Substitution(t, JavaTypes.STRING_TYPE);
    Type stringOwnerArray = Type.forType(fieldType(ParameterBoundTest.class, "stringOwnerArray"));
    Type integerOwnerArray = Type.forType(fieldType(ParameterBoundTest.class, "integerOwnerArray"));
    ReferenceType substituted = ((ReferenceBound) bound.substitute(tIsString)).getBoundType();
    assertEquals(stringOwnerArray, substituted);
    assertNotEquals(integerOwnerArray, substituted);
    assertTrue(bound.isUpperBound(stringOwnerArray, tIsString));
    // Subtyping compares the enclosing types, so the bound rejects a different owner type.
    assertFalse(bound.isUpperBound(integerOwnerArray, tIsString));
  }

  /**
   * A field of a generic array type whose element type has the owner type {@code Outer<String>}.
   */
  @SuppressWarnings("unused")
  private static Outer<String>.Inner<String>[] stringOwnerArray;

  /**
   * A field of a generic array type whose element type has the owner type {@code Outer<Integer>}.
   */
  @SuppressWarnings("unused")
  private static Outer<Integer>.Inner<String>[] integerOwnerArray;

  /**
   * A generic class with a non-generic inner class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class GenericOuter<T> {
    /** An inner class that has no type parameter of its own. */
    class NonGenericInner {}

    /** A field whose type is an array of a non-generic member class of a generic class. */
    NonGenericInner[] innerArray;
  }

  /** A field whose type is a non-generic member class of a parameterized type. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private GenericOuter<String>.NonGenericInner stringInner;

  /** A field whose type is an array of a non-generic member class of a parameterized type. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private GenericOuter<String>.NonGenericInner[] stringInnerArray;

  @Test
  public void testNonGenericMemberClassBoundWithMatchingType() {
    java.lang.reflect.Type type = fieldType(ParameterBoundTest.class, "stringInner");
    ParameterBound bound = ParameterBound.forType(Collections.emptySet(), type);
    Type argType = Type.forType(type);
    Substitution empty = Substitution.EMPTY;
    assertTrue(bound.isUpperBound(argType, empty));
    assertTrue(bound.isLowerBound(argType, empty));
    assertFalse(bound.isUpperBound(JavaTypes.STRING_TYPE, empty));
  }

  /**
   * A generic class with a generic member class, which has a non-generic member class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class TwoLevelOuter<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    class Middle<U> {
      /** A member class that has no type parameter of its own. */
      class Leaf {}
    }
  }

  /** A field whose type is {@code TwoLevelOuter<String>.Middle<Integer>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private TwoLevelOuter<String>.Middle<Integer> stringMiddle;

  /** A field whose type is {@code TwoLevelOuter<Long>.Middle<Integer>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private TwoLevelOuter<Long>.Middle<Integer> longMiddle;

  /** A field whose type is {@code TwoLevelOuter<String>.Middle<Integer>.Leaf}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private TwoLevelOuter<String>.Middle<Integer>.Leaf stringLeaf;

  /** A field whose type is {@code TwoLevelOuter<Long>.Middle<Integer>.Leaf}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private TwoLevelOuter<Long>.Middle<Integer>.Leaf longLeaf;

  @Test
  public void testMemberClassBoundComparesAllEnclosingTypes() {
    Substitution empty = Substitution.EMPTY;
    for (String[] fieldNames :
        Arrays.asList(
            new String[] {"stringMiddle", "longMiddle"}, new String[] {"stringLeaf", "longLeaf"})) {
      ReferenceType stringType =
          (ReferenceType) Type.forType(fieldType(ParameterBoundTest.class, fieldNames[0]));
      ReferenceType longType =
          (ReferenceType) Type.forType(fieldType(ParameterBoundTest.class, fieldNames[1]));
      EagerReferenceBound bound = new EagerReferenceBound(stringType);
      assertTrue(bound.isUpperBound(stringType, empty));
      assertTrue(bound.isLowerBound(stringType, empty));
      // The types differ only in the type argument of the outermost enclosing type.
      assertFalse(bound.isUpperBound(longType, empty));
      assertFalse(bound.isLowerBound(longType, empty));
    }
  }

  @Test
  public void testArrayOfNonGenericMemberClassBound() {
    java.lang.reflect.Type type = fieldType(ParameterBoundTest.class, "stringInnerArray");
    Type argType = Type.forType(type);
    Substitution empty = Substitution.EMPTY;
    ArrayType stringArray = ArrayType.ofComponentType(JavaTypes.STRING_TYPE);
    // The same member class with another owner type is a different type.
    Type otherOwnerArray =
        Type.forType(fieldType(ParameterBoundTest.class, "integerOwnerNonGenericInnerArray"));
    // ParameterBound.forType creates an eager bound, so also test a lazy bound directly:  an empty
    // substitution materializes it.
    for (ParameterBound bound :
        Arrays.asList(
            ParameterBound.forType(Collections.emptySet(), type), new LazyParameterBound(type))) {
      assertTrue(bound.isUpperBound(argType, empty));
      assertTrue(bound.isLowerBound(argType, empty));
      assertFalse(bound.isUpperBound(JavaTypes.STRING_TYPE, empty));
      assertFalse(bound.isUpperBound(stringArray, empty));
      assertFalse(bound.isLowerBound(stringArray, empty));
      assertFalse(bound.isUpperBound(otherOwnerArray, empty));
      assertFalse(bound.isLowerBound(otherOwnerArray, empty));
    }
    assertTrue(new LazyParameterBound(type).substitute(empty) instanceof ReferenceBound);
  }

  /**
   * A field of a generic array type of a member class whose owner type is {@code
   * GenericOuter<Integer>}.
   */
  @SuppressWarnings("unused")
  private static GenericOuter<Integer>.NonGenericInner[] integerOwnerNonGenericInnerArray;

  /**
   * A generic class with a generic member class that has a non-generic member class.
   *
   * @param <A> the type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class ThreeLevelPlain<A> {
    /**
     * A generic member class that has a non-generic member class.
     *
     * @param <B> the type parameter
     */
    class Middle<B> {
      /** A non-generic member class of a generic member class. */
      class Plain {}
    }
  }

  /** A field whose type is a non-generic member class with two parameterized enclosing types. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private ThreeLevelPlain<String>.Middle<Integer>.Plain stringPlain;

  /** A field like {@link #stringPlain}, but whose outermost type argument differs. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private ThreeLevelPlain<Number>.Middle<Integer>.Plain numberPlain;

  /** A bound that is a non-generic member class is compared with each of its enclosing types. */
  @Test
  public void testNonGenericMemberClassBoundComparesAllEnclosingTypes() {
    java.lang.reflect.Type stringType = fieldType(ParameterBoundTest.class, "stringPlain");
    Type numberType = Type.forType(fieldType(ParameterBoundTest.class, "numberPlain"));
    ParameterBound bound = new LazyParameterBound(stringType);
    Substitution empty = Substitution.EMPTY;
    assertTrue(bound.isUpperBound(Type.forType(stringType), empty));
    assertTrue(bound.isLowerBound(Type.forType(stringType), empty));
    assertFalse(bound.isUpperBound(numberType, empty));
    assertFalse(bound.isLowerBound(numberType, empty));
  }

  @Test
  public void testArrayOfNonGenericMemberClassWithVariableInOwnerType() {
    // The type is GenericOuter<T>.NonGenericInner[], in which T occurs only in the owner type.
    // T is in the variable set, so the bound is lazy.  A substitution that does not instantiate T
    // leaves the bound lazy.
    java.lang.reflect.Type type = fieldType(GenericOuter.class, "innerArray");
    ParameterBound bound =
        ParameterBound.forType(
            Collections.singleton(GenericOuter.class.getTypeParameters()[0]), type);
    assertTrue(bound instanceof LazyParameterBound);
    assertSame(bound, bound.substitute(Substitution.EMPTY));
    TypeVariable t = GenericClassType.forClass(GenericOuter.class).getTypeParameters().get(0);
    assertEquals(Collections.singletonList(t), bound.getTypeParameters());
    // With T standing for itself, the bound is the generic form of its class.
    ParameterBound converted = ((LazyParameterBound) bound).toReferenceBound();
    assertNotNull(converted);
    assertTrue(converted.isUpperBound(Type.forType(type), Substitution.EMPTY));
    ParameterBound substituted = bound.substitute(new Substitution(t, JavaTypes.STRING_TYPE));
    assertTrue(substituted instanceof ReferenceBound);
    Type stringInnerArray = Type.forType(fieldType(ParameterBoundTest.class, "stringInnerArray"));
    assertEquals(stringInnerArray, ((ReferenceBound) substituted).getBoundType());
  }

  /**
   * A class whose type parameter is bounded by a non-generic member class of a generic class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("unused")
  private static class NonGenericMemberClassBound<T extends GenericOuter<String>.NonGenericInner> {}

  /** A subclass of a non-generic member class of a generic class. */
  private static class NonGenericInnerSub extends GenericOuter<String>.NonGenericInner {
    /**
     * Creates a NonGenericInnerSub.
     *
     * @param outer the enclosing instance
     */
    NonGenericInnerSub(GenericOuter<String> outer) {
      outer.super();
    }
  }

  /**
   * A class whose type parameter's bound contains a non-generic member class whose owner type
   * mentions the type parameter.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("unused")
  private static class OwnerVariableBound<T extends List<GenericOuter<T>.NonGenericInner>> {}

  /** A field whose type is a list of a non-generic member class of a parameterized type. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private List<GenericOuter<String>.NonGenericInner> stringInnerList;

  @Test
  public void testBoundWithVariableInOwnerTypeIsLazy() {
    // Converting the bound eagerly would convert T, whose bound is being converted, without end.
    TypeVariable t = GenericClassType.forClass(OwnerVariableBound.class).getTypeParameters().get(0);
    assertTrue(t.getUpperTypeBound() instanceof LazyParameterBound);
  }

  @Test
  public void testBoundWithConcreteOwnerTypeIsEager() {
    java.lang.reflect.Type type = fieldType(ParameterBoundTest.class, "stringInnerList");
    ParameterBound bound = ParameterBound.forType(Collections.emptySet(), type);
    assertTrue(bound instanceof EagerReferenceBound);
    assertTrue(bound.isUpperBound(Type.forType(type), Substitution.EMPTY));
  }

  /**
   * A class with a field whose type mentions the first of its type parameters.
   *
   * @param <T> a type parameter that occurs in the field type
   * @param <U> a type parameter that does not occur in the field type
   */
  @SuppressWarnings({"unused", "UnusedVariable"}) // the field is read reflectively
  private static class ListOfFirstVariable<T, U> {
    /** A field whose type mentions {@code T}. */
    List<T> list;
  }

  @Test
  public void testLazyLowerBoundAppliesSubstitutionOnce() {
    ParameterBound lazy = new LazyParameterBound(fieldType(ListOfFirstVariable.class, "list"));
    List<TypeVariable> parameters =
        GenericClassType.forClass(ListOfFirstVariable.class).getTypeParameters();
    TypeVariable u = parameters.get(1);
    // The substitution makes the bound List<U>.  Applying it again would make it List<String>.
    Substitution substitution = new Substitution(parameters, u, JavaTypes.STRING_TYPE);
    InstantiatedType listOfString =
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE);
    InstantiatedType listOfU = GenericClassType.forClass(List.class).instantiate(u);
    assertFalse(lazy.isLowerBound(new EagerReferenceBound(listOfString), substitution));
    assertTrue(lazy.isLowerBound(new EagerReferenceBound(listOfU), substitution));
  }

  /** A lazy bound is compared with a type after the substitution is applied to it only once. */
  @Test
  public void testLazyBoundComparedWithTypeAppliesSubstitutionOnce() {
    ParameterBound lazy = new LazyParameterBound(fieldType(ArraysOfVariable.class, "array"));
    TypeVariable t = GenericClassType.forClass(ArraysOfVariable.class).getTypeParameters().get(0);
    TypeVariable u =
        GenericClassType.forClass(ListOfFirstVariable.class).getTypeParameters().get(1);
    ArrayType stringArray = ArrayType.ofComponentType(JavaTypes.STRING_TYPE);
    // The substitution makes the bound U[], in which U stands for itself.  Applying the
    // substitution again would make it String[].
    Substitution chained = new Substitution(Arrays.asList(t, u), u, JavaTypes.STRING_TYPE);
    assertFalse(lazy.isUpperBound(stringArray, chained));
    assertFalse(lazy.isLowerBound(stringArray, chained));
    Substitution direct = new Substitution(t, JavaTypes.STRING_TYPE);
    assertTrue(lazy.isUpperBound(stringArray, direct));
    assertTrue(lazy.isLowerBound(stringArray, direct));
  }

  /** The substitution is applied to a possible lower bound, but not to the other bound. */
  @Test
  public void testSubstitutionNotAppliedToReceiverOfHasLowerBound() {
    ParameterBound variableBound = new EagerReferenceBound(arrayHolderVariable);
    Substitution substitution = new Substitution(arrayHolderVariable, JavaTypes.STRING_TYPE);
    // T stands for itself in variableBound, so String is not a lower bound of it.
    assertFalse(stringBound.isLowerBound(variableBound, substitution));
    assertTrue(nullBound.isLowerBound(variableBound, substitution));
  }

  /**
   * A {@link LazyParameterBound} is a lower bound of the {@link ReferenceBound} that it converts
   * to, though the substitution does not instantiate it.
   */
  @Test
  public void testLazyParameterBoundIsLowerBoundOfItsConversion() {
    LazyParameterBound lazy = new LazyParameterBound(fieldType(ListOfFirstVariable.class, "list"));
    ReferenceBound converted = lazy.toReferenceBound();
    assertNotNull(converted);
    assertTrue(converted.hasLowerBound(lazy, Substitution.EMPTY));
  }

  /**
   * A generic class with a generic member class that has a generic member class.
   *
   * @param <A> the type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class ThreeLevelOuter<A> {
    /**
     * A generic member class that has a generic member class.
     *
     * @param <B> the type parameter
     */
    class Middle<B> {
      /**
       * A generic member class of a generic member class.
       *
       * @param <U> the type parameter
       */
      class Inner<U> {}

      /** A field whose type has owner types in declaration form. */
      Inner<String> inner;
    }
  }

  /** Substituting only the outermost owner type argument keeps the substituted owner. */
  @Test
  public void testSubstitutionOfOutermostOwnerArgument() {
    ParameterBound bound = new LazyParameterBound(fieldType(ThreeLevelOuter.Middle.class, "inner"));
    GenericClassType outer = GenericClassType.forClass(ThreeLevelOuter.class);
    TypeVariable a = outer.getTypeParameters().get(0);
    ParameterBound substituted = bound.substitute(new Substitution(a, JavaTypes.STRING_TYPE));
    assertTrue(substituted instanceof ReferenceBound);
    // The result is ThreeLevelOuter<String>.Middle<B>.Inner<String>.
    ClassOrInterfaceType innerType =
        (ClassOrInterfaceType) ((ReferenceBound) substituted).getBoundType();
    assertTrue(innerType.isMemberClass());
    assertTrue(innerType.runtimeClassIs(ThreeLevelOuter.Middle.Inner.class));
    assertEquals(
        Collections.singletonList(TypeArgument.forType(JavaTypes.STRING_TYPE)),
        innerType.getTypeArguments());
    ClassOrInterfaceType middleType = innerType.enclosingType;
    assertTrue(middleType.isMemberClass());
    assertTrue(middleType.runtimeClassIs(ThreeLevelOuter.Middle.class));
    // Middle's own type argument is still its type parameter B.
    TypeVariable b =
        GenericClassType.forClass(ThreeLevelOuter.Middle.class).directTypeParameters().get(0);
    assertEquals(Collections.singletonList(TypeArgument.forType(b)), middleType.getTypeArguments());
    assertEquals(outer.instantiate(JavaTypes.STRING_TYPE), middleType.enclosingType);
  }

  @Test
  public void testNonGenericMemberClassBound() throws NoSuchFieldException {
    TypeVariable t =
        GenericClassType.forClass(NonGenericMemberClassBound.class).getTypeParameters().get(0);
    ReferenceType stringInner =
        (ReferenceType) Type.forType(fieldType(ParameterBoundTest.class, "stringOwnerInner"));
    ReferenceType integerInner =
        (ReferenceType) Type.forType(fieldType(ParameterBoundTest.class, "integerOwnerInner"));
    assertTrue(t.canBeInstantiatedBy(stringInner));
    assertFalse(t.canBeInstantiatedBy(integerInner));
    assertFalse(t.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
    java.lang.reflect.Type declaredBound =
        NonGenericMemberClassBound.class.getTypeParameters()[0].getBounds()[0];
    assertTrue(t.canBeInstantiatedBy(ReferenceType.forType(declaredBound)));
    assertTrue(t.canBeInstantiatedBy(nonGenericInnerFieldType("stringInner")));
    assertFalse(t.canBeInstantiatedBy(nonGenericInnerFieldType("integerInner")));
    assertTrue(t.canBeInstantiatedBy(ClassOrInterfaceType.forClass(NonGenericInnerSub.class)));
  }

  /**
   * A class whose second type parameter is bounded by a non-generic member class whose owner type
   * has the first type parameter as its type argument.
   *
   * @param <U> the type parameter that is the type argument of the owner type in the bound of
   *     {@code T}
   * @param <T> the type parameter whose bound is a non-generic member class
   */
  @SuppressWarnings("unused")
  private static class OwnerVariableMemberClassBound<
      U, T extends GenericOuter<U>.NonGenericInner> {}

  @Test
  public void testSubstituteIntoOwnerTypeOfMemberClassBound() {
    List<TypeVariable> typeParameters =
        GenericClassType.forClass(OwnerVariableMemberClassBound.class).getTypeParameters();
    ParameterBound bound =
        typeParameters
            .get(1)
            .getUpperTypeBound()
            .substitute(new Substitution(typeParameters.get(0), JavaTypes.STRING_TYPE));
    ReferenceType stringInner =
        (ReferenceType) Type.forType(fieldType(ParameterBoundTest.class, "stringOwnerInner"));
    assertEquals(ParameterBound.forType(stringInner), bound);
  }

  @Test
  public void testEagerMemberClassBound() {
    ReferenceType stringInner =
        (ReferenceType) Type.forType(fieldType(ParameterBoundTest.class, "stringOwnerInner"));
    ReferenceType integerInner =
        (ReferenceType) Type.forType(fieldType(ParameterBoundTest.class, "integerOwnerInner"));
    ParameterBound bound = ParameterBound.forType(stringInner);
    Substitution empty = Substitution.EMPTY;
    assertTrue(bound.isUpperBound(stringInner, empty));
    assertFalse(bound.isUpperBound(integerInner, empty));
    assertFalse(bound.isUpperBound(JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE), empty));
    assertTrue(bound.isLowerBound(stringInner, empty));
    assertFalse(ParameterBound.forType(JavaTypes.STRING_TYPE).isLowerBound(stringInner, empty));
  }

  /**
   * A class whose type parameters are unbounded or bounded by a non-generic member class of a
   * generic class.
   *
   * @param <S> an unbounded type parameter
   * @param <U> a type parameter bounded by {@code GenericOuter<String>.NonGenericInner}
   */
  @SuppressWarnings("unused")
  private static class MemberBoundVariables<S, U extends GenericOuter<String>.NonGenericInner> {}

  /**
   * A class whose type parameter is bounded by a non-generic member class of a generic class.
   *
   * @param <V> a type parameter bounded by {@code GenericOuter<Integer>.NonGenericInner}
   */
  @SuppressWarnings("unused")
  private static class IntegerOwnerBound<V extends GenericOuter<Integer>.NonGenericInner> {}

  /**
   * Tests that comparing a type variable bounded by a non-generic member class of a generic class,
   * as in {@code T extends GenericOuter<String>.NonGenericInner}, with another type variable
   * compares their bounds, including the owner types of the bounds.
   */
  @Test
  public void testNonGenericMemberClassBoundComparedWithBound() {
    TypeVariable t =
        GenericClassType.forClass(NonGenericMemberClassBound.class).getTypeParameters().get(0);
    List<TypeVariable> parameters =
        GenericClassType.forClass(MemberBoundVariables.class).getTypeParameters();
    TypeVariable s = parameters.get(0);
    TypeVariable u = parameters.get(1);
    TypeVariable v = GenericClassType.forClass(IntegerOwnerBound.class).getTypeParameters().get(0);

    assertFalse(s.isInstantiationOf(t));
    assertTrue(u.isInstantiationOf(t));
    assertFalse(v.isInstantiationOf(t));
  }

  /**
   * Tests that a substitution is applied to the owner type of a non-generic member class in a
   * bound, as in {@code GenericOuter<X>.NonGenericInner}.
   */
  @Test
  public void testNonGenericMemberClassBoundWithOwnerVariable() {
    java.lang.reflect.Type declaredBound =
        OwnerVariableMemberBound.class.getTypeParameters()[1].getBounds()[0];
    ParameterBound bound = ParameterBound.forType(Collections.emptySet(), declaredBound);
    TypeVariable x = TypeVariable.forType(OwnerVariableMemberBound.class.getTypeParameters()[0]);
    Substitution substitution = new Substitution(x, JavaTypes.STRING_TYPE);

    ReferenceType stringOwner =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "stringOwnerInner"));
    ReferenceType integerOwner =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "integerOwnerInner"));

    assertTrue(bound.isUpperBound(stringOwner, substitution));
    assertFalse(bound.isUpperBound(integerOwner, substitution));
    assertTrue(bound.isLowerBound(stringOwner, substitution));
    assertFalse(bound.isLowerBound(integerOwner, substitution));

    ParameterBound substituted = bound.substitute(substitution);
    assertTrue(substituted instanceof ReferenceBound);
    assertEquals(stringOwner, ((ReferenceBound) substituted).getBoundType());
  }

  /**
   * Tests that, when a substitution does not map the type variable in the owner type of a
   * non-generic member class in a bound, as in {@code GenericOuter<X>.NonGenericInner}, that type
   * variable stands for an unknown type. A substitution that maps it still determines the owner
   * type.
   */
  @Test
  public void testNonGenericMemberClassBoundWithUnmappedOwnerVariable() {
    java.lang.reflect.Type declaredBound =
        OwnerVariableMemberBound.class.getTypeParameters()[1].getBounds()[0];
    ParameterBound bound = ParameterBound.forType(Collections.emptySet(), declaredBound);
    TypeVariable x = TypeVariable.forType(OwnerVariableMemberBound.class.getTypeParameters()[0]);
    ReferenceType stringOwner =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "stringOwnerInner"));
    ReferenceType integerOwner =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "integerOwnerInner"));

    Substitution empty = Substitution.EMPTY;
    assertTrue(bound.isUpperBound(stringOwner, empty));
    assertTrue(bound.isUpperBound(integerOwner, empty));
    assertFalse(bound.isUpperBound(JavaTypes.STRING_TYPE, empty));

    Substitution integerSubstitution =
        new Substitution(x, ClassOrInterfaceType.forClass(Integer.class));
    assertFalse(bound.isUpperBound(stringOwner, integerSubstitution));
    assertTrue(bound.isUpperBound(integerOwner, integerSubstitution));
  }

  /**
   * A class whose type parameter has a bound that refers to the type parameter only through the
   * owner type of a non-generic member class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("unused")
  private static class OwnerComparableRecursiveBound<
      T extends Comparable<GenericOuter<T>.NonGenericInner>> {}

  /**
   * Tests that a bound that refers to its type variable only through the owner type of a
   * non-generic member class is lazy, so that converting the type variable terminates.
   */
  @Test
  public void testBoundRecursiveThroughMemberClassOwner() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(OwnerComparableRecursiveBound.class).getTypeParameters();
    assertEquals(1, parameters.size());
    java.lang.reflect.TypeVariable<?> t =
        OwnerComparableRecursiveBound.class.getTypeParameters()[0];
    Set<java.lang.reflect.TypeVariable<?>> variableSet = new HashSet<>();
    variableSet.add(t);
    assertTrue(ParameterBound.forType(variableSet, t.getBounds()[0]) instanceof LazyParameterBound);

    // A bound whose owner type has no type variable is still eager.
    java.lang.reflect.Type concreteBound =
        NonGenericMemberClassBound.class.getTypeParameters()[0].getBounds()[0];
    java.lang.reflect.Type comparableOfConcrete =
        fieldType(ParameterBoundTest.class, "comparableOfStringOwnerInner");
    assertTrue(
        ParameterBound.forType(Collections.emptySet(), comparableOfConcrete)
            instanceof EagerReferenceBound);
    assertTrue(
        ParameterBound.forType(Collections.emptySet(), concreteBound)
            instanceof EagerReferenceBound);
  }

  /** A field of type {@code Comparable<GenericOuter<String>.NonGenericInner>}. */
  @SuppressWarnings("unused")
  private static Comparable<GenericOuter<String>.NonGenericInner> comparableOfStringOwnerInner;

  /**
   * A generic class whose second type parameter is bounded by its first, and which has a
   * non-generic member class.
   *
   * @param <Y> a type parameter
   * @param <X> a type parameter bounded by {@code Y}
   */
  @SuppressWarnings("unused")
  private static class DeclarationFormOwner<Y, X extends Y> {
    /** A non-generic member class. */
    class Inner {}

    /** A field of type {@code DeclarationFormOwner<Y, X>.Inner}. */
    Inner inner;
  }

  /**
   * Substituting into a lazy bound for a non-generic member class whose owner type is in
   * declaration form applies the substitution to the bounds of a type variable in the owner type
   * that the substitution maps to itself.
   */
  @Test
  public void testSubstitutionIntoDeclarationFormOwnerOfNonGenericMemberClass()
      throws NoSuchFieldException {
    java.lang.reflect.Type innerType =
        DeclarationFormOwner.class.getDeclaredField("inner").getGenericType();
    assertTrue(innerType instanceof java.lang.reflect.ParameterizedType);
    java.lang.reflect.TypeVariable<?>[] parameters = DeclarationFormOwner.class.getTypeParameters();
    TypeVariable y = TypeVariable.forType(parameters[0]);
    TypeVariable x = TypeVariable.forType(parameters[1]);
    ReferenceType numberType = ClassOrInterfaceType.forClass(Number.class);
    Substitution substitution =
        new Substitution(Arrays.asList(y, x), Arrays.<ReferenceType>asList(numberType, x));

    ParameterBound result = new LazyParameterBound(innerType).substitute(substitution);
    assertTrue(result instanceof ReferenceBound);
    ClassOrInterfaceType resultType =
        (ClassOrInterfaceType) ((ReferenceBound) result).getBoundType();
    assertTrue(resultType.enclosingType instanceof InstantiatedType);
    List<TypeArgument> ownerArguments =
        ((InstantiatedType) resultType.enclosingType).getTypeArguments();
    assertEquals(numberType, ((ReferenceArgument) ownerArguments.get(0)).getReferenceType());
    TypeVariable xInOwner =
        (TypeVariable) ((ReferenceArgument) ownerArguments.get(1)).getReferenceType();
    assertEquals(x, xInOwner);
    assertEquals(numberType, ((ReferenceBound) xInOwner.getUpperTypeBound()).getBoundType());
  }

  /**
   * Substituting into a lazy bound for a non-generic member class whose owner type is in
   * declaration form keeps the owner type, rather than replacing the result by the generic form of
   * the member class, if the substitution maps a type variable of the owner type to a copy of it
   * with other bounds. The generic form would discard the bounds of the copy.
   */
  @Test
  public void testSubstitutionOfTypeVariableCopyIntoDeclarationFormOwner()
      throws NoSuchFieldException {
    java.lang.reflect.Type innerType =
        DeclarationFormOwner.class.getDeclaredField("inner").getGenericType();
    java.lang.reflect.TypeVariable<?>[] parameters = DeclarationFormOwner.class.getTypeParameters();
    TypeVariable y = TypeVariable.forType(parameters[0]);
    TypeVariable x = TypeVariable.forType(parameters[1]);
    ReferenceType numberType = ClassOrInterfaceType.forClass(Number.class);
    TypeVariable yCopy =
        y.createCopyWithBounds(y.getLowerTypeBound(), new EagerReferenceBound(numberType));
    assertEquals(y, yCopy);
    assertFalse(y.isIdenticalTo(yCopy));
    Substitution substitution =
        new Substitution(Arrays.asList(y, x), Arrays.<ReferenceType>asList(yCopy, x));

    ParameterBound result = new LazyParameterBound(innerType).substitute(substitution);
    assertTrue(result instanceof ReferenceBound);
    ClassOrInterfaceType resultType =
        (ClassOrInterfaceType) ((ReferenceBound) result).getBoundType();
    // The owner type's type arguments are copies of its type parameters, so the result is in
    // generic form.
    assertTrue(resultType.isGenericForm());
    assertTrue(resultType.enclosingType instanceof InstantiatedType);
    List<TypeArgument> ownerArguments =
        ((InstantiatedType) resultType.enclosingType).getTypeArguments();
    TypeVariable yInOwner =
        (TypeVariable) ((ReferenceArgument) ownerArguments.get(0)).getReferenceType();
    assertTrue(yInOwner.isIdenticalTo(yCopy));
    TypeVariable xInOwner =
        (TypeVariable) ((ReferenceArgument) ownerArguments.get(1)).getReferenceType();
    TypeVariable xBound =
        (TypeVariable) ((ReferenceBound) xInOwner.getUpperTypeBound()).getBoundType();
    assertTrue(xBound.isIdenticalTo(yCopy));
  }

  /**
   * A class whose second type parameter is bounded by a generic member class whose owner type has
   * the first type parameter as its type argument. The first type parameter occurs only in the
   * owner type.
   *
   * @param <U> the type parameter that is the type argument of the owner type in the bound of
   *     {@code T}
   * @param <T> the type parameter whose bound is a generic member class
   */
  @SuppressWarnings("unused")
  private static class OwnerVariableGenericMemberClassBound<U, T extends Outer<U>.Inner<Integer>> {}

  /** A field whose type is a generic member class whose owner type has the type argument String. */
  @SuppressWarnings("unused")
  private static Outer<String>.Inner<Integer> stringOuterIntegerInner;

  /** A field whose type is a generic member class whose owner type has the type argument Long. */
  @SuppressWarnings("unused")
  private static Outer<Long>.Inner<Integer> longOuterIntegerInner;

  @Test
  public void testLazyGenericMemberClassBoundWithVariableInOwnerType() {
    // The bound of T is eager, because T does not occur in it.  Test a lazy bound for the same
    // type, as a bound that is lazy for another reason would contain.
    java.lang.reflect.Type boundType =
        OwnerVariableGenericMemberClassBound.class.getTypeParameters()[1].getBounds()[0];
    LazyParameterBound bound = new LazyParameterBound(boundType);
    TypeVariable u =
        GenericClassType.forClass(OwnerVariableGenericMemberClassBound.class)
            .getTypeParameters()
            .get(0);
    assertEquals(Collections.singletonList(u), bound.getTypeParameters());
    Substitution substitution = new Substitution(u, JavaTypes.STRING_TYPE);
    ReferenceType stringOuter =
        (ReferenceType)
            Type.forType(fieldType(ParameterBoundTest.class, "stringOuterIntegerInner"));
    ReferenceType longOuter =
        (ReferenceType) Type.forType(fieldType(ParameterBoundTest.class, "longOuterIntegerInner"));
    assertEquals(ParameterBound.forType(stringOuter), bound.substitute(substitution));
    assertTrue(bound.isUpperBound(stringOuter, substitution));
    assertFalse(bound.isUpperBound(longOuter, substitution));
  }

  /**
   * A class whose second type parameter is bounded by a generic member class whose owner type has
   * the first type parameter as its type argument and whose own type argument is the second type
   * parameter.
   *
   * @param <U> the type parameter that is the type argument of the owner type in the bound of
   *     {@code T}
   * @param <T> the type parameter whose bound is a generic member class
   */
  @SuppressWarnings("unused")
  private static class OwnerVariableSelfArgumentBound<U, T extends Outer<U>.Inner<T>> {}

  /**
   * A class that satisfies the bound of {@link OwnerVariableSelfArgumentBound} when {@code U} is
   * String.
   */
  private static class StringOwnerSelfInner extends Outer<String>.Inner<StringOwnerSelfInner> {
    /**
     * Creates a {@code StringOwnerSelfInner}.
     *
     * @param owner the enclosing instance of the superclass
     */
    StringOwnerSelfInner(Outer<String> owner) {
      owner.super();
    }
  }

  @Test
  public void testGenericMemberClassBoundWithSiblingInOwnerType() {
    List<TypeVariable> typeParameters =
        GenericClassType.forClass(OwnerVariableSelfArgumentBound.class).getTypeParameters();
    ParameterBound bound = typeParameters.get(1).getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    ReferenceType argType = ClassOrInterfaceType.forClass(StringOwnerSelfInner.class);
    Substitution stringSubstitution =
        new Substitution(typeParameters, JavaTypes.STRING_TYPE, argType);
    assertTrue(bound.isUpperBound(argType, stringSubstitution));
    Substitution longSubstitution =
        new Substitution(typeParameters, ClassOrInterfaceType.forClass(Long.class), argType);
    assertFalse(bound.isUpperBound(argType, longSubstitution));
  }

  /**
   * A class whose type parameter is bounded by a generic member class whose owner type has the type
   * parameter as its type argument.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("unused")
  private static class SelfOwnerGenericMemberClassBound<T extends Outer<T>.Inner<Integer>> {}

  /** A class that satisfies the bound of {@link SelfOwnerGenericMemberClassBound}. */
  private static class SelfOwnerInner extends Outer<SelfOwnerInner>.Inner<Integer> {
    /**
     * Creates a {@code SelfOwnerInner}.
     *
     * @param owner the enclosing instance of the superclass
     */
    SelfOwnerInner(Outer<SelfOwnerInner> owner) {
      owner.super();
    }
  }

  /**
   * A class that does not satisfy the bound of {@link SelfOwnerGenericMemberClassBound}, because
   * the type argument of its superclass's owner type is not the class itself.
   */
  private static class StringOwnerInner extends Outer<String>.Inner<Integer> {
    /**
     * Creates a {@code StringOwnerInner}.
     *
     * @param owner the enclosing instance of the superclass
     */
    StringOwnerInner(Outer<String> owner) {
      owner.super();
    }
  }

  @Test
  public void testSelfOwnerGenericMemberClassBound() {
    TypeVariable t =
        GenericClassType.forClass(SelfOwnerGenericMemberClassBound.class)
            .getTypeParameters()
            .get(0);
    assertTrue(t.getUpperTypeBound() instanceof LazyParameterBound);
    assertFalse(t.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
    assertTrue(t.canBeInstantiatedBy(ClassOrInterfaceType.forClass(SelfOwnerInner.class)));
    assertFalse(t.canBeInstantiatedBy(ClassOrInterfaceType.forClass(StringOwnerInner.class)));
  }

  /**
   * A class whose type parameter has a self-referential bound that contains, as a type argument, a
   * non-generic member class of a generic class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("unused")
  private static class MemberClassArgument<
      T extends Map<T, GenericOuter<String>.NonGenericInner>> {}

  /**
   * A class whose type parameter has a self-referential bound that contains, as a type argument, an
   * array of a non-generic member class of a generic class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("unused")
  private static class MemberClassArrayArgument<
      T extends Map<T, GenericOuter<String>.NonGenericInner[]>> {}

  /** A field whose type is the bound of {@link MemberClassArgument}, with String for T. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private Map<String, GenericOuter<String>.NonGenericInner> memberClassArgumentOfString;

  /** A field whose type is the bound of {@link MemberClassArrayArgument}, with String for T. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private Map<String, GenericOuter<String>.NonGenericInner[]> memberClassArrayArgumentOfString;

  /**
   * A lazy bound converts a non-generic member class that occurs in a type argument, keeping its
   * owner type, also in an array component type.
   */
  @Test
  public void testNonGenericMemberClassInTypeArgument() {
    List<Class<?>> classes =
        Arrays.asList(MemberClassArgument.class, MemberClassArrayArgument.class);
    List<String> expectedFields =
        Arrays.asList("memberClassArgumentOfString", "memberClassArrayArgumentOfString");
    for (int i = 0; i < classes.size(); i++) {
      TypeVariable t = GenericClassType.forClass(classes.get(i)).getTypeParameters().get(0);
      ParameterBound bound = t.getUpperTypeBound();
      assertTrue(bound instanceof LazyParameterBound);
      ParameterBound substituted = bound.substitute(new Substitution(t, JavaTypes.STRING_TYPE));
      assertTrue(substituted instanceof ReferenceBound);
      assertNotNull(((LazyParameterBound) bound).toReferenceBound());
      // InstantiatedType.equals does not compare the enclosing types, so compare by isIdentical,
      // which detects the loss of the owner type GenericOuter<String>.
      ReferenceType expected =
          (ReferenceType) Type.forType(fieldType(ParameterBoundTest.class, expectedFields.get(i)));
      ReferenceType actual = ((ReferenceBound) substituted).getBoundType();
      assertTrue(expected + " vs. " + actual, Subtyping.isIdentical(expected, actual));
    }
  }

  /**
   * A class whose type parameter has a self-referential bound in which the type parameter occurs
   * only in the enclosing type of a non-generic member class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("unused")
  private static class OwnerOnlyRecursiveBound<T extends List<GenericOuter<T>.NonGenericInner>> {}

  /**
   * A type parameter that occurs only in the enclosing type of a member class in its own bound
   * makes the bound lazy, and a substitution reaches the enclosing type.
   */
  @Test
  public void testOwnerOnlyRecursiveBound() {
    TypeVariable t =
        GenericClassType.forClass(OwnerOnlyRecursiveBound.class).getTypeParameters().get(0);
    ParameterBound bound = t.getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    assertEquals(Collections.singletonList(t), bound.getTypeParameters());
    ParameterBound substituted = bound.substitute(new Substitution(t, JavaTypes.STRING_TYPE));
    assertTrue(substituted instanceof ReferenceBound);
    InstantiatedType listType = (InstantiatedType) ((ReferenceBound) substituted).getBoundType();
    ClassOrInterfaceType inner =
        (ClassOrInterfaceType)
            ((ReferenceArgument) listType.getTypeArguments().get(0)).getReferenceType();
    assertEquals(
        GenericClassType.forClass(GenericOuter.class).instantiate(JavaTypes.STRING_TYPE),
        inner.enclosingType);
    assertNotNull(((LazyParameterBound) bound).toReferenceBound());
  }

  /**
   * Returns the enclosing type of the second type argument of the upper bound of the type parameter
   * of {@code c}, after substituting {@code String} for that type parameter and {@code Integer} for
   * the type parameter of {@link Outer}.
   *
   * @param c a class declared in {@link Outer}, whose type parameter is bounded by a map whose
   *     second type argument is a member class
   * @return the enclosing type of the member class in the substituted bound
   */
  private static ClassOrInterfaceType substitutedOwner(Class<?> c) {
    TypeVariable v = TypeVariable.forType(c.getTypeParameters()[0]);
    TypeVariable t = TypeVariable.forType(Outer.class.getTypeParameters()[0]);
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    ParameterBound bound = v.getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    Substitution substitution =
        new Substitution(v, JavaTypes.STRING_TYPE).extend(new Substitution(t, integerType));
    ParameterBound substituted = bound.substitute(substitution);
    assertTrue(substituted instanceof ReferenceBound);
    InstantiatedType mapType = (InstantiatedType) ((ReferenceBound) substituted).getBoundType();
    ClassOrInterfaceType inner =
        (ClassOrInterfaceType)
            ((ReferenceArgument) mapType.getTypeArguments().get(1)).getReferenceType();
    assertTrue(inner.runtimeClassIs(Outer.Inner.class));
    return inner.enclosingType;
  }

  /**
   * A substitution reaches an owner type in declaration form, {@code Outer<T>}, in a lazy bound,
   * and leaves a fixed owner type, {@code Outer<String>}, unchanged.
   */
  @Test
  public void testSubstituteOwnerTypeInLazyBound() {
    GenericClassType outer = GenericClassType.forClass(Outer.class);
    assertEquals(
        outer.instantiate(ReferenceType.forClass(Integer.class)),
        substitutedOwner(Outer.DeclarationOwnerBound.class));
    assertEquals(
        outer.instantiate(JavaTypes.STRING_TYPE), substitutedOwner(Outer.FixedOwnerBound.class));
  }

  /**
   * An unbounded type variable is not an instantiation of a type variable whose bound is a
   * non-generic member class of a parameterized type. Comparing their upper bounds does not throw
   * an exception.
   */
  @Test
  public void testUnboundedVariableIsNotInstantiationOfMemberClassBoundedVariable() {
    TypeVariable unbounded = TypeVariable.forType(ArraysOfVariable.class.getTypeParameters()[0]);
    TypeVariable memberBounded =
        TypeVariable.forType(SelfOwnerMemberBound.class.getTypeParameters()[0]);
    assertTrue(memberBounded.getUpperTypeBound() instanceof LazyParameterBound);
    assertFalse(unbounded.isInstantiationOf(memberBounded));
  }

  /**
   * A class in which a wildcard lower bound in the bound of {@code V} is a type variable whose
   * bound contains another type variable.
   *
   * @param <K> the type parameter that occurs in the bound of {@code U}
   * @param <U> the type parameter that is the wildcard lower bound
   * @param <V> the type parameter whose bound contains the wildcard
   */
  @SuppressWarnings("unused")
  private static class WildcardLower<K, U extends Map<K, List<U>>, V extends List<? super U>> {}

  /** A substitution is applied to the bounds of an unmapped wildcard lower bound. */
  @Test
  public void testSubstitutionAppliedToWildcardLowerBoundVariable() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(WildcardLower.class).getTypeParameters();
    TypeVariable k = parameters.get(0);
    ParameterBound bound = parameters.get(2).getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    ParameterBound substituted = bound.substitute(new Substitution(k, JavaTypes.STRING_TYPE));
    assertWildcardLowerBoundSubstituted(substituted, parameters);
  }

  /**
   * Asserts that {@code substituted} is {@code List<? super U>}, the upper bound of {@code V} in
   * {@link WildcardLower}, with {@code K := String} applied to the bound of {@code U}: that is, the
   * bound of {@code U} is {@code Map<String, List<U>>}.
   *
   * @param substituted the upper bound of {@code V}, with {@code K := String} applied
   * @param parameters the type parameters {@code K}, {@code U}, and {@code V} of {@link
   *     WildcardLower}
   */
  private static void assertWildcardLowerBoundSubstituted(
      ParameterBound substituted, List<TypeVariable> parameters) {
    assertTrue(substituted instanceof ReferenceBound);
    InstantiatedType listType = (InstantiatedType) ((ReferenceBound) substituted).getBoundType();
    WildcardType wildcard =
        ((WildcardArgument) listType.getTypeArguments().get(0)).getWildcardType();
    // The wildcard is still `? super U`, not `? extends U`.
    assertFalse(wildcard.hasUpperBound());
    TypeVariable lowerBoundVariable =
        (TypeVariable) ((ReferenceBound) wildcard.getTypeBound()).getBoundType();
    assertEquals(parameters.get(1), lowerBoundVariable);
    ParameterBound uBound = lowerBoundVariable.getUpperTypeBound();
    // The bound of U is Map<String, List<U>>:  String replaces K, and List<U> is unchanged.
    assertTrue(uBound.toString(), uBound instanceof ReferenceBound);
    InstantiatedType mapType = (InstantiatedType) ((ReferenceBound) uBound).getBoundType();
    assertTrue(mapType.toString(), mapType.runtimeClassIs(Map.class));
    List<TypeArgument> mapArguments = mapType.getTypeArguments();
    assertEquals(
        JavaTypes.STRING_TYPE, ((ReferenceArgument) mapArguments.get(0)).getReferenceType());
    InstantiatedType listOfU =
        (InstantiatedType) ((ReferenceArgument) mapArguments.get(1)).getReferenceType();
    assertTrue(listOfU.toString(), listOfU.runtimeClassIs(List.class));
    // The type argument of the list is still U, not another type variable such as K.
    assertEquals(
        listOfU.toString(),
        parameters.get(1),
        ((ReferenceArgument) listOfU.getTypeArguments().get(0)).getReferenceType());
  }

  /**
   * A non-generic member class of a generic class, as a lazy bound, has the null type as a lower
   * bound.
   */
  @Test
  public void testNullLowerBoundOfNonGenericMemberClassBound() {
    TypeVariable t =
        GenericClassType.forClass(NonGenericMemberClassBound.class).getTypeParameters().get(0);
    ParameterBound eagerBound = t.getUpperTypeBound();
    assertTrue(nullBound.isLowerBound(eagerBound, Substitution.EMPTY));
    assertFalse(stringBound.isLowerBound(eagerBound, Substitution.EMPTY));
    // ParameterBound.forType makes an eager bound for this class, which mentions no type variable.
    ParameterBound bound =
        new LazyParameterBound(
            NonGenericMemberClassBound.class.getTypeParameters()[0].getBounds()[0]);
    assertTrue(nullBound.isLowerBound(bound, Substitution.EMPTY));
    assertFalse(stringBound.isLowerBound(bound, Substitution.EMPTY));
  }

  /**
   * A class whose second type parameter is bounded by the first.
   *
   * @param <T> the first type parameter
   * @param <U> the second type parameter, bounded by {@code T}
   */
  @SuppressWarnings("unused")
  private static class SecondBoundedByFirst<T, U extends T> {}

  /**
   * An array of the null type, or of a type variable bounded by {@code T}, is a lower bound of an
   * array of {@code T}.
   */
  @Test
  public void testNullArrayLowerBoundOfLazyArrayBound() {
    ParameterBound lazyArrayBound =
        new LazyReferenceBound(ArrayType.ofComponentType(arrayHolderVariable));
    ParameterBound nullArrayBound =
        new EagerReferenceBound(ArrayType.ofComponentType(JavaTypes.NULL_TYPE));
    ParameterBound stringArrayBound =
        new EagerReferenceBound(ArrayType.ofComponentType(JavaTypes.STRING_TYPE));
    assertTrue(nullArrayBound.isLowerBound(lazyArrayBound, Substitution.EMPTY));
    assertFalse(stringArrayBound.isLowerBound(lazyArrayBound, Substitution.EMPTY));
    // NullType[][] is not a subtype of T[] for every T, because NullType[] is not a subtype of T
    // if T is String.
    ParameterBound nullArray2Bound =
        new EagerReferenceBound(
            ArrayType.ofComponentType(ArrayType.ofComponentType(JavaTypes.NULL_TYPE)));
    assertFalse(nullArray2Bound.isLowerBound(lazyArrayBound, Substitution.EMPTY));

    // U[] is a subtype of T[] for <T, U extends T>.
    List<TypeVariable> parameters =
        GenericClassType.forClass(SecondBoundedByFirst.class).getTypeParameters();
    ParameterBound lazyTArrayBound =
        new LazyReferenceBound(ArrayType.ofComponentType(parameters.get(0)));
    ParameterBound uArrayBound =
        new EagerReferenceBound(ArrayType.ofComponentType(parameters.get(1)));
    assertTrue(uArrayBound.isLowerBound(lazyTArrayBound, Substitution.EMPTY));
    assertFalse(stringArrayBound.isLowerBound(lazyTArrayBound, Substitution.EMPTY));
    assertFalse(
        new EagerReferenceBound(ArrayType.ofComponentType(parameters.get(0)))
            .isLowerBound(lazyArrayBound, Substitution.EMPTY));
  }

  /** A type variable bounded by {@code T} is a lower bound of {@code T}; other types are not. */
  @Test
  public void testBoundedVariableLowerBoundOfLazyVariableBound() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(SecondBoundedByFirst.class).getTypeParameters();
    ParameterBound lazyTBound = new LazyReferenceBound(parameters.get(0));
    ParameterBound lazyUBound = new LazyReferenceBound(parameters.get(1));
    assertTrue(lazyUBound.isLowerBound(lazyTBound, Substitution.EMPTY));
    assertTrue(lazyTBound.isLowerBound(lazyTBound, Substitution.EMPTY));
    // T is not a subtype of U.
    assertFalse(lazyTBound.isLowerBound(lazyUBound, Substitution.EMPTY));
    // A type variable bounded by Object is not a subtype of T.
    Substitution empty = Substitution.EMPTY;
    assertFalse(new EagerReferenceBound(arrayHolderVariable).isLowerBound(lazyTBound, empty));
    assertFalse(new EagerReferenceBound(JavaTypes.STRING_TYPE).isLowerBound(lazyTBound, empty));
  }

  /**
   * {@code ArrayList<T>} is a lower bound of {@code List<T>} for every {@code T}, but {@code
   * List<String>} and {@code ArrayList<String>} are not.
   */
  @Test
  public void testDeclaredSubtypeLowerBoundOfLazyClassBound() {
    Substitution empty = Substitution.EMPTY;
    GenericClassType listType = GenericClassType.forClass(List.class);
    GenericClassType arrayListType = GenericClassType.forClass(ArrayList.class);
    ParameterBound lazyListBound =
        new LazyReferenceBound(listType.instantiate(arrayHolderVariable));
    assertTrue(
        new EagerReferenceBound(arrayListType.instantiate(arrayHolderVariable))
            .isLowerBound(lazyListBound, empty));
    assertTrue(
        new LazyReferenceBound(arrayListType.instantiate(arrayHolderVariable))
            .isLowerBound(lazyListBound, empty));
    assertFalse(
        new EagerReferenceBound(listType.instantiate(JavaTypes.STRING_TYPE))
            .isLowerBound(lazyListBound, empty));
    assertFalse(
        new EagerReferenceBound(arrayListType.instantiate(JavaTypes.STRING_TYPE))
            .isLowerBound(lazyListBound, empty));
    // List<T> is not a subtype of ArrayList<T>.
    assertFalse(
        lazyListBound.isLowerBound(
            new LazyReferenceBound(arrayListType.instantiate(arrayHolderVariable)), empty));

    // List<String> is not a subtype of the generic form List<E> for every E.
    ParameterBound lazyGenericListBound = new LazyReferenceBound(listType);
    assertFalse(
        new EagerReferenceBound(listType.instantiate(JavaTypes.STRING_TYPE))
            .isLowerBound(lazyGenericListBound, empty));
    assertTrue(lazyGenericListBound.isLowerBound(lazyGenericListBound, empty));
    // ArrayList<E> is a subtype of the generic form List<E> for every E, where E is the type
    // parameter of List, but ArrayList<String> is not, nor is the generic form of ArrayList, whose
    // type parameter is a different type variable.
    TypeVariable listParameter = listType.getTypeParameters().get(0);
    assertTrue(
        new EagerReferenceBound(arrayListType.instantiate(listParameter))
            .isLowerBound(lazyGenericListBound, empty));
    assertTrue(
        new LazyReferenceBound(arrayListType.instantiate(listParameter))
            .isLowerBound(lazyGenericListBound, empty));
    assertFalse(
        new EagerReferenceBound(arrayListType.instantiate(JavaTypes.STRING_TYPE))
            .isLowerBound(lazyGenericListBound, empty));
    assertFalse(new LazyReferenceBound(arrayListType).isLowerBound(lazyGenericListBound, empty));

    // An intersection is a lower bound if one of its components is:  ArrayList<T> & Serializable is
    // a subtype of List<T>, but List<String> & Serializable is not.
    ParameterBound serializableBound =
        new EagerReferenceBound(ClassOrInterfaceType.forClass(Serializable.class));
    ParameterBound arrayListIntersection =
        new IntersectionTypeBound(
            Arrays.asList(
                new LazyReferenceBound(arrayListType.instantiate(arrayHolderVariable)),
                serializableBound));
    assertTrue(arrayListIntersection.isLowerBound(lazyListBound, empty));
    ParameterBound stringListIntersection =
        new IntersectionTypeBound(
            Arrays.asList(
                new EagerReferenceBound(listType.instantiate(JavaTypes.STRING_TYPE)),
                serializableBound));
    assertFalse(stringListIntersection.isLowerBound(lazyListBound, empty));
  }

  /** An array of a subtype of a type with a type variable is a lower bound of an array of it. */
  @Test
  public void testSubtypeArrayLowerBoundOfLazyArrayBound() {
    GenericClassType listType = GenericClassType.forClass(List.class);
    ParameterBound listArrayBound =
        new LazyReferenceBound(
            ArrayType.ofComponentType(listType.instantiate(arrayHolderVariable)));
    ParameterBound arrayListArrayBound =
        new EagerReferenceBound(
            ArrayType.ofComponentType(
                GenericClassType.forClass(ArrayList.class).instantiate(arrayHolderVariable)));
    ParameterBound listOfStringArrayBound =
        new EagerReferenceBound(
            ArrayType.ofComponentType(listType.instantiate(JavaTypes.STRING_TYPE)));
    assertTrue(arrayListArrayBound.isLowerBound(listArrayBound, Substitution.EMPTY));
    // List<String>[] is not a subtype of List<T>[] for every T.
    assertFalse(listOfStringArrayBound.isLowerBound(listArrayBound, Substitution.EMPTY));
  }

  /**
   * {@code List<String>[]} is not a lower bound of {@code List<E>[]}, where {@code E} is the type
   * parameter of {@code List}, because {@code List<String>} is not a subtype of {@code List<E>} for
   * every {@code E}. {@code List<E>[]} and {@code ArrayList<E>[]} are.
   */
  @Test
  public void testArrayOfGenericFormLowerBound() {
    Substitution empty = Substitution.EMPTY;
    GenericClassType listType = GenericClassType.forClass(List.class);
    GenericClassType arrayListType = GenericClassType.forClass(ArrayList.class);
    TypeVariable listParameter = listType.getTypeParameters().get(0);
    ParameterBound lazyGenericListArrayBound =
        new LazyReferenceBound(ArrayType.ofComponentType(listType));
    assertTrue(lazyGenericListArrayBound.isLowerBound(lazyGenericListArrayBound, empty));
    assertTrue(
        new LazyReferenceBound(ArrayType.ofComponentType(arrayListType.instantiate(listParameter)))
            .isLowerBound(lazyGenericListArrayBound, empty));
    assertFalse(
        new EagerReferenceBound(
                ArrayType.ofComponentType(listType.instantiate(JavaTypes.STRING_TYPE)))
            .isLowerBound(lazyGenericListArrayBound, empty));
  }

  /**
   * A class whose second type parameter has an intersection bound, one of whose members is a lazy
   * bound because it mentions a recursively bounded type variable.
   *
   * @param <X> a recursively bounded type parameter
   * @param <Y> a type parameter bounded by {@code ArrayList<X> & Serializable}
   */
  @SuppressWarnings("unused")
  private static class LazyIntersectionMemberBound<
      X extends Comparable<X>, Y extends ArrayList<X> & Serializable> {}

  /**
   * An intersection bound is a lower bound of {@code List<X>} if one of its members is, even if
   * that member is a {@link LazyParameterBound}, such as {@code ArrayList<X>} in {@code
   * ArrayList<X> & Serializable}, which an empty substitution does not change.
   */
  @Test
  public void testLazyIntersectionMemberLowerBound() {
    java.lang.reflect.TypeVariable<?>[] parameters =
        LazyIntersectionMemberBound.class.getTypeParameters();
    TypeVariable x = TypeVariable.forType(parameters[0]);
    ParameterBound yBound = TypeVariable.forType(parameters[1]).getUpperTypeBound();
    assertTrue(yBound instanceof IntersectionTypeBound);
    assertTrue(yBound.getMembers().get(0) instanceof LazyParameterBound);
    ParameterBound lazyListBound =
        new LazyReferenceBound(GenericClassType.forClass(List.class).instantiate(x));
    assertTrue(yBound.isLowerBound(lazyListBound, Substitution.EMPTY));
    // Neither ArrayList<X> nor Serializable is a subtype of Map<X, X>.
    ParameterBound lazyMapBound =
        new LazyReferenceBound(GenericClassType.forClass(Map.class).instantiate(x, x));
    assertFalse(yBound.isLowerBound(lazyMapBound, Substitution.EMPTY));
  }

  /**
   * A generic class with member classes that have no type parameters of their own.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("unused")
  private static class OwnerOnlyGenericForm<T> {
    /** A member class. */
    class Base {}

    /** A member class whose superclass is {@link Base}. */
    class Sub extends Base {}

    /**
     * A member class whose type parameter has an intersection bound.
     *
     * @param <U> a type parameter bounded by {@code Base & Serializable}
     */
    class Box<U extends Base & Serializable> {}

    /** A field whose type argument's capture has a nested intersection as its upper bound. */
    Box<? extends Cloneable> cloneableBox;
  }

  /**
   * {@code O<T>.Sub} is a lower bound of {@code O<T>.Base} for every {@code T}, but {@code
   * O<String>.Sub} and {@code O<String>.Base} are not.
   */
  @Test
  public void testOwnerOnlyGenericFormLowerBound() {
    Substitution empty = Substitution.EMPTY;
    TypeVariable t =
        GenericClassType.forClass(OwnerOnlyGenericForm.class).getTypeParameters().get(0);
    Substitution tIsString = new Substitution(t, JavaTypes.STRING_TYPE);
    ClassOrInterfaceType base = ClassOrInterfaceType.forClass(OwnerOnlyGenericForm.Base.class);
    ClassOrInterfaceType sub = ClassOrInterfaceType.forClass(OwnerOnlyGenericForm.Sub.class);
    assertTrue(base.isGenericForm());
    ParameterBound lazyBaseBound = new LazyReferenceBound(base);
    assertTrue(lazyBaseBound.isLowerBound(lazyBaseBound, empty));
    assertTrue(new LazyReferenceBound(sub).isLowerBound(lazyBaseBound, empty));
    assertFalse(
        new EagerReferenceBound(sub.substitute(tIsString)).isLowerBound(lazyBaseBound, empty));
    assertFalse(
        new EagerReferenceBound(base.substitute(tIsString)).isLowerBound(lazyBaseBound, empty));
    // O<T>.Base is not a subtype of O<T>.Sub.
    assertFalse(lazyBaseBound.isLowerBound(new LazyReferenceBound(sub), empty));
  }

  /**
   * A class whose type parameter occurs in its bound only in an owner type.
   *
   * @param <T> a type parameter bounded by {@code Outer<T>.Inner<String>}
   */
  @SuppressWarnings("unused")
  private static class OwnerRecursiveBound<T extends Outer<T>.Inner<String>> {}

  /**
   * A class whose second type parameter has a bound with a fixed owner type, and with a type
   * argument whose bound is recursive.
   *
   * @param <V> a recursively bounded type parameter
   * @param <T> a type parameter bounded by {@code Outer<String>.Inner<V>}
   */
  @SuppressWarnings("unused")
  private static class FixedOwnerBound<V extends Comparable<V>, T extends Outer<String>.Inner<V>> {}

  /**
   * A class whose second type parameter is bounded by a non-generic member class whose owner type
   * mentions the first.
   *
   * @param <X> a type parameter
   * @param <T> a type parameter bounded by {@code GenericOuter<X>.NonGenericInner}
   */
  @SuppressWarnings("unused")
  private static class OwnerVariableMemberBound<X, T extends GenericOuter<X>.NonGenericInner> {}

  /** A field whose type is a member class whose owner type is {@code Outer<String>}. */
  @SuppressWarnings("unused")
  private static Outer<String>.Inner<String> innerOfStringOuter;

  /** A field whose type is a member class whose owner type is {@code Outer<Integer>}. */
  @SuppressWarnings("unused")
  private static Outer<Integer>.Inner<String> innerOfIntegerOuter;

  /** A field whose type is a non-generic member class of {@code GenericOuter<String>}. */
  @SuppressWarnings("unused")
  private static GenericOuter<String>.NonGenericInner nonGenericInnerOfStringOuter;

  /** A field whose type is a list of a non-generic member class of a parameterized type. */
  @SuppressWarnings("unused")
  private static List<GenericOuter<String>.NonGenericInner> listOfNonGenericInner;

  /** A field whose type is a list of a wildcard bounded by a non-generic member class. */
  @SuppressWarnings("unused")
  private static List<? extends GenericOuter<String>.NonGenericInner> listOfWildcardNonGenericInner;

  @Test
  public void testBoundWithVariableInOwnerType() {
    // Creating the type parameter does not recurse forever through the owner type of its bound.
    TypeVariable t =
        GenericClassType.forClass(OwnerRecursiveBound.class).getTypeParameters().get(0);
    ParameterBound bound = t.getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    Substitution stringSubstitution = new Substitution(t, JavaTypes.STRING_TYPE);
    Type stringOuter = Type.forType(fieldType(ParameterBoundTest.class, "innerOfStringOuter"));
    Type integerOuter = Type.forType(fieldType(ParameterBoundTest.class, "innerOfIntegerOuter"));
    assertTrue(bound.isUpperBound(stringOuter, stringSubstitution));
    assertFalse(bound.isUpperBound(integerOuter, stringSubstitution));
  }

  @Test
  public void testLazyBoundKeepsFixedOwnerType() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(FixedOwnerBound.class).getTypeParameters();
    TypeVariable v = parameters.get(0);
    ParameterBound bound = parameters.get(1).getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    Substitution stringSubstitution = new Substitution(v, JavaTypes.STRING_TYPE);
    Type stringOuter = Type.forType(fieldType(ParameterBoundTest.class, "innerOfStringOuter"));
    Type integerOuter = Type.forType(fieldType(ParameterBoundTest.class, "innerOfIntegerOuter"));
    assertTrue(bound.isUpperBound(stringOuter, stringSubstitution));
    // The bound is Outer<String>.Inner<String>, not Inner<String> with any owner type.
    assertFalse(bound.isUpperBound(integerOuter, stringSubstitution));
  }

  /**
   * A generic member class of this class, which is not generic.
   *
   * @param <U> a type parameter
   */
  @SuppressWarnings("unused")
  private class GenericMember<U> {}

  /**
   * A class whose type parameter occurs in its own bound, as a type argument of a member class of a
   * class that is not generic.
   *
   * @param <T> a type parameter bounded by {@code Comparable<ParameterBoundTest.GenericMember<T>>}
   */
  @SuppressWarnings("unused")
  private static class ClassOwnerBound<T extends Comparable<ParameterBoundTest.GenericMember<T>>> {}

  /** A field whose type has a type argument that is a member class of a non-generic class. */
  @SuppressWarnings("unused")
  private static Comparable<ParameterBoundTest.GenericMember<String>> comparableOfMember;

  @Test
  public void testLazyBoundKeepsClassOwnerType() {
    TypeVariable t = GenericClassType.forClass(ClassOwnerBound.class).getTypeParameters().get(0);
    ParameterBound bound = t.getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    ParameterBound substituted = bound.substitute(new Substitution(t, JavaTypes.STRING_TYPE));
    ClassOrInterfaceType actual =
        firstTypeArgument((ClassOrInterfaceType) ((ReferenceBound) substituted).getBoundType());
    ClassOrInterfaceType expected =
        firstTypeArgument(
            (ClassOrInterfaceType)
                ReferenceType.forType(fieldType(ParameterBoundTest.class, "comparableOfMember")));
    // The substitution keeps the owner type, ParameterBoundTest, as the conversion from reflection
    // does.
    assertTrue(expected.isMemberClass());
    assertTrue(actual.isMemberClass());
    assertEquals(expected.getUnqualifiedBinaryName(), actual.getUnqualifiedBinaryName());
    assertEquals(expected, actual);
  }

  /**
   * Returns the first type argument of {@code type}, which is a class or interface type.
   *
   * @param type a parameterized type whose first type argument is a class or interface type
   * @return the first type argument of {@code type}
   */
  private static ClassOrInterfaceType firstTypeArgument(ClassOrInterfaceType type) {
    return (ClassOrInterfaceType)
        ((ReferenceArgument) type.getTypeArguments().get(0)).getReferenceType();
  }

  @Test
  public void testNonGenericMemberClassBoundWithVariableInOwnerType() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(OwnerVariableMemberBound.class).getTypeParameters();
    TypeVariable x = parameters.get(0);
    ParameterBound bound = parameters.get(1).getUpperTypeBound();
    Type stringOuter =
        Type.forType(fieldType(ParameterBoundTest.class, "nonGenericInnerOfStringOuter"));
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    assertTrue(bound.isUpperBound(stringOuter, new Substitution(x, JavaTypes.STRING_TYPE)));
    assertFalse(bound.isUpperBound(stringOuter, new Substitution(x, integerType)));
  }

  /**
   * A class whose third type parameter is bounded by a non-generic member class whose owner type
   * mentions the second, which is bounded by the first.
   *
   * @param <L> the upper bound of {@code K}
   * @param <K> a type parameter bounded by {@code L}
   * @param <V> a type parameter bounded by {@code GenericOuter<K>.NonGenericInner}
   */
  @SuppressWarnings("unused")
  private static class OwnerSiblingBound<
      L, K extends L, V extends GenericOuter<K>.NonGenericInner> {}

  @Test
  public void testNonGenericMemberClassBoundWithBoundedVariableInOwnerType() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(OwnerSiblingBound.class).getTypeParameters();
    TypeVariable l = parameters.get(0);
    ParameterBound bound = parameters.get(2).getUpperTypeBound();
    Substitution lIsString = new Substitution(l, JavaTypes.STRING_TYPE);
    Type stringOuter =
        Type.forType(fieldType(ParameterBoundTest.class, "nonGenericInnerOfStringOuter"));
    Type integerOuter = Type.forType(fieldType(ParameterBoundTest.class, "integerOwnerInner"));
    assertTrue(bound.isUpperBound(stringOuter, lIsString));
    // K would have to be Integer, which is not within its bound L, which is String.
    assertFalse(bound.isUpperBound(integerOuter, lIsString));
  }

  /**
   * A generic class with two type parameters and two non-generic member classes.
   *
   * @param <A> a type parameter
   * @param <B> a type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class TwoParameterOuter<A, B> {
    /** A non-generic member class. */
    class Inner {}

    /** A non-generic member class of a generic class. */
    class Plain {}
  }

  /**
   * A class whose third type parameter is bounded by a non-generic member class whose owner type
   * mentions the first two, the second of which is bounded by the first.
   *
   * @param <L> the upper bound of {@code K}
   * @param <K> a type parameter bounded by {@code L}
   * @param <V> a type parameter bounded by {@code TwoParameterOuter<L, K>.Inner}
   */
  @SuppressWarnings("unused")
  private static class TwoOwnerArgumentsBound<
      L, K extends L, V extends TwoParameterOuter<L, K>.Inner> {}

  /** A field of type {@code TwoParameterOuter<String, Integer>.Inner}. */
  @SuppressWarnings("unused")
  private static TwoParameterOuter<String, Integer>.Inner stringIntegerInner;

  /** A field of type {@code TwoParameterOuter<String, String>.Inner}. */
  @SuppressWarnings("unused")
  private static TwoParameterOuter<String, String>.Inner stringStringInner;

  /**
   * A type variable that the substitution maps to itself stands for an unknown type, which the
   * owner type of the argument chooses: {@code TwoParameterOuter<String, Integer>.Inner} chooses
   * {@code String} for {@code L}, so {@code Integer} is not within the bound of {@code K}.
   */
  @Test
  public void testOwnerBindingOfSelfMappedVariable() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(TwoOwnerArgumentsBound.class).getTypeParameters();
    TypeVariable l = parameters.get(0);
    ParameterBound bound = parameters.get(2).getUpperTypeBound();
    Type stringIntegerOuter =
        Type.forType(fieldType(ParameterBoundTest.class, "stringIntegerInner"));
    Type stringStringOuter = Type.forType(fieldType(ParameterBoundTest.class, "stringStringInner"));
    for (Substitution substitution : Arrays.asList(Substitution.EMPTY, new Substitution(l, l))) {
      assertTrue(bound.isUpperBound(stringStringOuter, substitution));
      assertFalse(bound.isUpperBound(stringIntegerOuter, substitution));
    }
  }

  /**
   * A class with fields whose types are a non-generic member class whose owner type has a type
   * variable as its type argument.
   *
   * @param <N> a type parameter bounded by {@code Number}
   * @param <C> a type parameter bounded by {@code CharSequence}
   */
  @SuppressWarnings("unused")
  private static class VariableOwnerInners<N extends Number, C extends CharSequence> {
    /** A member class whose owner type is instantiated by a type variable bounded by Number. */
    GenericOuter<N>.NonGenericInner numberVariableOwnerInner;

    /** A member class whose owner type's argument is a type variable bounded by CharSequence. */
    GenericOuter<C>.NonGenericInner charSequenceVariableOwnerInner;
  }

  @Test
  public void testNonGenericMemberClassBoundWithVariableOwnerArgument() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(OwnerSiblingBound.class).getTypeParameters();
    TypeVariable l = parameters.get(0);
    ParameterBound bound = parameters.get(2).getUpperTypeBound();
    Substitution lIsCharSequence = new Substitution(l, ReferenceType.forClass(CharSequence.class));
    Type charSequenceVariableOuter =
        Type.forType(fieldType(VariableOwnerInners.class, "charSequenceVariableOwnerInner"));
    Type numberVariableOuter =
        Type.forType(fieldType(VariableOwnerInners.class, "numberVariableOwnerInner"));
    assertTrue(bound.isUpperBound(charSequenceVariableOuter, lIsCharSequence));
    // K would have to be N, which extends Number, so it is not within its bound L, which is
    // CharSequence.
    assertFalse(bound.isUpperBound(numberVariableOuter, lIsCharSequence));
  }

  @Test
  public void testCompareWithFixedOwnerMemberClassBound() {
    // The bound is eager, because its owner type has no type variable.
    ParameterBound memberBound =
        ParameterBound.forType(
            Collections.emptySet(),
            fieldType(ParameterBoundTest.class, "nonGenericInnerOfStringOuter"));
    assertTrue(memberBound instanceof EagerReferenceBound);
    ReferenceType stringOuter =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "nonGenericInnerOfStringOuter"));
    ReferenceType integerOuter =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "integerOwnerInner"));
    ReferenceBound objectBound = new EagerReferenceBound(JavaTypes.OBJECT_TYPE);
    ReferenceBound stringOuterBound = new EagerReferenceBound(stringOuter);
    ReferenceBound integerOuterBound = new EagerReferenceBound(integerOuter);
    Substitution empty = Substitution.EMPTY;

    assertTrue(objectBound.isUpperBound(memberBound, empty));
    assertTrue(stringOuterBound.isUpperBound(memberBound, empty));
    assertFalse(integerOuterBound.isUpperBound(memberBound, empty));

    assertFalse(objectBound.isLowerBound(memberBound, empty));
    assertTrue(stringOuterBound.isLowerBound(memberBound, empty));
    assertFalse(integerOuterBound.isLowerBound(memberBound, empty));
  }

  @Test
  public void testCompareWithVariableOwnerMemberClassBound() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(OwnerVariableMemberBound.class).getTypeParameters();
    TypeVariable x = parameters.get(0);
    // The type variable X in the owner type does not require a lazy bound, so
    // ParameterBound.forType creates an eager bound.  Compare with both it and the lazy bound.
    ParameterBound eagerBound = parameters.get(1).getUpperTypeBound();
    assertTrue(eagerBound instanceof EagerReferenceBound);
    java.lang.reflect.Type declaredBound =
        OwnerVariableMemberBound.class.getTypeParameters()[1].getBounds()[0];
    ParameterBound lazyBound = new LazyParameterBound(declaredBound);
    ReferenceBound stringOuterBound =
        new EagerReferenceBound(
            ReferenceType.forType(
                fieldType(ParameterBoundTest.class, "nonGenericInnerOfStringOuter")));
    Substitution stringSubstitution = new Substitution(x, JavaTypes.STRING_TYPE);
    Substitution integerSubstitution = new Substitution(x, ReferenceType.forClass(Integer.class));

    for (ParameterBound memberBound : Arrays.asList(eagerBound, lazyBound)) {
      // The substitution is applied to the receiver, memberBound, so its owner type is
      // instantiated.
      assertTrue(memberBound.isUpperBound(stringOuterBound, stringSubstitution));
      assertFalse(memberBound.isUpperBound(stringOuterBound, integerSubstitution));
      assertTrue(memberBound.isLowerBound(stringOuterBound, stringSubstitution));
      assertFalse(memberBound.isLowerBound(stringOuterBound, integerSubstitution));

      // The substitution is not applied to memberBound when it is the argument, so X stands for
      // itself and the owner type GenericOuter<X> differs from GenericOuter<String>.
      assertFalse(stringOuterBound.isUpperBound(memberBound, stringSubstitution));
      assertFalse(stringOuterBound.isUpperBound(memberBound, integerSubstitution));
      // The substitution applies to the possible lower bound but not to memberBound, so
      // GenericOuter<String>.NonGenericInner is compared with GenericOuter<X>.NonGenericInner, for
      // X standing for itself.
      assertFalse(stringOuterBound.isLowerBound(memberBound, stringSubstitution));
      assertFalse(stringOuterBound.isLowerBound(memberBound, integerSubstitution));
    }
  }

  @Test
  public void testWildcardBoundedByNonGenericMemberClass() {
    InstantiatedType list =
        (InstantiatedType)
            Type.forType(fieldType(ParameterBoundTest.class, "listOfNonGenericInner"));
    InstantiatedType wildcardList =
        (InstantiatedType)
            Type.forType(fieldType(ParameterBoundTest.class, "listOfWildcardNonGenericInner"));
    assertTrue(list.isSubtypeOfOrEqualTo(wildcardList));
  }

  /**
   * A class whose second type parameter has a bound that contains an array of the first.
   *
   * @param <U> the type parameter whose array occurs in the bound of {@code T}
   * @param <T> the type parameter whose bound contains an array of {@code U}
   */
  @SuppressWarnings("unused")
  private static class ArrayOfOtherVariableBound<U, T extends List<U[]>> {}

  @Test
  public void testBoundWithArrayOfOtherVariable() {
    TypeVariable t =
        GenericClassType.forClass(ArrayOfOtherVariableBound.class).getTypeParameters().get(1);
    assertFalse(t.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
  }

  /**
   * A class whose third type parameter has a bound that mentions the second, whose bound contains
   * an array of the first.
   *
   * @param <V> the type parameter whose array occurs in the bound of {@code U}
   * @param <U> the type parameter whose bound contains an array of {@code V}
   * @param <T> the type parameter whose bound mentions {@code U}
   */
  @SuppressWarnings("unused")
  private static class BoundMentioningArrayBound<V, U extends List<V[]>, T extends Collection<U>> {}

  @Test
  public void testBoundMentioningVariableWithArrayBound() {
    TypeVariable t =
        GenericClassType.forClass(BoundMentioningArrayBound.class).getTypeParameters().get(2);
    assertFalse(t.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
  }

  /**
   * A class whose fields have the same type: a list of a wildcard bounded by a parameterized type
   * that contains an array of the type parameter.
   *
   * @param <U> the type parameter, whose recursive bound makes the wildcard bounds lazy
   */
  @SuppressWarnings("unused")
  private static class WildcardWithArrayOfVariable<U extends Comparable<U>> {
    /** A field whose type is a list of a wildcard bounded by a list of arrays of {@code U}. */
    List<? extends List<U[]>> first;

    /** A field whose type is the same as that of {@link #first}. */
    List<? extends List<U[]>> second;

    /** A field whose wildcard bound is a subtype of that of {@link #first}. */
    List<? extends ArrayList<U[]>> arrayList;
  }

  @Test
  public void testWildcardBoundWithArrayOfVariable() {
    Type firstType = Type.forType(fieldType(WildcardWithArrayOfVariable.class, "first"));
    Type secondType = Type.forType(fieldType(WildcardWithArrayOfVariable.class, "second"));
    assertTrue(firstType.isSubtypeOfOrEqualTo(secondType));
    // The wildcards differ, so the comparison resolves their bounds.
    Type arrayListType = Type.forType(fieldType(WildcardWithArrayOfVariable.class, "arrayList"));
    // The comparison converts the lazy wildcard bounds to reference bounds.
    for (Type type : Arrays.asList(firstType, arrayListType)) {
      ParameterBound bound =
          ((WildcardArgument) ((InstantiatedType) type).getTypeArguments().get(0)).getTypeBound();
      assertTrue(bound.toString(), bound instanceof LazyParameterBound);
    }
    assertTrue(arrayListType.isSubtypeOfOrEqualTo(firstType));
    assertFalse(firstType.isSubtypeOfOrEqualTo(arrayListType));
  }

  /**
   * A type parameter whose bound has a wildcard bounded by an array of a parameterized type in
   * which no type variable occurs.
   *
   * @param <T> the type parameter
   */
  static class WildcardConcreteGenericArrayBound<T extends List<? extends List<String>[]>> {}

  /** A class that satisfies the bound of {@link WildcardConcreteGenericArrayBound}. */
  @SuppressWarnings("serial")
  static class ConcreteGenericArrayList extends ArrayList<List<String>[]> {}

  @Test
  public void testWildcardConcreteGenericArrayBound() {
    TypeVariable t =
        GenericClassType.forClass(WildcardConcreteGenericArrayBound.class)
            .getTypeParameters()
            .get(0);
    assertTrue(
        t.canBeInstantiatedBy(ClassOrInterfaceType.forClass(ConcreteGenericArrayList.class)));
  }

  /**
   * A class whose last type parameter is bounded by a member class whose owner type has {@code X}
   * as both type arguments.
   *
   * @param <S> a type parameter
   * @param <X> a type parameter that occurs twice in the bound of {@code T}
   * @param <T> a type parameter bounded by {@code TwoParameterOuter<X, X>.Plain}
   */
  @SuppressWarnings("unused")
  private static class RepeatedOwnerVariable<S, X, T extends TwoParameterOuter<X, X>.Plain> {}

  /** A member class whose owner type has different type arguments. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private TwoParameterOuter<String, Integer>.Plain mixedPlain;

  /** A member class whose owner type has equal type arguments. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private TwoParameterOuter<String, String>.Plain sameArgumentsPlain;

  /**
   * A type variable that occurs twice in the owner type of a member-class bound has a single type:
   * {@code TwoParameterOuter<String, Integer>.Plain} is not within the bound {@code
   * TwoParameterOuter<X, X>.Plain}, though each of its type arguments alone could be {@code X}.
   */
  @Test
  public void testRepeatedOwnerVariableHasOneType() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(RepeatedOwnerVariable.class).getTypeParameters();
    ReferenceType boundType =
        ReferenceType.forType(RepeatedOwnerVariable.class.getTypeParameters()[2].getBounds()[0]);
    ParameterBound bound = new EagerReferenceBound(boundType);
    // S is instantiated, and X maps to itself, so X is an unknown.
    TypeVariable x = parameters.get(1);
    Substitution substitution =
        new Substitution(Arrays.asList(parameters.get(0), x), JavaTypes.STRING_TYPE, x);
    assertTrue(substitution.isUnknown(x));
    ReferenceType mixed = ReferenceType.forType(fieldType(ParameterBoundTest.class, "mixedPlain"));
    ReferenceType same =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "sameArgumentsPlain"));
    assertFalse(bound.isUpperBound(mixed, substitution));
    assertTrue(bound.isUpperBound(same, substitution));
    // The same holds when the candidate is a bound rather than a type.
    assertFalse(bound.isUpperBound(new EagerReferenceBound(mixed), substitution));
    assertTrue(bound.isUpperBound(new EagerReferenceBound(same), substitution));
  }

  /**
   * A generic class with a generic member class.
   *
   * @param <A> a type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class GenericMemberOuter<A> {
    /**
     * A generic member class of a generic class.
     *
     * @param <B> a type parameter
     */
    class Inner<B> {}
  }

  /**
   * A class with sibling type parameters and a field whose type is a generic member class that
   * mentions the second of them.
   *
   * @param <S> a type parameter
   * @param <X> a type parameter that occurs in the type of {@link #withX}
   */
  @SuppressWarnings("unused")
  private static class MemberLowerBoundSiblings<S, X> {
    /** A field whose type is {@code GenericMemberOuter<String>.Inner<X>}. */
    @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // read reflectively
    private GenericMemberOuter<String>.Inner<X> withX;
  }

  /** A field of type {@code GenericMemberOuter<String>.Inner<Integer>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private GenericMemberOuter<String>.Inner<Integer> stringOwnerIntegerInner;

  /** A field of type {@code GenericMemberOuter<Integer>.Inner<Integer>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private GenericMemberOuter<Integer>.Inner<Integer> integerOwnerIntegerInner;

  /**
   * For sibling type parameters {@code S} and {@code X} and the substitution {@code [S := String, X
   * := X]}, {@code GenericMemberOuter<String>.Inner<X>} is a lower bound of {@code
   * GenericMemberOuter<String>.Inner<Integer>}, by choosing {@code Integer} for the unknown {@code
   * X}, as {@code List<X>} is a lower bound of {@code List<Integer>}. It is not a lower bound of
   * {@code GenericMemberOuter<Integer>.Inner<Integer>}, whose enclosing type differs.
   */
  @Test
  public void testMemberClassLowerBoundChoosesUnknown() throws NoSuchFieldException {
    List<TypeVariable> parameters =
        GenericClassType.forClass(MemberLowerBoundSiblings.class).getTypeParameters();
    TypeVariable x = parameters.get(1);
    Substitution substitution =
        new Substitution(Arrays.asList(parameters.get(0), x), JavaTypes.STRING_TYPE, x);
    assertTrue(substitution.isUnknown(x));
    ParameterBound bound =
        new EagerReferenceBound(
            ReferenceType.forType(
                MemberLowerBoundSiblings.class.getDeclaredField("withX").getGenericType()));
    ReferenceType sameOwner =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "stringOwnerIntegerInner"));
    ReferenceType otherOwner =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "integerOwnerIntegerInner"));
    assertTrue(bound.isLowerBound(sameOwner, substitution));
    assertFalse(bound.isLowerBound(otherOwner, substitution));
  }

  /**
   * A class with sibling type parameters and a field whose type is an array of a parameterized type
   * that mentions the second of them.
   *
   * @param <S> a type parameter
   * @param <T> a type parameter that occurs in the type of {@link #listOfTArray}
   */
  @SuppressWarnings("unused")
  private static class ArrayComponentSiblings<S, T> {
    /** A field whose type is {@code List<T>[]}. */
    @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // read reflectively
    private List<T>[] listOfTArray;
  }

  /**
   * For sibling type parameters {@code S} and {@code T} and the substitution {@code [S := Integer,
   * T := T]}, the bound {@code List<T>[]} is a lower bound of {@code List<String>[]}, by choosing
   * {@code String} for the unknown {@code T}, as {@code List<T>} is a lower bound of {@code
   * List<String>}. The bound {@code List<Integer>[]} is not.
   */
  @Test
  public void testArrayComponentLowerBoundChoosesUnknown() throws NoSuchFieldException {
    List<TypeVariable> parameters =
        GenericClassType.forClass(ArrayComponentSiblings.class).getTypeParameters();
    TypeVariable t = parameters.get(1);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    Substitution substitution =
        new Substitution(Arrays.asList(parameters.get(0), t), integerType, t);
    assertTrue(substitution.isUnknown(t));
    ParameterBound bound =
        new EagerReferenceBound(
            ReferenceType.forType(
                ArrayComponentSiblings.class.getDeclaredField("listOfTArray").getGenericType()));
    GenericClassType listType = GenericClassType.forClass(List.class);
    ArrayType listOfStringArray =
        ArrayType.ofComponentType(listType.instantiate(JavaTypes.STRING_TYPE));
    assertTrue(bound.isLowerBound(listOfStringArray, substitution));
    ParameterBound listOfIntegerArrayBound =
        new EagerReferenceBound(ArrayType.ofComponentType(listType.instantiate(integerType)));
    assertFalse(listOfIntegerArrayBound.isLowerBound(listOfStringArray, substitution));
  }

  /**
   * For the bound {@code T} and the substitution {@code [T := List<E>[]]}, where {@code E} is the
   * type parameter of {@code List}, the substitution fixes {@code E}: {@code List<E>[]} is within
   * the bound, but {@code List<String>[]} is not, though {@code List<String>} is a subtype of the
   * generic form {@code List<E>} (see {@link ReferenceType#isSubtypeOfOrEqualTo}).
   */
  @Test
  public void testArraySuppliedBySubstitutionFixesComponentVariables() {
    TypeVariable t = TypeVariable.forType(ArrayComponentSiblings.class.getTypeParameters()[1]);
    GenericClassType listType = GenericClassType.forClass(List.class);
    TypeVariable e = listType.getTypeParameters().get(0);
    ArrayType listOfEArray = ArrayType.ofComponentType(listType.instantiate(e));
    Substitution substitution = new Substitution(t, listOfEArray);
    assertTrue(substitution.isFixed(e));
    ParameterBound bound = new EagerReferenceBound(t);
    assertTrue(bound.isUpperBound(listOfEArray, substitution));
    ArrayType listOfStringArray =
        ArrayType.ofComponentType(listType.instantiate(JavaTypes.STRING_TYPE));
    assertFalse(bound.isUpperBound(listOfStringArray, substitution));
  }

  /**
   * A generic class with two type parameters.
   *
   * @param <A> a type parameter
   * @param <B> a type parameter
   */
  @SuppressWarnings("unused")
  private static class Couple<A, B> {}

  /**
   * A generic class with three type parameters.
   *
   * @param <A> a type parameter
   * @param <B> a type parameter
   * @param <C> a type parameter
   */
  @SuppressWarnings("unused")
  private static class Triple<A, B, C> {}

  /**
   * A class with sibling type parameters, one of which is bounded by {@code Number}.
   *
   * @param <S> a type parameter
   * @param <X> a type parameter that occurs twice in the type of {@link #coupleOfX}
   */
  @SuppressWarnings("unused")
  private static class BoundedRepeatedUnknown<S, X extends Number> {
    /** A field whose type is {@code Couple<X, X>}. */
    @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // read reflectively
    private Couple<X, X> coupleOfX;
  }

  /**
   * A class with sibling type parameters, one of which is bounded by another.
   *
   * @param <S> a type parameter
   * @param <Y> the upper bound of {@code X}
   * @param <X> a type parameter that occurs twice in the type of {@link #triples}
   */
  @SuppressWarnings("unused")
  private static class DependentRepeatedUnknown<S, Y, X extends Y> {
    /** A field whose type is {@code List<Triple<X, X, Y>>}. */
    @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // read reflectively
    private List<Triple<X, X, Y>> triples;
  }

  /** A field of type {@code Couple<?, ?>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private Couple<?, ?> wildcardCouple;

  /** A field of type {@code List<? super Triple<Integer, Integer, String>>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private List<? super Triple<Integer, Integer, String>> superMixedTriples;

  /** A field of type {@code List<? super Triple<String, String, String>>}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private List<? super Triple<String, String, String>> superStringTriples;

  /**
   * Returns a substitution that maps the first type parameter of the given class to {@code String}
   * and each other type parameter to itself, so that the others are unknowns.
   *
   * @param c a generic class
   * @return a substitution that instantiates only the first type parameter of {@code c}
   */
  private static Substitution instantiateFirstParameter(Class<?> c) {
    List<TypeVariable> parameters = GenericClassType.forClass(c).getTypeParameters();
    List<ReferenceType> arguments = new ArrayList<>(parameters);
    arguments.set(0, JavaTypes.STRING_TYPE);
    return new Substitution(parameters, arguments);
  }

  /**
   * For an unknown {@code X extends Number}, the bound {@code Couple<X, X>} is a lower bound of
   * {@code Couple<?, ?>}, by choosing {@code Number}, from the bound of {@code X}, for both
   * occurrences of {@code X}.
   */
  @Test
  public void testRepeatedUnknownCanBeChosenFromItsBound() {
    Substitution substitution = instantiateFirstParameter(BoundedRepeatedUnknown.class);
    ParameterBound bound =
        new EagerReferenceBound(
            ReferenceType.forType(fieldType(BoundedRepeatedUnknown.class, "coupleOfX")));
    ReferenceType wildcardCouple =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "wildcardCouple"));
    assertTrue(bound.isLowerBound(wildcardCouple, substitution));
  }

  /**
   * For unknowns {@code X extends Y} and {@code Y}, the bound {@code List<Triple<X, X, Y>>} is not
   * a lower bound of {@code List<? super Triple<Integer, Integer, String>>}, because {@code X} must
   * be {@code Integer} and {@code Y} must be {@code String}, which violates the bound of {@code X}.
   * It is a lower bound of {@code List<? super Triple<String, String, String>>}.
   */
  @Test
  public void testRepeatedUnknownBoundUsesChosenTypes() {
    Substitution substitution = instantiateFirstParameter(DependentRepeatedUnknown.class);
    ParameterBound bound =
        new EagerReferenceBound(
            ReferenceType.forType(fieldType(DependentRepeatedUnknown.class, "triples")));
    ReferenceType superMixedTriples =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "superMixedTriples"));
    ReferenceType superStringTriples =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "superStringTriples"));
    assertFalse(bound.isLowerBound(superMixedTriples, substitution));
    assertTrue(bound.isLowerBound(superStringTriples, substitution));
  }

  /**
   * A generic class with three type parameters and a non-generic member class.
   *
   * @param <A> a type parameter
   * @param <B> a type parameter
   * @param <C> a type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class ThreeParameterOuter<A, B, C> {
    /** A non-generic member class of a generic class. */
    class Plain {}
  }

  /**
   * A class whose last type parameter is bounded by a member class whose owner type has {@code X}
   * as its first two type arguments and a wildcard as its third.
   *
   * @param <S> a type parameter
   * @param <X> a type parameter that occurs twice in the bound of {@code T}
   * @param <T> a type parameter bounded by {@code ThreeParameterOuter<X, X, ?>.Plain}
   */
  @SuppressWarnings("unused")
  private static class RepeatedOwnerVariableWithWildcard<
      S, X, T extends ThreeParameterOuter<X, X, ?>.Plain> {}

  /** A member class whose owner type has different first and second type arguments. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private ThreeParameterOuter<String, Integer, String>.Plain mixedThreePlain;

  /** A member class whose owner type has equal first and second type arguments. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private ThreeParameterOuter<String, String, String>.Plain sameThreePlain;

  /**
   * As in {@link #testRepeatedOwnerVariableHasOneType}, a type variable that occurs twice in the
   * owner type of a member-class bound has a single type, even if the owner type also has a
   * wildcard: {@code ThreeParameterOuter<String, Integer, String>.Plain} is not within the bound
   * {@code ThreeParameterOuter<X, X, ?>.Plain}.
   */
  @Test
  public void testRepeatedOwnerVariableWithWildcardHasOneType() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(RepeatedOwnerVariableWithWildcard.class).getTypeParameters();
    ReferenceType boundType =
        ReferenceType.forType(
            RepeatedOwnerVariableWithWildcard.class.getTypeParameters()[2].getBounds()[0]);
    ParameterBound bound = new EagerReferenceBound(boundType);
    // S is instantiated, and X maps to itself, so X is an unknown.
    TypeVariable x = parameters.get(1);
    Substitution substitution =
        new Substitution(Arrays.asList(parameters.get(0), x), JavaTypes.STRING_TYPE, x);
    assertTrue(substitution.isUnknown(x));
    ReferenceType mixed =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "mixedThreePlain"));
    ReferenceType same =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "sameThreePlain"));
    assertFalse(bound.isUpperBound(mixed, substitution));
    assertTrue(bound.isUpperBound(same, substitution));
  }

  /**
   * A class whose last type parameter is bounded by a member class whose owner type has {@code X}
   * nested in its first type argument, {@code X} as its second, and a wildcard as its third.
   *
   * @param <S> a type parameter
   * @param <X> a type parameter that occurs twice in the bound of {@code T}
   * @param <T> a type parameter bounded by {@code ThreeParameterOuter<List<X>, X, ?>.Plain}
   */
  @SuppressWarnings("unused")
  private static class NestedRepeatedOwnerVariable<
      S, X, T extends ThreeParameterOuter<List<X>, X, ?>.Plain> {}

  /** A member class whose owner type gives different types for {@code List<X>} and {@code X}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private ThreeParameterOuter<List<String>, Integer, Long>.Plain mixedNestedThreePlain;

  /** A member class whose owner type gives the same type for {@code List<X>} and {@code X}. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private ThreeParameterOuter<List<String>, String, Long>.Plain sameNestedThreePlain;

  /**
   * As in {@link #testRepeatedOwnerVariableWithWildcardHasOneType}, but one occurrence of the type
   * variable is nested in a type argument: {@code ThreeParameterOuter<List<String>, Integer,
   * Long>.Plain} is not within the bound {@code ThreeParameterOuter<List<X>, X, ?>.Plain}.
   */
  @Test
  public void testNestedRepeatedOwnerVariableHasOneType() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(NestedRepeatedOwnerVariable.class).getTypeParameters();
    ReferenceType boundType =
        ReferenceType.forType(
            NestedRepeatedOwnerVariable.class.getTypeParameters()[2].getBounds()[0]);
    ParameterBound bound = new EagerReferenceBound(boundType);
    // S is instantiated, and X maps to itself, so X is an unknown.
    TypeVariable x = parameters.get(1);
    Substitution substitution =
        new Substitution(Arrays.asList(parameters.get(0), x), JavaTypes.STRING_TYPE, x);
    assertTrue(substitution.isUnknown(x));
    ReferenceType mixed =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "mixedNestedThreePlain"));
    ReferenceType same =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "sameNestedThreePlain"));
    assertFalse(bound.isUpperBound(mixed, substitution));
    assertTrue(bound.isUpperBound(same, substitution));
  }

  /**
   * A class whose type parameter has an intersection bound with a lazy member.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("unused")
  private static class LazyIntersectionMember<T extends Comparable<T> & Serializable> {}

  /** A lazy member of an intersection is a lower bound of a lazy bound of the same type. */
  @Test
  public void testLazyIntersectionMemberAsLowerBound() {
    TypeVariable t =
        GenericClassType.forClass(LazyIntersectionMember.class).getTypeParameters().get(0);
    ParameterBound intersection = t.getUpperTypeBound();
    assertTrue(intersection instanceof IntersectionTypeBound);
    assertTrue(
        ((IntersectionTypeBound) intersection).getBounds().get(0) instanceof LazyParameterBound);
    ParameterBound comparableOfT =
        new LazyReferenceBound(GenericClassType.forClass(Comparable.class).instantiate(t));
    assertTrue(intersection.isLowerBound(comparableOfT, Substitution.EMPTY));
  }

  /** The lower-bound check applies the substitution to a lazy bound only once. */
  @Test
  public void testLazyLowerBoundSubstitutedOnce() {
    TypeVariable e = GenericClassType.forClass(List.class).getTypeParameters().get(0);
    ArrayType numberArray = ArrayType.ofComponentType(ReferenceType.forClass(Number.class));
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    // T[] with T := E is E[], whose type variable E is not known to be a Number.
    Substitution viaVariable =
        new Substitution(Arrays.asList(arrayHolderVariable, e), e, integerType);
    assertFalse(arrayBound.isLowerBound(numberArray, viaVariable));
    assertTrue(
        arrayBound.isLowerBound(numberArray, new Substitution(arrayHolderVariable, integerType)));
  }

  /**
   * A class with sibling type parameters, and a field whose type contains one of them in the
   * enclosing type of a member class.
   *
   * @param <S> a type parameter
   * @param <U> a type parameter that occurs in the type of the field
   */
  @SuppressWarnings("unused")
  private static class SiblingInOwner<S, U extends Number> {
    /** A field whose type contains {@code U} in an enclosing type. */
    GenericOuter<U>.NonGenericInner inner;
  }

  /** A field whose type is a non-generic member class of a parameterized type. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private GenericOuter<Integer>.NonGenericInner integerInner;

  /** An unknown in a lazy reference bound can be chosen to make it a lower bound. */
  @Test
  public void testUnknownInLazyReferenceBoundAsLowerBound() {
    ParameterBound bound =
        new LazyReferenceBound(ReferenceType.forType(fieldType(SiblingInOwner.class, "inner")));
    TypeVariable s = GenericClassType.forClass(SiblingInOwner.class).getTypeParameters().get(0);
    Substitution substitution = new Substitution(s, JavaTypes.STRING_TYPE);
    Type integerInnerType = Type.forType(fieldType(ParameterBoundTest.class, "integerInner"));
    Type stringInnerType = Type.forType(fieldType(ParameterBoundTest.class, "stringInner"));
    assertTrue(bound.isLowerBound(integerInnerType, substitution));
    assertFalse(bound.isLowerBound(stringInnerType, substitution));
  }

  /**
   * A class whose second type parameter has a recursive bound.
   *
   * @param <A> a type parameter
   * @param <B> a type parameter with a recursive bound
   */
  @SuppressWarnings("unused")
  private static class RecursiveSibling<A, B extends Comparable<B>> {}

  /** A field whose type is a comparable of a wildcard. */
  @SuppressWarnings({"UnusedVariable", "PMD.UnusedPrivateField"}) // the field is read reflectively
  private Comparable<?> wildcardComparable;

  /** The upper bound of an unknown settles that the unknown is a subtype of a type. */
  @Test
  public void testUnknownSubtypeOfItsUpperBound() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(RecursiveSibling.class).getTypeParameters();
    TypeVariable b = parameters.get(1);
    Substitution substitution =
        new Substitution(parameters.get(0), JavaTypes.STRING_TYPE).extendWithIdentity(parameters);
    ReferenceType comparableOfWildcard =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "wildcardComparable"));
    assertTrue(Subtyping.canBeSubtype(b, comparableOfWildcard, substitution));
  }

  /** A substitution that replaces a type variable by a copy does not map the copy to itself. */
  @Test
  public void testWithMappingOfCopy() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(WildcardLower.class).getTypeParameters();
    TypeVariable u = parameters.get(1);
    TypeVariable uCopy =
        (TypeVariable) u.substitute(new Substitution(parameters.get(0), JavaTypes.STRING_TYPE));
    assertNotSame(u, uCopy);
    Substitution replacing = new Substitution(u, uCopy);
    assertFalse(replacing.mapsToItself(uCopy));
    assertTrue(replacing.withMapping(uCopy, uCopy).mapsToItself(uCopy));
    Substitution selfMap = new Substitution(uCopy, uCopy);
    assertSame(selfMap, selfMap.withMapping(uCopy, uCopy));
  }

  /**
   * A generic class with a member class whose type parameter is bounded.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class BoundedMemberOuter<T> {
    /**
     * A member class with a bounded type parameter.
     *
     * @param <U> the type parameter
     */
    class BoundedInner<U extends Number> {}
  }

  /** Each type argument is checked against its own type parameter, including enclosing ones. */
  @Test
  public void testInstantiateMemberClass() {
    GenericClassType inner =
        (GenericClassType) ClassOrInterfaceType.forClass(BoundedMemberOuter.BoundedInner.class);
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    inner.instantiate(JavaTypes.STRING_TYPE, integerType);
    inner.instantiate(Arrays.asList(JavaTypes.STRING_TYPE, integerType));
    assertThrows(
        IllegalArgumentException.class,
        () -> inner.instantiate(integerType, JavaTypes.STRING_TYPE));
    assertThrows(
        IllegalArgumentException.class,
        () -> inner.instantiate(Arrays.asList(integerType, JavaTypes.STRING_TYPE)));
  }

  /** A non-generic class with a generic member class. */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class PlainOuter {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    class GenericInner<U> {}

    /** A field whose type is a parameterized member class of a non-generic class. */
    GenericInner<String> stringInner;

    /** A field whose type is a list of a parameterized member class of a non-generic class. */
    List<GenericInner<String>> stringInnerList;
  }

  /** A member class of a non-generic class keeps its enclosing type when converted. */
  @Test
  public void testMemberOfNonGenericClass() {
    ClassOrInterfaceType converted =
        ClassOrInterfaceType.forType(fieldType(PlainOuter.class, "stringInner"));
    GenericClassType inner =
        (GenericClassType) ClassOrInterfaceType.forClass(PlainOuter.GenericInner.class);
    assertEquals(inner.instantiate(JavaTypes.STRING_TYPE), converted);
    // InstantiatedType.equals treats an enclosing type in declaration form, such as PlainOuter, the
    // same as no enclosing type, so check the enclosing type directly.
    assertTrue(converted.isMemberClass());
    assertEquals(PlainOuter.class, converted.enclosingType.getRuntimeClass());
  }

  /**
   * A class whose type parameter has a self-referential bound that contains a member class of a
   * non-generic class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("unused")
  private static class NonGenericOwnerBound<T extends List<PlainOuter.GenericInner<T>>> {}

  /** Converting a lazy bound keeps a non-generic owner type of a member class in it. */
  @Test
  public void testLazyBoundKeepsNonGenericOwner() {
    TypeVariable t =
        GenericClassType.forClass(NonGenericOwnerBound.class).getTypeParameters().get(0);
    ParameterBound bound = t.getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    Substitution substitution = new Substitution(t, JavaTypes.STRING_TYPE);
    ParameterBound substituted = bound.substitute(substitution);
    assertTrue(substituted instanceof ReferenceBound);
    InstantiatedType listType = (InstantiatedType) ((ReferenceBound) substituted).getBoundType();
    ClassOrInterfaceType inner =
        (ClassOrInterfaceType)
            ((ReferenceArgument) listType.getTypeArguments().get(0)).getReferenceType();
    assertTrue(inner.isMemberClass());
    assertEquals(PlainOuter.class, inner.enclosingType.getRuntimeClass());
    // The same type, converted from reflection, is within the bound.
    ReferenceType stringInnerList =
        ReferenceType.forType(fieldType(PlainOuter.class, "stringInnerList"));
    assertTrue(bound.isUpperBound(new EagerReferenceBound(stringInnerList), substitution));
  }

  /** The upper-bound and bound-to-bound lower-bound checks apply the substitution only once. */
  @Test
  public void testLazyBoundSubstitutedOnce() {
    TypeVariable e = GenericClassType.forClass(List.class).getTypeParameters().get(0);
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    ArrayType integerArray = ArrayType.ofComponentType(integerType);
    ParameterBound numberArrayBound =
        new EagerReferenceBound(ArrayType.ofComponentType(ReferenceType.forClass(Number.class)));
    // T[] with T := E is E[], whose type variable E stands for itself, not for Integer.
    Substitution viaVariable =
        new Substitution(Arrays.asList(arrayHolderVariable, e), e, integerType);
    Substitution direct = new Substitution(arrayHolderVariable, integerType);
    assertFalse(arrayBound.isUpperBound(integerArray, viaVariable));
    assertTrue(arrayBound.isUpperBound(integerArray, direct));
    assertFalse(arrayBound.isLowerBound(numberArrayBound, viaVariable));
    assertTrue(arrayBound.isLowerBound(numberArrayBound, direct));
  }

  /**
   * A class whose second type parameter is bounded by the first.
   *
   * @param <K> the bound of {@code V}
   * @param <V> a type parameter bounded by {@code K}
   * @param <W> a type parameter that {@code K} can be mapped to
   */
  @SuppressWarnings("unused")
  private static class VariableBoundSiblings<K, V extends K, W> {}

  /**
   * A type variable bound is compared with the type variable that the substitution replaces it by,
   * which stands for itself, not with the type that the substitution maps that type variable to.
   */
  @Test
  public void testVariableBoundSubstitutedOnce() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(VariableBoundSiblings.class).getTypeParameters();
    TypeVariable k = parameters.get(0);
    TypeVariable v = parameters.get(1);
    TypeVariable w = parameters.get(2);
    // V extends K with K := W is V extends W; String is not known to be a subtype of W.
    Substitution viaVariable = new Substitution(Arrays.asList(k, w), w, JavaTypes.OBJECT_TYPE);
    assertFalse(v.canBeInstantiatedBy(JavaTypes.STRING_TYPE, viaVariable));
    assertTrue(
        v.canBeInstantiatedBy(JavaTypes.STRING_TYPE, new Substitution(k, JavaTypes.OBJECT_TYPE)));
  }

  /**
   * A class whose second type parameter has a parameterized bound that mentions the first.
   *
   * @param <K> the type argument of the bound of {@code V}
   * @param <V> a type parameter bounded by {@code List<K>}
   */
  @SuppressWarnings("unused")
  private static class ListOfSiblingBound<K, V extends List<K>> {}

  /** A field whose type is a list of a lower-bounded wildcard. */
  @SuppressWarnings("unused")
  private static List<? super Number> superNumberList;

  /**
   * A capture variable that the substitution puts in a parameterized bound stands for itself: it is
   * not instantiated by a type that is within its bounds.
   */
  @Test
  public void testCaptureFromSubstitutionIsFixedInParameterizedBound() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(ListOfSiblingBound.class).getTypeParameters();
    InstantiatedType capturedList =
        ((InstantiatedType)
                ReferenceType.forType(fieldType(ParameterBoundTest.class, "superNumberList")))
            .applyCaptureConversion();
    ReferenceType capture =
        ((ReferenceArgument) capturedList.getTypeArguments().get(0)).getReferenceType();
    assertTrue(capture instanceof CaptureTypeVariable);
    ParameterBound bound = parameters.get(1).getUpperTypeBound();
    assertTrue(bound instanceof EagerReferenceBound);
    Substitution substitution = new Substitution(parameters.get(0), capture);
    ReferenceType numberList =
        GenericClassType.forClass(List.class).instantiate(ReferenceType.forClass(Number.class));
    assertTrue(bound.isUpperBound(capturedList, substitution));
    assertFalse(bound.isUpperBound(numberList, substitution));
  }

  /**
   * A class with a field whose type is a member class of a wildcard-parameterized type, with a type
   * argument of its own.
   *
   * @param <U> the type argument of the member class
   */
  @SuppressWarnings("unused")
  private static class WildcardOwnerHolder<U> {
    /** A field whose enclosing type has a wildcard. */
    Outer<?>.Inner<U> inner;
  }

  /** A field whose type is a list of an upper-bounded wildcard. */
  @SuppressWarnings("unused")
  private static List<? extends String> extendsStringList;

  /**
   * Capture conversion converts only the capture variables that it creates. A capture variable that
   * is already a type argument keeps its bounds.
   */
  @Test
  public void testCaptureConversionKeepsExistingCapture() {
    InstantiatedType capturedList =
        ((InstantiatedType)
                ReferenceType.forType(fieldType(ParameterBoundTest.class, "extendsStringList")))
            .applyCaptureConversion();
    TypeVariable capture =
        (TypeVariable)
            ((ReferenceArgument) capturedList.getTypeArguments().get(0)).getReferenceType();
    ParameterBound upperBound = capture.getUpperTypeBound();
    TypeVariable u = TypeVariable.forType(WildcardOwnerHolder.class.getTypeParameters()[0]);
    InstantiatedType innerType =
        (InstantiatedType)
            ReferenceType.forType(fieldType(WildcardOwnerHolder.class, "inner"))
                .substitute(new Substitution(u, capture));
    assertTrue(innerType.hasWildcardArgument());
    InstantiatedType converted = innerType.applyCaptureConversion();
    innerType.applyCaptureConversion();
    assertSame(upperBound, capture.getUpperTypeBound());
    assertSame(
        capture, ((ReferenceArgument) converted.getTypeArguments().get(0)).getReferenceType());
  }

  /**
   * The substitution is applied once to a lazy bound that is a possible lower bound: a type
   * variable that it puts in the bound is not replaced again, even if the substitution also maps
   * it.
   */
  @Test
  public void testLazyArrayBoundAsLowerBoundSubstitutesOnce() {
    TypeVariable e = GenericClassType.forClass(List.class).getTypeParameters().get(0);
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    ParameterBound numberArrayBound =
        ParameterBound.forType(ArrayType.ofComponentType(ReferenceType.forClass(Number.class)));
    // With T := E and E := Integer, T[] becomes E[], which is not known to be a subtype of
    // Number[].
    Substitution chained =
        new Substitution(Arrays.asList(arrayHolderVariable, e), Arrays.asList(e, integerType));
    assertFalse(arrayBound.isLowerBound(numberArrayBound, chained));
    // With T := Integer, T[] becomes Integer[], which is a subtype of Number[].
    Substitution direct = new Substitution(arrayHolderVariable, integerType);
    assertTrue(arrayBound.isLowerBound(numberArrayBound, direct));
  }

  /**
   * A capture variable is a supertype of its lower bound, so a {@link LazyReferenceBound} whose
   * type is a capture variable has that lower bound, and its subtypes, as lower bounds.
   */
  @Test
  public void testLazyCaptureBoundHasCaptureLowerBound() throws Exception {
    java.lang.reflect.Type superNumber =
        ((java.lang.reflect.ParameterizedType)
                ArrayHolder.class.getDeclaredMethod("superNumbers", List.class)
                    .getGenericParameterTypes()[0])
            .getActualTypeArguments()[0];
    CaptureTypeVariable capture = new CaptureTypeVariable(WildcardArgument.forType(superNumber));
    ParameterBound lazyCaptureBound = new LazyReferenceBound(capture);

    assertTrue(nullBound.isLowerBound(lazyCaptureBound, Substitution.EMPTY));
    assertTrue(numberBound.isLowerBound(lazyCaptureBound, Substitution.EMPTY));
    assertTrue(integerBound.isLowerBound(lazyCaptureBound, Substitution.EMPTY));
    assertFalse(stringBound.isLowerBound(lazyCaptureBound, Substitution.EMPTY));
    assertFalse(
        ParameterBound.forType(JavaTypes.OBJECT_TYPE)
            .isLowerBound(lazyCaptureBound, Substitution.EMPTY));
  }

  /**
   * A {@link LazyReferenceBound} has as lower bounds its subtypes in which each type variable
   * stands for itself.
   */
  @Test
  public void testLazyReferenceBoundHasSubtypeLowerBound() {
    ParameterBound lazyListBound =
        new LazyReferenceBound(
            GenericClassType.forClass(List.class).instantiate(arrayHolderVariable));
    ParameterBound lazyArrayListBound =
        new LazyReferenceBound(
            GenericClassType.forClass(ArrayList.class).instantiate(arrayHolderVariable));
    assertTrue(lazyArrayListBound.isLowerBound(lazyListBound, Substitution.EMPTY));
    assertFalse(lazyListBound.isLowerBound(lazyArrayListBound, Substitution.EMPTY));
  }

  /**
   * A generic class with a generic inner class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class LowerBoundOuter<T> {
    /**
     * A generic inner class.
     *
     * @param <U> the type parameter
     */
    class Inner<U> {}
  }

  /**
   * The comparison of a lower bound with a {@link LazyReferenceBound} whose type is a member class
   * includes the enclosing types.
   */
  @Test
  public void testLazyMemberClassBoundComparesEnclosingTypes() {
    GenericClassType innerType =
        (GenericClassType) ClassOrInterfaceType.forClass(LowerBoundOuter.Inner.class);
    TypeVariable outerVariable = TypeVariable.forType(LowerBoundOuter.class.getTypeParameters()[0]);
    TypeVariable innerVariable =
        TypeVariable.forType(LowerBoundOuter.Inner.class.getTypeParameters()[0]);
    List<TypeVariable> variables = Arrays.asList(outerVariable, innerVariable);
    ParameterBound integerInnerBound =
        new LazyReferenceBound(
            innerType.substitute(
                new Substitution(
                    variables, ReferenceType.forClass(Integer.class), arrayHolderVariable)));
    ParameterBound numberInnerBound =
        new LazyReferenceBound(
            innerType.substitute(
                new Substitution(
                    variables, ReferenceType.forClass(Number.class), arrayHolderVariable)));
    assertTrue(integerInnerBound.isLowerBound(integerInnerBound, Substitution.EMPTY));
    assertFalse(integerInnerBound.isLowerBound(numberInnerBound, Substitution.EMPTY));
  }

  /** The substitution is not applied to the bound whose lower bound is tested. */
  @Test
  public void testSubstitutionNotAppliedToTargetOfLowerBound() {
    ParameterBound variableBound = new EagerReferenceBound(arrayHolderVariable);
    Substitution substitution = new Substitution(arrayHolderVariable, JavaTypes.STRING_TYPE);
    // The type variable in the target bound stands for itself, not for String.
    assertFalse(stringBound.isLowerBound(variableBound, substitution));
    assertFalse(variableBound.hasLowerBound(stringBound, substitution));
    // The substitution is applied to the possible lower bound.
    assertTrue(variableBound.isLowerBound(stringBound, substitution));
  }

  /** A substitution for a type variable that occurs only in an owner type preserves the owner. */
  @Test
  public void testGenericArraySubstitutionPreservesOwnerType() {
    java.lang.reflect.Type arrayType = fieldType(Outer.class, "innerArray");
    ParameterBound bound =
        ParameterBound.forType(
            Collections.singleton(Outer.class.getTypeParameters()[0]), arrayType);
    assertTrue(bound instanceof LazyParameterBound);
    GenericClassType outerType = GenericClassType.forClass(Outer.class);
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    ParameterBound substituted =
        bound.substitute(new Substitution(outerType.getTypeParameters().get(0), integerType));
    assertTrue(substituted instanceof ReferenceBound);
    ArrayType substitutedType = (ArrayType) ((ReferenceBound) substituted).getBoundType();
    ClassOrInterfaceType componentType = (ClassOrInterfaceType) substitutedType.getComponentType();
    assertTrue(componentType.isMemberClass());
    assertEquals(outerType.instantiate(integerType), componentType.enclosingType);
  }

  /** Fields whose types are non-generic member classes of generic classes. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  private static class NonGenericInnerFields {
    /** A member class of {@code GenericOuter<String>}. */
    GenericOuter<String>.NonGenericInner stringInner;

    /** A member class of {@code GenericOuter<Integer>}. */
    GenericOuter<Integer>.NonGenericInner integerInner;

    /** An array of member classes of {@code GenericOuter<String>}. */
    GenericOuter<String>.NonGenericInner[] stringInnerArray;

    /** An array of member classes of {@code GenericOuter<Integer>}. */
    GenericOuter<Integer>.NonGenericInner[] integerInnerArray;

    /** A list of arrays of member classes of {@code GenericOuter<String>}. */
    List<GenericOuter<String>.NonGenericInner[]> stringInnerArrayList;

    /** A list of arrays of member classes of {@code GenericOuter<Integer>}. */
    List<GenericOuter<Integer>.NonGenericInner[]> integerInnerArrayList;

    /** A member class of {@code GenericOuter<? extends Integer>}. */
    GenericOuter<? extends Integer>.NonGenericInner extendsIntegerInner;

    /** A member class of {@code GenericOuter<? extends Number>}. */
    GenericOuter<? extends Number>.NonGenericInner extendsNumberInner;
  }

  @Test
  public void testNonGenericMemberClassWithWildcardOwner() throws NoSuchFieldException {
    ReferenceType extendsIntegerInner = nonGenericInnerFieldType("extendsIntegerInner");
    ReferenceType extendsNumberInner = nonGenericInnerFieldType("extendsNumberInner");
    Substitution empty = Substitution.EMPTY;
    // GenericOuter<? extends Integer>.NonGenericInner is a subtype of
    // GenericOuter<? extends Number>.NonGenericInner, but not the reverse.
    assertTrue(
        new EagerReferenceBound(extendsIntegerInner).isLowerBound(extendsNumberInner, empty));
    assertFalse(
        new EagerReferenceBound(extendsNumberInner).isLowerBound(extendsIntegerInner, empty));
    assertTrue(
        new EagerReferenceBound(extendsNumberInner).isUpperBound(extendsIntegerInner, empty));
    assertFalse(
        new EagerReferenceBound(extendsIntegerInner).isUpperBound(extendsNumberInner, empty));
  }

  @Test
  public void testIdentityInstantiationWithNonGenericMemberClassBound() {
    GenericClassType boundedType = GenericClassType.forClass(NonGenericMemberClassBound.class);
    TypeVariable t = boundedType.getTypeParameters().get(0);
    // T is within its own bound, GenericOuter<String>.NonGenericInner.
    assertTrue(t.getUpperTypeBound().isUpperBound(t, new Substitution(t, t)));
    assertNotNull(boundedType.instantiate(t));
  }

  /**
   * The substitution is applied only to the lower bound, not to a lazy bound whose lower bound is
   * being tested.
   */
  @Test
  public void testLazyBoundNotSubstitutedForLowerBound() {
    TypeVariable t = GenericClassType.forClass(SelfComparable.class).getTypeParameters().get(0);
    Substitution substitution = new Substitution(t, ReferenceType.forClass(Integer.class));
    // Comparable<T> stands for every instantiation of T, so Integer is not a lower bound of it,
    // though Integer is a lower bound of Comparable<Integer>.
    assertFalse(integerBound.isLowerBound(selfComparableBound, substitution));
    assertTrue(nullBound.isLowerBound(selfComparableBound, substitution));
  }

  /**
   * Returns the type of the given field of {@link NonGenericInnerFields}.
   *
   * @param name a field's name
   * @return the type of the field
   * @throws NoSuchFieldException if there is no such field
   */
  private static ReferenceType nonGenericInnerFieldType(String name) throws NoSuchFieldException {
    return (ReferenceType)
        Type.forType(NonGenericInnerFields.class.getDeclaredField(name).getGenericType());
  }

  /**
   * A class whose type parameter is bounded by a list of arrays of a non-generic member class of a
   * generic class. A type parameter cannot be bounded by an array type itself.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("unused")
  private static class NonGenericMemberClassArrayBound<
      T extends List<GenericOuter<String>.NonGenericInner[]>> {}

  @Test
  public void testNonGenericMemberClassArrayBound() throws NoSuchFieldException {
    TypeVariable t =
        GenericClassType.forClass(NonGenericMemberClassArrayBound.class).getTypeParameters().get(0);
    assertTrue(t.canBeInstantiatedBy(nonGenericInnerFieldType("stringInnerArrayList")));
    assertFalse(t.canBeInstantiatedBy(nonGenericInnerFieldType("integerInnerArrayList")));
  }

  @Test
  public void testLowerBoundOfNonGenericMemberClass() throws NoSuchFieldException {
    ReferenceType stringInner = nonGenericInnerFieldType("stringInner");
    Substitution empty = Substitution.EMPTY;
    // Outer<String>.Inner is a member class that declares no type parameters, so its capture
    // conversion is not an InstantiatedType.
    assertTrue(new EagerReferenceBound(stringInner).isLowerBound(stringInner, empty));
    assertFalse(new EagerReferenceBound(JavaTypes.STRING_TYPE).isLowerBound(stringInner, empty));
    assertFalse(
        new EagerReferenceBound(nonGenericInnerFieldType("integerInner"))
            .isLowerBound(stringInner, empty));
  }

  /**
   * A class whose type parameter {@code T} has a bound with a lower-bounded wildcard, whose bound
   * {@code V} has a bound {@code U}.
   *
   * @param <U> a type parameter
   * @param <V> a type parameter bounded by {@code U}
   * @param <T> a type parameter bounded by {@code Map<T, ? super V>}
   */
  @SuppressWarnings("unused")
  private static class LowerWildcardOfBoundedVariable<
      U, V extends U, T extends java.util.Map<T, ? super V>> {}

  @Test
  public void testSubstituteIntoLowerWildcardOfBoundedVariable() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(LowerWildcardOfBoundedVariable.class).getTypeParameters();
    TypeVariable u = parameters.get(0);
    TypeVariable t = parameters.get(2);
    ParameterBound bound =
        t.getUpperTypeBound().substitute(new Substitution(u, JavaTypes.STRING_TYPE));
    InstantiatedType mapType = (InstantiatedType) ((ReferenceBound) bound).getBoundType();
    WildcardArgument wildcard = (WildcardArgument) mapType.getTypeArguments().get(1);
    // The substitution changes the bound of V from U to String, so the wildcard bound is no longer
    // the lazy bound V.
    assertTrue(wildcard.getTypeBound() instanceof ReferenceBound);
    TypeVariable v = (TypeVariable) ((ReferenceBound) wildcard.getTypeBound()).getBoundType();
    ParameterBound vBound = v.getUpperTypeBound();
    assertTrue(vBound instanceof ReferenceBound);
    assertTrue(((ReferenceBound) vBound).getBoundType().equals(JavaTypes.STRING_TYPE));
  }

  /**
   * A class whose type parameter is bounded by a non-generic member class whose owner type mentions
   * the type parameter itself, so the bound is lazy.
   *
   * @param <T> a type parameter bounded by {@code GenericOuter<T>.NonGenericInner}
   */
  @SuppressWarnings("unused")
  private static class SelfOwnerMemberBound<T extends GenericOuter<T>.NonGenericInner> {}

  /**
   * When a substitution is extended to map each type variable in a bound to itself, a variable that
   * is mapped to itself still has the substitution applied to its bounds.
   */
  @Test
  public void testIdentityMappingAppliesSubstitutionToWildcardLowerBoundVariable() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(WildcardLower.class).getTypeParameters();
    TypeVariable k = parameters.get(0);
    LazyParameterBound bound = (LazyParameterBound) parameters.get(2).getUpperTypeBound();
    ParameterBound substituted =
        bound.substituteWithUnknowns(new Substitution(k, JavaTypes.STRING_TYPE));
    assertWildcardLowerBoundSubstituted(substituted, parameters);
  }

  /**
   * A class whose type parameter occurs in its bound only in an owner type.
   *
   * @param <T> a type parameter bounded by {@code Outer<T>.Inner<String>}
   */
  @SuppressWarnings("unused")
  private static class OwnerTypeVariableBound<T extends Outer<T>.Inner<String>> {}

  /**
   * A bound is lazy if it mentions the type parameter that it bounds, even if only in the owner
   * type of a generic member class.
   */
  @Test
  public void testVariableInOwnerTypeOfGenericMemberClassMakesBoundLazy() {
    TypeVariable t =
        GenericClassType.forClass(OwnerTypeVariableBound.class).getTypeParameters().get(0);
    ParameterBound bound = t.getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    assertEquals(Collections.singletonList(t), bound.getTypeParameters());
  }

  /**
   * A class whose type parameter has a bound that contains an array of a non-generic member class
   * whose owner type mentions the type parameter.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  static class RecursiveOwnerInArrayBound<
      T extends Comparable<? extends RecursiveOwnerInArrayBound<T>.Inner[]>> {
    /** An inner class that has no type parameter of its own. */
    class Inner {}
  }

  @Test
  public void testRecursiveOwnerInArrayBound() {
    // Converting the type parameter must not convert its bound eagerly, which would convert the
    // type parameter again.
    TypeVariable t =
        GenericClassType.forClass(RecursiveOwnerInArrayBound.class).getTypeParameters().get(0);
    assertTrue(t.getUpperTypeBound() instanceof LazyParameterBound);
    assertFalse(t.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
  }

  /**
   * A class whose type parameter is bounded by a member class of the class, whose owner type has
   * the type parameter as its type argument.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class SelfMemberClassBound<T extends SelfMemberClassBound<T>.Member> {
    /** An inner class whose type has type arguments only through its owner type. */
    class Member {}
  }

  /** A class that satisfies the bound of {@link SelfMemberClassBound}. */
  private static class SelfMemberClassBoundMember
      extends SelfMemberClassBound<SelfMemberClassBoundMember>.Member {
    /**
     * Creates a {@code SelfMemberClassBoundMember}.
     *
     * @param owner the enclosing instance of the superclass
     */
    SelfMemberClassBoundMember(SelfMemberClassBound<SelfMemberClassBoundMember> owner) {
      owner.super();
    }
  }

  @Test
  public void testSelfMemberClassBound() {
    TypeVariable t =
        GenericClassType.forClass(SelfMemberClassBound.class).getTypeParameters().get(0);
    assertFalse(t.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
    assertTrue(
        t.canBeInstantiatedBy(ClassOrInterfaceType.forClass(SelfMemberClassBoundMember.class)));
  }

  /**
   * A class whose type parameter is bounded by a generic member class of the class, whose owner
   * type is in declaration form.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class DeclarationFormOwnerBound<
      T extends DeclarationFormOwnerBound<T>.GenericMember<String>> {
    /**
     * An inner class that has a type parameter of its own.
     *
     * @param <U> the type parameter
     */
    class GenericMember<U> {}
  }

  /** A class that satisfies the bound of {@link DeclarationFormOwnerBound}. */
  private static class DeclarationFormOwnerBoundMember
      extends DeclarationFormOwnerBound<DeclarationFormOwnerBoundMember>.GenericMember<String> {
    /**
     * Creates a {@code DeclarationFormOwnerBoundMember}.
     *
     * @param owner the enclosing instance of the superclass
     */
    DeclarationFormOwnerBoundMember(
        DeclarationFormOwnerBound<DeclarationFormOwnerBoundMember> owner) {
      owner.super();
    }
  }

  /**
   * A class that does not satisfy the bound of {@link DeclarationFormOwnerBound}: the type argument
   * of the owner type of its superclass is another class, not this class.
   */
  private static class DeclarationFormOwnerBoundOtherOwner
      extends DeclarationFormOwnerBound<DeclarationFormOwnerBoundMember>.GenericMember<String> {
    /**
     * Creates a {@code DeclarationFormOwnerBoundOtherOwner}.
     *
     * @param owner the enclosing instance of the superclass
     */
    DeclarationFormOwnerBoundOtherOwner(
        DeclarationFormOwnerBound<DeclarationFormOwnerBoundMember> owner) {
      owner.super();
    }
  }

  @Test
  public void testDeclarationFormOwnerBound() {
    TypeVariable t =
        GenericClassType.forClass(DeclarationFormOwnerBound.class).getTypeParameters().get(0);
    assertFalse(t.canBeInstantiatedBy(JavaTypes.STRING_TYPE));
    assertTrue(
        t.canBeInstantiatedBy(
            ClassOrInterfaceType.forClass(DeclarationFormOwnerBoundMember.class)));
    assertFalse(
        t.canBeInstantiatedBy(
            ClassOrInterfaceType.forClass(DeclarationFormOwnerBoundOtherOwner.class)));
  }

  /** A field of type {@code GenericOuter<Integer>.NonGenericInner}. */
  @SuppressWarnings("unused")
  private static GenericOuter<Integer>.NonGenericInner integerOwnerInner;

  /**
   * A class whose type parameter has a recursive bound that contains a non-generic member class of
   * a generic class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("unused")
  private static class RecursiveMemberClassBound<
      T extends Map<T, GenericOuter<String>.NonGenericInner>> {}

  /** A map whose value type has the same owner type as the bound of RecursiveMemberClassBound. */
  @SuppressWarnings("serial")
  private static class SameOwnerMap
      extends HashMap<SameOwnerMap, GenericOuter<String>.NonGenericInner> {}

  /** A map whose value type has another owner type than the bound of RecursiveMemberClassBound. */
  @SuppressWarnings("serial")
  private static class OtherOwnerMap
      extends HashMap<OtherOwnerMap, GenericOuter<Integer>.NonGenericInner> {}

  /**
   * Tests that a non-generic member class of a generic class keeps the type arguments of its owner
   * type, so that {@code GenericOuter<String>.NonGenericInner} and {@code
   * GenericOuter<Integer>.NonGenericInner} are different types.
   */
  @Test
  public void testNonGenericMemberClassBoundWithOtherOwner() {
    ReferenceType integerOwner =
        ReferenceType.forType(fieldType(ParameterBoundTest.class, "integerOwnerInner"));
    TypeVariable t =
        GenericClassType.forClass(NonGenericMemberClassBound.class).getTypeParameters().get(0);
    assertFalse(t.canBeInstantiatedBy(integerOwner));

    TypeVariable recursive =
        GenericClassType.forClass(RecursiveMemberClassBound.class).getTypeParameters().get(0);
    assertTrue(recursive.canBeInstantiatedBy(ClassOrInterfaceType.forClass(SameOwnerMap.class)));
    assertFalse(recursive.canBeInstantiatedBy(ClassOrInterfaceType.forClass(OtherOwnerMap.class)));
  }

  /**
   * A generic class that, within its declaration, refers to its non-generic member class with an
   * owner type in declaration form, {@code DeclarationFormBoundOwner<T>}.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class DeclarationFormBoundOwner<T> {
    /** An inner class that has no type parameter of its own. */
    class Inner {}

    /**
     * A class whose type parameter has a lazy bound that contains {@code
     * DeclarationFormBoundOwner<T>.Inner}.
     *
     * @param <S> the type parameter
     */
    class Bounded<S extends Map<S, DeclarationFormBoundOwner<T>.Inner>> {}

    /** A field whose type is the bound of {@link Bounded} with {@code String} for {@code S}. */
    Map<String, DeclarationFormBoundOwner<T>.Inner> stringMap;
  }

  /**
   * Tests that substituting into a lazy bound leaves an owner type in declaration form, which the
   * substitution does not change, as the conversion from reflection represents it, so that the
   * result equals the same type converted from reflection.
   */
  @Test
  public void testLazyBoundDeclarationFormOwner() {
    TypeVariable s =
        TypeVariable.forType(DeclarationFormBoundOwner.Bounded.class.getTypeParameters()[0]);
    ParameterBound substituted =
        s.getUpperTypeBound().substitute(new Substitution(s, JavaTypes.STRING_TYPE));
    ReferenceType expected =
        ReferenceType.forType(fieldType(DeclarationFormBoundOwner.class, "stringMap"));
    assertEquals(expected, ((ReferenceBound) substituted).getBoundType());
  }

  /** A field of type {@code GenericOuter<String>.NonGenericInner}. */
  @SuppressWarnings("unused")
  private static GenericOuter<String>.NonGenericInner stringOwnerInner;

  /**
   * Tests comparing a reference bound with the bound for a non-generic member class of a generic
   * class, through the overloads of isLowerBound and isUpperBound that take a bound. The bound that
   * ParameterBound.forType creates is eager, because its owner type has no type variable.
   * Substitution materializes a lazy bound for the same type, even an empty substitution, as {@code
   * GenericOuter<String>.NonGenericInner}, so it compares the same way.
   */
  @Test
  public void testReferenceBoundComparedWithNonGenericMemberClassBound() {
    java.lang.reflect.Type innerType = fieldType(ParameterBoundTest.class, "stringOwnerInner");
    ParameterBound eagerBound = ParameterBound.forType(Collections.emptySet(), innerType);
    assertTrue(eagerBound instanceof EagerReferenceBound);
    ParameterBound lazyBound = new LazyParameterBound(innerType);
    ReferenceBound sameBound = new EagerReferenceBound(ReferenceType.forType(innerType));
    ReferenceBound otherOwnerBound =
        new EagerReferenceBound(
            ReferenceType.forType(fieldType(ParameterBoundTest.class, "integerOwnerInner")));
    Substitution empty = Substitution.EMPTY;
    for (ParameterBound memberBound : Arrays.asList(eagerBound, lazyBound)) {
      assertTrue(sameBound.isLowerBound(memberBound, empty));
      assertTrue(sameBound.isUpperBound(memberBound, empty));
      assertFalse(otherOwnerBound.isLowerBound(memberBound, empty));
      assertFalse(otherOwnerBound.isUpperBound(memberBound, empty));
    }
  }

  /**
   * A class with two unbounded type parameters.
   *
   * @param <T> the first type parameter
   * @param <U> the second type parameter
   */
  @SuppressWarnings("unused")
  private static class TwoUnbounded<T, U> {
    /** A field whose type is an array of {@code T}. */
    T[] tArray;
  }

  /**
   * A lazy bound is compared after the substitution is applied to it once, not twice: under {@code
   * {T -> U, U -> String}}, the bound {@code T[]} is {@code U[]}, not {@code String[]}. As a lower
   * bound target, the lazy bound is not substituted at all (see {@link
   * ParameterBound#hasLowerBound}).
   */
  @Test
  public void testLazyParameterBoundSubstitutedOnce() throws NoSuchFieldException {
    java.lang.reflect.TypeVariable<?>[] parameters = TwoUnbounded.class.getTypeParameters();
    TypeVariable t = TypeVariable.forType(parameters[0]);
    TypeVariable u = TypeVariable.forType(parameters[1]);
    ParameterBound lazyTArrayBound =
        new LazyParameterBound(TwoUnbounded.class.getDeclaredField("tArray").getGenericType());
    ParameterBound stringArrayBound =
        new EagerReferenceBound(ArrayType.ofComponentType(JavaTypes.STRING_TYPE));
    Substitution chained = new Substitution(Arrays.asList(t, u), u, JavaTypes.STRING_TYPE);
    Substitution direct = new Substitution(t, JavaTypes.STRING_TYPE);
    assertFalse(lazyTArrayBound.hasLowerBound(stringArrayBound, chained));
    // The substitution is applied to the possible lower bound but not to T[].
    assertFalse(lazyTArrayBound.hasLowerBound(stringArrayBound, direct));
    assertFalse(lazyTArrayBound.isUpperBound(stringArrayBound, chained));
    assertTrue(lazyTArrayBound.isUpperBound(stringArrayBound, direct));
    assertFalse(lazyTArrayBound.isLowerBound(stringArrayBound, chained));
    assertTrue(lazyTArrayBound.isLowerBound(stringArrayBound, direct));
    assertFalse(stringArrayBound.hasLowerBound(lazyTArrayBound, chained));
    assertTrue(stringArrayBound.hasLowerBound(lazyTArrayBound, direct));
    // The same holds when the lazy bound is compared with a type rather than with a bound.
    ReferenceType stringArray = ArrayType.ofComponentType(JavaTypes.STRING_TYPE);
    assertFalse(lazyTArrayBound.isUpperBound(stringArray, chained));
    assertTrue(lazyTArrayBound.isUpperBound(stringArray, direct));
    assertFalse(lazyTArrayBound.isLowerBound(stringArray, chained));
    assertTrue(lazyTArrayBound.isLowerBound(stringArray, direct));
  }

  /**
   * Returns a lazy bound that is a wildcard, {@code ? extends
   * GenericOuter<String>.NonGenericInner}, which cannot be converted to a reference bound.
   *
   * @return a lazy bound that is a wildcard
   * @throws NoSuchFieldException if the field that holds the wildcard does not exist
   */
  private static ParameterBound wildcardLazyParameterBound() throws NoSuchFieldException {
    java.lang.reflect.Type wildcard =
        ((java.lang.reflect.ParameterizedType)
                ParameterBoundTest.class
                    .getDeclaredField("listOfWildcardNonGenericInner")
                    .getGenericType())
            .getActualTypeArguments()[0];
    return new LazyParameterBound(wildcard);
  }

  /**
   * A lazy bound that is a wildcard, which cannot be converted to a reference bound, is not an
   * upper bound of anything.
   */
  @Test
  public void testWildcardLazyParameterBoundIsNotUpperBound() throws NoSuchFieldException {
    ParameterBound wildcardBound = wildcardLazyParameterBound();
    assertFalse(wildcardBound.isUpperBound(stringBound, Substitution.EMPTY));
    assertFalse(
        wildcardBound.isUpperBound(
            stringBound, new Substitution(arrayHolderVariable, JavaTypes.STRING_TYPE)));
  }

  /**
   * A lazy bound that is a wildcard, which cannot be converted to a reference bound, is not a lower
   * bound of a lazy bound, even under a non-empty substitution.
   */
  @Test
  public void testWildcardLazyParameterBoundIsNotLowerBound() throws NoSuchFieldException {
    ParameterBound wildcardBound = wildcardLazyParameterBound();
    Substitution substitution = new Substitution(arrayHolderVariable, JavaTypes.STRING_TYPE);
    ParameterBound lazyTArrayBound =
        new LazyParameterBound(TwoUnbounded.class.getDeclaredField("tArray").getGenericType());
    assertFalse(lazyTArrayBound.hasLowerBound(wildcardBound, substitution));
    ParameterBound lazyArrayHolderArrayBound =
        new LazyReferenceBound(ArrayType.ofComponentType(arrayHolderVariable));
    assertFalse(lazyArrayHolderArrayBound.hasLowerBound(wildcardBound, substitution));
  }

  /**
   * {@link ReferenceBound#hasLowerBound} applies the substitution once, not twice, to a lazy
   * component of an intersection lower bound: under {@code {T -> U, U -> String}}, the component
   * {@code T[]} is {@code U[]}, not {@code String[]}.
   */
  @Test
  public void testLazyIntersectionComponentSubstitutedOnce() throws NoSuchFieldException {
    java.lang.reflect.TypeVariable<?>[] parameters = TwoUnbounded.class.getTypeParameters();
    TypeVariable t = TypeVariable.forType(parameters[0]);
    TypeVariable u = TypeVariable.forType(parameters[1]);
    ParameterBound lazyTArrayBound =
        new LazyParameterBound(TwoUnbounded.class.getDeclaredField("tArray").getGenericType());
    ParameterBound intersection =
        new IntersectionTypeBound(
            Arrays.asList(
                lazyTArrayBound,
                new EagerReferenceBound(ClassOrInterfaceType.forClass(Serializable.class))));
    ReferenceBound stringArrayBound =
        new EagerReferenceBound(ArrayType.ofComponentType(JavaTypes.STRING_TYPE));
    Substitution chained = new Substitution(Arrays.asList(t, u), u, JavaTypes.STRING_TYPE);
    Substitution direct = new Substitution(t, JavaTypes.STRING_TYPE);
    assertFalse(stringArrayBound.hasLowerBound(intersection, chained));
    assertTrue(stringArrayBound.hasLowerBound(intersection, direct));
  }

  /**
   * An eager bound and a lazy bound of the same type have the same lower bounds: {@code
   * List<String>} is not a subtype of {@code List<T>} for every {@code T}, but {@code ArrayList<T>}
   * is.
   */
  @Test
  public void testEagerAndLazyBoundsOfSameTypeHaveSameLowerBounds() {
    Substitution empty = Substitution.EMPTY;
    GenericClassType listType = GenericClassType.forClass(List.class);
    ReferenceType listOfT = listType.instantiate(arrayHolderVariable);
    ParameterBound stringListBound =
        new EagerReferenceBound(listType.instantiate(JavaTypes.STRING_TYPE));
    ParameterBound arrayListOfTBound =
        new EagerReferenceBound(
            GenericClassType.forClass(ArrayList.class).instantiate(arrayHolderVariable));
    for (ReferenceBound bound :
        Arrays.asList(new EagerReferenceBound(listOfT), new LazyReferenceBound(listOfT))) {
      assertFalse(bound.toString(), bound.hasLowerBound(stringListBound, empty));
      assertTrue(bound.toString(), bound.hasLowerBound(arrayListOfTBound, empty));
      assertTrue(bound.toString(), bound.hasLowerBound(nullBound, empty));
    }
  }

  /**
   * A class whose third type parameter is bounded by the first.
   *
   * @param <X> an unbounded type parameter
   * @param <T> an unbounded type parameter
   * @param <U> a type parameter bounded by {@code X}
   */
  @SuppressWarnings("unused")
  private static class ThirdBoundedByFirst<X, T, U extends X> {}

  /**
   * When a lazy lower bound becomes a type variable under a substitution, the comparison applies
   * the substitution to the bounds of that type variable: under {@code {T -> U, X -> Integer}}, the
   * lower bound {@code T} is {@code U}, whose bound is {@code Integer}, so it is not a lower bound
   * of {@code String}.
   */
  @Test
  public void testLazyLowerBoundVariableBoundsUseSubstitution() {
    java.lang.reflect.TypeVariable<?>[] parameters = ThirdBoundedByFirst.class.getTypeParameters();
    TypeVariable x = TypeVariable.forType(parameters[0]);
    TypeVariable t = TypeVariable.forType(parameters[1]);
    TypeVariable u = TypeVariable.forType(parameters[2]);
    ParameterBound lazyTBound = new LazyParameterBound(parameters[1]);
    ReferenceBound stringBoundAsReference = (ReferenceBound) stringBound;
    Substitution xIsInteger =
        new Substitution(Arrays.asList(t, x), u, ReferenceType.forClass(Integer.class));
    Substitution xIsString = new Substitution(Arrays.asList(t, x), u, JavaTypes.STRING_TYPE);
    assertFalse(stringBoundAsReference.hasLowerBound(lazyTBound, xIsInteger));
    assertTrue(stringBoundAsReference.hasLowerBound(lazyTBound, xIsString));
  }

  /**
   * A class whose third type parameter is bounded by a collection of the first.
   *
   * @param <X> an unbounded type parameter
   * @param <T> an unbounded type parameter
   * @param <U> a type parameter bounded by {@code Collection<X>}
   */
  @SuppressWarnings("unused")
  private static class ThirdBoundedByCollection<X, T, U extends Collection<X>> {}

  /**
   * A class whose third type parameter is bounded by a list of the first.
   *
   * @param <X> an unbounded type parameter
   * @param <T> an unbounded type parameter
   * @param <U> a type parameter bounded by {@code List<X>}
   */
  @SuppressWarnings("unused")
  private static class ThirdBoundedByList<X, T, U extends List<X>> {}

  /**
   * A lazy lower bound {@code T} that the substitution replaces by a fixed type variable {@code U}
   * is compared using the bound of {@code U}, rather than by choosing a type for {@code U}: under
   * {@code {T -> U}}, {@code T} is a lower bound of {@code List<X>} if {@code U extends List<X>}
   * but not if {@code U extends Collection<X>}.
   */
  @Test
  public void testLazyLowerBoundFixedReplacementIsNotChosen() {
    for (Class<?> c : Arrays.asList(ThirdBoundedByCollection.class, ThirdBoundedByList.class)) {
      List<TypeVariable> parameters = GenericClassType.forClass(c).getTypeParameters();
      TypeVariable x = parameters.get(0);
      TypeVariable t = parameters.get(1);
      TypeVariable u = parameters.get(2);
      ReferenceBound listOfXBound =
          new EagerReferenceBound(GenericClassType.forClass(List.class).instantiate(x));
      Substitution tIsU = new Substitution(t, u);
      boolean expected = c == ThirdBoundedByList.class;
      ParameterBound lazyTBound = new LazyReferenceBound(t);
      assertEquals(c.getName(), expected, listOfXBound.hasLowerBound(lazyTBound, tIsU));
    }
  }

  /**
   * A class with an unbounded type parameter and a type parameter bounded by a list of strings.
   *
   * @param <T> an unbounded type parameter
   * @param <U> a type parameter bounded by {@code List<String>}
   */
  @SuppressWarnings("unused")
  private static class FixedTargets<T, U extends List<String>> {}

  /**
   * The substitution is not applied to the type of a lazy bound when it is compared with a possible
   * lower bound, so with {@code T := Object}, the bound {@code T} stays {@code T}, which stands for
   * every type, rather than becoming {@code Object}.
   */
  @Test
  public void testLowerBoundOfFixedTarget() {
    TypeVariable t = TypeVariable.forType(FixedTargets.class.getTypeParameters()[0]);
    Substitution tIsObject = new Substitution(t, JavaTypes.OBJECT_TYPE);
    ParameterBound lazyTBound = new LazyReferenceBound(t);
    ParameterBound lazyTArrayBound = new LazyReferenceBound(ArrayType.ofComponentType(t));
    ParameterBound rawListBound = new EagerReferenceBound(new NonParameterizedType(List.class));
    ParameterBound runnableArrayBound =
        new EagerReferenceBound(
            ArrayType.ofComponentType(ClassOrInterfaceType.forClass(Runnable.class)));
    assertFalse(lazyTBound.hasLowerBound(rawListBound, tIsObject));
    assertFalse(lazyTArrayBound.hasLowerBound(runnableArrayBound, tIsObject));
    // Raw List is still not a lower bound of List<E>.
    GenericClassType listType = GenericClassType.forClass(List.class);
    ParameterBound lazyGenericListBound = new LazyReferenceBound(listType);
    assertFalse(lazyGenericListBound.hasLowerBound(rawListBound, Substitution.EMPTY));
  }

  /**
   * A type variable is a lower bound of a generic form only if its upper bound is, for every type
   * that instantiates the generic form's type variables.
   */
  @Test
  public void testVariableLowerBoundOfGenericForm() {
    java.lang.reflect.TypeVariable<?>[] parameters = FixedTargets.class.getTypeParameters();
    TypeVariable u = TypeVariable.forType(parameters[1]);
    GenericClassType listType = GenericClassType.forClass(List.class);
    ParameterBound lazyGenericListBound = new LazyReferenceBound(listType);
    // List<String> is not a subtype of List<E> for every E.
    assertFalse(lazyGenericListBound.hasLowerBound(new EagerReferenceBound(u), Substitution.EMPTY));
    // A copy of U bounded by ArrayList<E>, where E is the type parameter of List, is a subtype of
    // List<E> for every E.
    TypeVariable e = listType.getTypeParameters().get(0);
    InstantiatedType arrayListOfE = GenericClassType.forClass(ArrayList.class).instantiate(e);
    TypeVariable uBoundedByArrayListOfE =
        u.createCopyWithBounds(u.getLowerTypeBound(), new EagerReferenceBound(arrayListOfE));
    assertTrue(
        lazyGenericListBound.hasLowerBound(
            new EagerReferenceBound(uBoundedByArrayListOfE), Substitution.EMPTY));
  }

  /** A class with no type parameters, with a generic member class. */
  @SuppressWarnings("unused")
  private static class Plain {
    /**
     * A generic member class.
     *
     * @param <E> the type parameter
     */
    static class Base<E> {}
  }

  /** A class whose superclass is the raw type of {@link Plain.Base}. */
  @SuppressWarnings({"rawtypes", "unused"})
  private static class RawBaseSub extends Plain.Base {}

  /** A class whose raw superclass is not a lower bound of the generic form of the superclass. */
  @Test
  public void testRawSuperclassIsNotLowerBoundOfGenericForm() {
    GenericClassType baseType = GenericClassType.forClass(Plain.Base.class);
    ParameterBound lazyBaseBound = new LazyReferenceBound(baseType);
    ParameterBound subBound =
        new EagerReferenceBound(ClassOrInterfaceType.forClass(RawBaseSub.class));
    assertFalse(lazyBaseBound.hasLowerBound(subBound, Substitution.EMPTY));
  }

  /**
   * A capture variable whose upper bound is a nested intersection, {@code (O<T>.Base &
   * Serializable) & Cloneable}, is a lower bound of {@code O<T>.Base}.
   */
  @Test
  public void testCaptureWithNestedIntersectionBoundIsLowerBoundOfGenericForm()
      throws NoSuchFieldException {
    java.lang.reflect.Type fieldType =
        OwnerOnlyGenericForm.class.getDeclaredField("cloneableBox").getGenericType();
    InstantiatedType captured =
        ((InstantiatedType) Type.forType(fieldType)).applyCaptureConversion();
    TypeVariable capture =
        (TypeVariable) ((ReferenceArgument) captured.getTypeArguments().get(0)).getReferenceType();
    ParameterBound lazyBaseBound =
        new LazyReferenceBound(ClassOrInterfaceType.forClass(OwnerOnlyGenericForm.Base.class));
    assertTrue(new EagerReferenceBound(capture).isLowerBound(lazyBaseBound, Substitution.EMPTY));
  }

  /** A field whose type argument's capture is bounded by an array of {@code List<String>}. */
  @SuppressWarnings("unused")
  private static List<? extends List<String>[]> listOfStringListArrays;

  /**
   * A capture variable bounded by {@code List<String>[]} is not a lower bound of {@code List<E>[]},
   * where {@code E} is the type parameter of {@code List}, because {@code List<String>} is not a
   * subtype of {@code List<E>} for every {@code E}.
   */
  @Test
  public void testCaptureOfConcreteArrayIsNotLowerBoundOfGenericFormArray()
      throws NoSuchFieldException {
    java.lang.reflect.Type fieldType =
        ParameterBoundTest.class.getDeclaredField("listOfStringListArrays").getGenericType();
    InstantiatedType captured =
        ((InstantiatedType) Type.forType(fieldType)).applyCaptureConversion();
    TypeVariable capture =
        (TypeVariable) ((ReferenceArgument) captured.getTypeArguments().get(0)).getReferenceType();
    GenericClassType listType = GenericClassType.forClass(List.class);
    ParameterBound lazyGenericListArrayBound =
        new LazyReferenceBound(ArrayType.ofComponentType(listType));
    ParameterBound cloneableBound =
        new EagerReferenceBound(ClassOrInterfaceType.forClass(Cloneable.class));
    assertFalse(
        new EagerReferenceBound(capture)
            .isLowerBound(lazyGenericListArrayBound, Substitution.EMPTY));
    assertFalse(
        new IntersectionTypeBound(Arrays.asList(new EagerReferenceBound(capture), cloneableBound))
            .isLowerBound(lazyGenericListArrayBound, Substitution.EMPTY));
  }

  /**
   * A class with an unbounded type parameter, a type parameter bounded by it, and a type parameter
   * bounded by {@code Integer}.
   *
   * @param <X> an unbounded type parameter
   * @param <T> a type parameter bounded by {@code X}
   * @param <U> a type parameter bounded by {@code Integer}
   */
  @SuppressWarnings("unused")
  private static class ReplacementBound<X, T extends X, U extends Integer> {
    /** A field whose type is an array of {@code T}. */
    T[] tArray;
  }

  /**
   * Under {@code {X -> Number, T -> U}}, the bound {@code T[]} is {@code U[]}, where {@code U}
   * keeps its own upper bound {@code Integer}, so it is a lower bound of {@code Integer[]}.
   */
  @Test
  public void testReplacementVariableKeepsItsBound() throws NoSuchFieldException {
    java.lang.reflect.TypeVariable<?>[] parameters = ReplacementBound.class.getTypeParameters();
    TypeVariable x = TypeVariable.forType(parameters[0]);
    TypeVariable t = TypeVariable.forType(parameters[1]);
    TypeVariable u = TypeVariable.forType(parameters[2]);
    ParameterBound lazyTArrayBound =
        new LazyParameterBound(ReplacementBound.class.getDeclaredField("tArray").getGenericType());
    ParameterBound integerArrayBound =
        new EagerReferenceBound(
            ArrayType.ofComponentType(ClassOrInterfaceType.forClass(Integer.class)));
    Substitution substitution =
        new Substitution(Arrays.asList(x, t), ClassOrInterfaceType.forClass(Number.class), u);
    assertTrue(lazyTArrayBound.isLowerBound(integerArrayBound, substitution));
    assertTrue(integerArrayBound.hasLowerBound(lazyTArrayBound, substitution));
  }

  /**
   * A class with two unbounded type parameters and fields of arrays of each.
   *
   * @param <T> the first type parameter
   * @param <U> the second type parameter
   */
  @SuppressWarnings("unused")
  private static class TwoUnboundedArrays<T, U> {
    /** A field whose type is an array of {@code T}. */
    T[] tArray;

    /** A field whose type is an array of {@code U}. */
    U[] uArray;
  }

  /**
   * Under {@code {T -> U, U -> String}}, the possible lower bound {@code T[]} is {@code U[]}, not
   * {@code String[]}: the substitution is applied to it once. The substitution is not applied to
   * the bound {@code U[]} that it is compared with (see {@link ParameterBound#hasLowerBound}), so
   * {@code T[]} is a lower bound of {@code U[]}. Under {@code {T -> String, U -> String}}, {@code
   * T[]} is {@code String[]}, which is not a lower bound of {@code U[]}.
   */
  @Test
  public void testChainedSubstitutionLowerBoundOfLazyArray() throws NoSuchFieldException {
    java.lang.reflect.TypeVariable<?>[] parameters = TwoUnboundedArrays.class.getTypeParameters();
    TypeVariable t = TypeVariable.forType(parameters[0]);
    TypeVariable u = TypeVariable.forType(parameters[1]);
    ParameterBound lazyTArrayBound =
        new LazyParameterBound(
            TwoUnboundedArrays.class.getDeclaredField("tArray").getGenericType());
    ParameterBound lazyUArrayBound =
        new LazyParameterBound(
            TwoUnboundedArrays.class.getDeclaredField("uArray").getGenericType());
    Substitution chained = new Substitution(Arrays.asList(t, u), u, JavaTypes.STRING_TYPE);
    assertTrue(lazyTArrayBound.isLowerBound(lazyUArrayBound, chained));
    assertTrue(
        lazyTArrayBound.isLowerBound(
            new LazyReferenceBound(ArrayType.ofComponentType(u)), chained));
    Substitution direct =
        new Substitution(Arrays.asList(t, u), JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);
    assertFalse(lazyTArrayBound.isLowerBound(lazyUArrayBound, direct));
  }

  /**
   * A class whose superclass is a member class of a generic class, whose owner type's type argument
   * is the type parameter of this class.
   *
   * @param <U> the type parameter
   */
  private static class OwnerOnlyBaseSub<U> extends OwnerOnlyGenericForm<U>.Base {
    /**
     * Creates an OwnerOnlyBaseSub.
     *
     * @param owner the enclosing instance of the superclass
     */
    OwnerOnlyBaseSub(OwnerOnlyGenericForm<U> owner) {
      owner.super();
    }
  }

  /** A class whose superclass is the raw type of {@link OwnerOnlyBaseSub}. */
  @SuppressWarnings({"rawtypes", "unchecked"})
  private static class RawOwnerOnlyBaseSubSub extends OwnerOnlyBaseSub {
    /**
     * Creates a RawOwnerOnlyBaseSubSub.
     *
     * @param owner the enclosing instance of the superclass of the superclass
     */
    RawOwnerOnlyBaseSubSub(OwnerOnlyGenericForm<?> owner) {
      super(owner);
    }
  }

  /**
   * A class that inherits from {@code O<T>.Base} only through a raw superclass is not a lower bound
   * of {@code O<T>.Base}: the raw superclass erases the type argument of the owner type.
   */
  @Test
  public void testRawInheritanceIsNotLowerBoundOfGenericForm() {
    ParameterBound lazyBaseBound =
        new LazyReferenceBound(ClassOrInterfaceType.forClass(OwnerOnlyGenericForm.Base.class));
    ParameterBound rawSubBound =
        new EagerReferenceBound(ClassOrInterfaceType.forClass(RawOwnerOnlyBaseSubSub.class));
    assertFalse(lazyBaseBound.hasLowerBound(rawSubBound, Substitution.EMPTY));
  }

  /**
   * A generic class with fields whose types have type arguments that are, or are bounded by, the
   * generic form of this class or of its member class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class WildcardOfGenericForm<T> {
    /** A member class that has no type parameters of its own. */
    class Inner {}

    /** A list of a subtype of the generic form. */
    List<? extends WildcardOfGenericForm<T>> extendsGenericForm;

    /** A list of a supertype of the generic form. */
    List<? super WildcardOfGenericForm<T>> superGenericForm;

    /** A list of the generic form. */
    List<WildcardOfGenericForm<T>> genericFormList;

    /** An array list of the generic form. */
    ArrayList<WildcardOfGenericForm<T>> genericFormArrayList;

    /** A list of an instantiation of the generic form. */
    List<WildcardOfGenericForm<String>> stringList;

    /** A list of objects. */
    List<Object> objectList;

    /** A list of a subtype of the generic form of the member class. */
    List<? extends WildcardOfGenericForm<T>.Inner> extendsMemberGenericForm;

    /** A list of the generic form of the member class. */
    List<WildcardOfGenericForm<T>.Inner> memberGenericFormList;

    /** A list of the member class of an instantiation. */
    List<WildcardOfGenericForm<String>.Inner> stringMemberList;

    /** A member class of an owner type whose type argument is a wildcard. */
    OwnerWithInner<? extends WildcardOfGenericForm<T>>.Inner wildcardOwnerInner;

    /** A member class of an owner type whose type argument is an instantiation. */
    OwnerWithInner<WildcardOfGenericForm<String>>.Inner stringOwnerInner;

    /** A class with a capturable wildcard type argument. */
    TwoArguments<?, T> unboundedFirst;

    /** A class whose first type argument is bounded by the bound of its type parameter. */
    TwoArguments<? extends Number, T> numberFirst;

    /** A class whose first type argument is bounded by a subtype of its type parameter's bound. */
    TwoArguments<? extends Integer, T> integerFirst;

    /**
     * A class whose type parameters are bounded by lists of an instantiation and of the generic
     * form.
     *
     * @param <U> a type parameter bounded by a list of an instantiation
     * @param <V> a type parameter bounded by a list of the generic form
     */
    class VariableHolder<
        U extends List<WildcardOfGenericForm<String>>, V extends List<WildcardOfGenericForm<T>>> {}

    /** A class whose superclass is a member class of an owner type with the generic form. */
    class GenericOwnerInnerChild extends OwnerWithInner<WildcardOfGenericForm<T>>.Inner {
      /**
       * Creates a GenericOwnerInnerChild.
       *
       * @param owner the enclosing instance of the superclass
       */
      GenericOwnerInnerChild(OwnerWithInner<WildcardOfGenericForm<T>> owner) {
        owner.super();
      }
    }
  }

  /**
   * A generic class with a member class that has no type parameters of its own.
   *
   * @param <X> the type parameter
   */
  @SuppressWarnings("unused")
  private static class OwnerWithInner<X> {
    /** A member class. */
    class Inner {}
  }

  /** A class whose superclass is a member class of an owner type with an instantiation. */
  private static class StringOwnerInnerChild
      extends OwnerWithInner<WildcardOfGenericForm<String>>.Inner {
    /**
     * Creates a StringOwnerInnerChild.
     *
     * @param owner the enclosing instance of the superclass
     */
    StringOwnerInnerChild(OwnerWithInner<WildcardOfGenericForm<String>> owner) {
      owner.super();
    }
  }

  /**
   * A class with two type parameters, the first of which is bounded.
   *
   * @param <A> a type parameter bounded by Number
   * @param <Z> an unbounded type parameter
   */
  @SuppressWarnings("unused")
  private static class TwoArguments<A extends Number, Z> {}

  /**
   * A type variable whose upper bound is {@code List<W<String>>} is not a lower bound of {@code
   * List<? extends W<T>>}, because the relationship does not hold for every {@code T}, but one
   * whose upper bound is {@code List<W<T>>} is.
   */
  @Test
  public void testVariableBoundedByListIsStrictLowerBoundOfWildcardList() {
    Substitution empty = Substitution.EMPTY;
    ReferenceBound extendsBound = wildcardOfGenericFormBound("extendsGenericForm");
    java.lang.reflect.TypeVariable<?>[] parameters =
        WildcardOfGenericForm.VariableHolder.class.getTypeParameters();
    TypeVariable u = TypeVariable.forType(parameters[0]);
    TypeVariable v = TypeVariable.forType(parameters[1]);
    assertFalse(extendsBound.hasLowerBound(new EagerReferenceBound(u), empty));
    assertFalse(extendsBound.hasLowerBound(new LazyParameterBound(parameters[0]), empty));
    assertTrue(extendsBound.hasLowerBound(new EagerReferenceBound(v), empty));
    assertTrue(extendsBound.hasLowerBound(new LazyParameterBound(parameters[1]), empty));
  }

  /**
   * A wildcard type argument is compared by its capture variable, which is bounded by the bound of
   * the type parameter: {@code B<?, T>} is a lower bound of {@code B<? extends Number, T>} for
   * {@code B<A extends Number, Z>}.
   */
  @Test
  public void testCapturedWildcardArgumentIsStrictLowerBound() {
    Substitution empty = Substitution.EMPTY;
    ReferenceBound numberBound = wildcardOfGenericFormBound("numberFirst");
    assertTrue(numberBound.hasLowerBound(wildcardOfGenericFormBound("unboundedFirst"), empty));
    assertTrue(numberBound.hasLowerBound(wildcardOfGenericFormBound("integerFirst"), empty));
    assertTrue(numberBound.hasLowerBound(numberBound, empty));
    assertFalse(
        wildcardOfGenericFormBound("integerFirst")
            .hasLowerBound(wildcardOfGenericFormBound("unboundedFirst"), empty));
  }

  /**
   * A class whose superclass is {@code O<W<String>>.Inner}, where {@code Inner} has no type
   * parameters of its own, is not a lower bound of {@code O<? extends W<T>>.Inner}, just as {@code
   * O<W<String>>.Inner} itself is not. A class whose superclass is {@code O<W<T>>.Inner} is.
   */
  @Test
  public void testSubclassOfOwnerOnlyMemberIsStrictLowerBound() {
    Substitution empty = Substitution.EMPTY;
    ReferenceBound ownerBound = wildcardOfGenericFormBound("wildcardOwnerInner");
    assertFalse(ownerBound.hasLowerBound(wildcardOfGenericFormBound("stringOwnerInner"), empty));
    assertFalse(
        ownerBound.hasLowerBound(
            new EagerReferenceBound(ClassOrInterfaceType.forClass(StringOwnerInnerChild.class)),
            empty));
    assertTrue(
        ownerBound.hasLowerBound(
            ReferenceBound.forTypeLazyIfGeneric(
                ClassOrInterfaceType.forClass(WildcardOfGenericForm.GenericOwnerInnerChild.class)),
            empty));
  }

  /**
   * Returns a bound whose type is the type of the given field of {@link WildcardOfGenericForm}.
   *
   * @param fieldName the name of a field of {@link WildcardOfGenericForm}
   * @return a bound whose type is the type of the field
   */
  private static ReferenceBound wildcardOfGenericFormBound(String fieldName) {
    return ReferenceBound.forTypeLazyIfGeneric(
        ReferenceType.forType(fieldType(WildcardOfGenericForm.class, fieldName)));
  }

  /**
   * A type argument is contained in a wildcard bounded by a generic form, such as {@code ? extends
   * W<T>}, for every instantiation of {@code T} only if it is a subtype of {@code W<T>} for every
   * instantiation, as {@code W<T>} is, but not {@code W<String>}.
   */
  @Test
  public void testWildcardBoundedByGenericFormLowerBound() {
    Substitution empty = Substitution.EMPTY;
    ReferenceBound extendsBound = wildcardOfGenericFormBound("extendsGenericForm");
    assertTrue(extendsBound.hasLowerBound(extendsBound, empty));
    assertTrue(extendsBound.hasLowerBound(wildcardOfGenericFormBound("genericFormList"), empty));
    assertTrue(
        extendsBound.hasLowerBound(wildcardOfGenericFormBound("genericFormArrayList"), empty));
    assertFalse(extendsBound.hasLowerBound(wildcardOfGenericFormBound("stringList"), empty));

    ReferenceBound superBound = wildcardOfGenericFormBound("superGenericForm");
    assertTrue(superBound.hasLowerBound(wildcardOfGenericFormBound("genericFormList"), empty));
    assertTrue(superBound.hasLowerBound(wildcardOfGenericFormBound("objectList"), empty));

    ReferenceBound memberBound = wildcardOfGenericFormBound("extendsMemberGenericForm");
    assertTrue(
        memberBound.hasLowerBound(wildcardOfGenericFormBound("memberGenericFormList"), empty));
    assertFalse(memberBound.hasLowerBound(wildcardOfGenericFormBound("stringMemberList"), empty));
  }

  /**
   * A class with two unbounded type parameters and a type parameter bounded by the first.
   *
   * @param <X> an unbounded type parameter
   * @param <T> an unbounded type parameter
   * @param <U> a type parameter bounded by {@code X}
   */
  @SuppressWarnings("unused")
  private static class ReplacementBoundedByVariable<X, T, U extends X> {}

  /**
   * Under {@code {T -> U, X -> ArrayList<E>}}, where {@code E} is the type parameter of {@code
   * List}, a bound {@code T} is {@code U}, whose upper bound {@code X} is {@code ArrayList<E>}, so
   * it is a lower bound of {@code List<E>} for every {@code E}. It is not under {@code {T -> U, X
   * -> ArrayList<String>}}.
   */
  @Test
  public void testReplacementVariableBoundUsesSubstitution() {
    java.lang.reflect.TypeVariable<?>[] parameters =
        ReplacementBoundedByVariable.class.getTypeParameters();
    TypeVariable x = TypeVariable.forType(parameters[0]);
    TypeVariable t = TypeVariable.forType(parameters[1]);
    TypeVariable u = TypeVariable.forType(parameters[2]);
    GenericClassType listType = GenericClassType.forClass(List.class);
    TypeVariable e = listType.getTypeParameters().get(0);
    GenericClassType arrayListType = GenericClassType.forClass(ArrayList.class);
    ParameterBound lazyGenericListBound = new LazyReferenceBound(listType);

    Substitution xIsArrayListOfE =
        new Substitution(Arrays.asList(t, x), u, arrayListType.instantiate(e));
    Substitution xIsArrayListOfString =
        new Substitution(Arrays.asList(t, x), u, arrayListType.instantiate(JavaTypes.STRING_TYPE));
    for (ParameterBound tBound :
        Arrays.asList(new LazyParameterBound(parameters[1]), new EagerReferenceBound(t))) {
      assertTrue(lazyGenericListBound.hasLowerBound(tBound, xIsArrayListOfE));
      assertFalse(lazyGenericListBound.hasLowerBound(tBound, xIsArrayListOfString));
    }
  }

  /**
   * A class with two unbounded type parameters and a type parameter bounded by a list of the first.
   *
   * @param <X> an unbounded type parameter
   * @param <Y> an unbounded type parameter
   * @param <U> a type parameter bounded by {@code List<X>}
   */
  @SuppressWarnings("unused")
  private static class ChainedBoundMapping<X, Y, U extends List<X>> {}

  /**
   * Under {@code {X -> Y, Y -> String}}, a bound {@code U}, whose upper bound is {@code List<X>},
   * is a copy of {@code U} whose upper bound is {@code List<Y>}, so it is a lower bound of {@code
   * List<Y>}. The substitution is not applied to the bound of the copy a second time, which would
   * make it {@code List<String>}.
   */
  @Test
  public void testChainedMappingAppliedOnceToBoundOfVariable() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(ChainedBoundMapping.class).getTypeParameters();
    TypeVariable x = parameters.get(0);
    TypeVariable y = parameters.get(1);
    TypeVariable u = parameters.get(2);
    ParameterBound listOfYBound =
        new LazyReferenceBound(GenericClassType.forClass(List.class).instantiate(y));
    Substitution chained = new Substitution(Arrays.asList(x, y), y, JavaTypes.STRING_TYPE);
    assertTrue(listOfYBound.hasLowerBound(new EagerReferenceBound(u), chained));
  }

  /**
   * A class whose method has a type parameter bounded by a type that mentions a type parameter of
   * the class.
   *
   * @param <E> a type parameter of the class
   */
  @SuppressWarnings("unused")
  private static class FixedVariableInBoundOfUnknown<E> {
    /**
     * A method whose second type parameter is bounded by {@code List<E>}.
     *
     * @param <S> an unbounded type parameter
     * @param <U> a type parameter bounded by {@code List<E>}
     */
    <S, U extends List<E>> void m() {}
  }

  /**
   * Under a substitution that maps only the sibling {@code S}, {@code U} in {@code Map<U, U>} is an
   * unknown, and {@code E}, which occurs only in the bound of {@code U}, does not make the bound
   * fixed. Both occurrences of {@code U} must stand for the same type, so {@code Map<List<E>,
   * ArrayList<E>>} is not within the bound, though {@code Map<List<E>, List<E>>} is.
   */
  @Test
  public void testFixedVariableOnlyInBoundOfRepeatedUnknown() throws NoSuchMethodException {
    TypeVariable e =
        GenericClassType.forClass(FixedVariableInBoundOfUnknown.class).getTypeParameters().get(0);
    java.lang.reflect.TypeVariable<?>[] methodParameters =
        FixedVariableInBoundOfUnknown.class.getDeclaredMethod("m").getTypeParameters();
    TypeVariable s = TypeVariable.forType(methodParameters[0]);
    TypeVariable u = TypeVariable.forType(methodParameters[1]);
    GenericClassType map = GenericClassType.forClass(Map.class);
    ParameterBound bound = new EagerReferenceBound(map.instantiate(u, u));
    Substitution substitution = new Substitution(s, JavaTypes.STRING_TYPE);
    InstantiatedType listOfE = GenericClassType.forClass(List.class).instantiate(e);
    InstantiatedType arrayListOfE = GenericClassType.forClass(ArrayList.class).instantiate(e);
    assertTrue(bound.isUpperBound(map.instantiate(listOfE, listOfE), substitution));
    assertFalse(bound.isUpperBound(map.instantiate(listOfE, arrayListOfE), substitution));
  }

  /**
   * A class with a type parameter bounded by its sibling and a type parameter whose bound mentions
   * that one.
   *
   * @param <X> an unbounded type parameter
   * @param <U> a type parameter bounded by {@code X}
   * @param <V> a type parameter bounded by {@code Map<V, U>}
   */
  @SuppressWarnings("unused")
  private static class UnmappedVariableInLazyBound<X, U extends X, V extends Map<V, U>> {}

  /**
   * Under {@code X := String}, the lazy bound {@code Map<V, U>} of {@code V} is an upper bound of
   * {@code Map<V, String>}: {@code U}, which the substitution does not map, is an unknown, and
   * {@code String} is within its bound. Its copy, whose bound is {@code String}, does not stand for
   * itself.
   */
  @Test
  public void testUnmappedVariableOfLazyBoundIsUnknown() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(UnmappedVariableInLazyBound.class).getTypeParameters();
    TypeVariable x = parameters.get(0);
    TypeVariable v = parameters.get(2);
    ParameterBound lazyBound = v.getUpperTypeBound();
    assertTrue(lazyBound instanceof LazyParameterBound);
    InstantiatedType mapOfVString =
        GenericClassType.forClass(Map.class).instantiate(v, JavaTypes.STRING_TYPE);
    assertTrue(
        lazyBound.isUpperBound(
            new EagerReferenceBound(mapOfVString), new Substitution(x, JavaTypes.STRING_TYPE)));
  }

  /**
   * A class with an unbounded type parameter.
   *
   * @param <X> an unbounded type parameter
   */
  @SuppressWarnings("unused")
  private static class UnboundedParameter<X> {}

  /**
   * A substitution that maps {@code X} to a copy of {@code X} whose upper bound is {@code Number}
   * replaces {@code X}, though the copy is equal to {@code X}. The copy stands for itself, so
   * {@code List<Integer>} is not within {@code List<X>}.
   */
  @Test
  public void testMappingToEqualCopyIsReplacement() {
    TypeVariable x = GenericClassType.forClass(UnboundedParameter.class).getTypeParameters().get(0);
    TypeVariable copy =
        x.createCopyWithBounds(
            x.getLowerTypeBound(), new EagerReferenceBound(ReferenceType.forClass(Number.class)));
    GenericClassType list = GenericClassType.forClass(List.class);
    ParameterBound bound = new EagerReferenceBound(list.instantiate(x));
    assertFalse(
        bound.isUpperBound(
            list.instantiate(JavaTypes.INT_TYPE.toBoxedPrimitive()), new Substitution(x, copy)));
  }

  /**
   * A class with a type parameter bounded by its sibling, and an unbounded type parameter.
   *
   * @param <K> an unbounded type parameter
   * @param <V> a type parameter bounded by {@code K}
   * @param <W> an unbounded type parameter
   */
  @SuppressWarnings("unused")
  private static class CompoundReplacementBound<K, V extends K, W> {}

  /**
   * Under {@code {K := List<W>, W := String}}, the bound of {@code V} is {@code List<W>}, in which
   * {@code W} stands for itself, so {@code List<String>} is not within it. The substitution is
   * applied to the bound only once.
   */
  @Test
  public void testCompoundReplacementBoundAppliedOnce() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(CompoundReplacementBound.class).getTypeParameters();
    TypeVariable k = parameters.get(0);
    TypeVariable v = parameters.get(1);
    TypeVariable w = parameters.get(2);
    GenericClassType list = GenericClassType.forClass(List.class);
    Substitution substitution =
        new Substitution(k, list.instantiate(w)).withMapping(w, JavaTypes.STRING_TYPE);
    assertFalse(v.canBeInstantiatedBy(list.instantiate(JavaTypes.STRING_TYPE), substitution));
    assertTrue(
        v.canBeInstantiatedBy(JavaTypes.STRING_TYPE, new Substitution(k, JavaTypes.OBJECT_TYPE)));
  }

  /**
   * A class with a generic method.
   *
   * @param <U> an unbounded type parameter of the class
   */
  @SuppressWarnings("unused")
  private static class EnclosingParameter<U> {
    /**
     * A generic method.
     *
     * @param <S> an unbounded type parameter of the method
     */
    <S> void m() {}
  }

  /**
   * A type parameter of an enclosing class stands for itself under a substitution that instantiates
   * only a type parameter of a method, so {@code String} is not known to be within the bound {@code
   * U}.
   */
  @Test
  public void testEnclosingParameterIsFixedInLazyBound() throws NoSuchMethodException {
    TypeVariable u = GenericClassType.forClass(EnclosingParameter.class).getTypeParameters().get(0);
    TypeVariable s =
        TypeVariable.forType(
            EnclosingParameter.class.getDeclaredMethod("m").getTypeParameters()[0]);
    Substitution substitution = new Substitution(s, JavaTypes.STRING_TYPE);
    assertFalse(new LazyReferenceBound(u).isUpperBound(JavaTypes.STRING_TYPE, substitution));
    assertFalse(new EagerReferenceBound(u).isUpperBound(JavaTypes.STRING_TYPE, substitution));
  }

  /**
   * A class with a type parameter.
   *
   * @param <E> an unbounded type parameter
   */
  @SuppressWarnings("unused")
  private static class ParameterForCapture<E> {}

  /**
   * Under a substitution that maps only a capture variable {@code CAP} to a type parameter {@code
   * E}, {@code E} stands for itself in the bound {@code List<E>}, so {@code List<String>} is not
   * within it.
   */
  @Test
  public void testCaptureOnlySubstitutionKeepsReplacementFixed() {
    TypeVariable e =
        GenericClassType.forClass(ParameterForCapture.class).getTypeParameters().get(0);
    GenericClassType list = GenericClassType.forClass(List.class);
    InstantiatedType listOfWildcard =
        list.instantiate(new WildcardType(new EagerReferenceBound(JavaTypes.OBJECT_TYPE), true));
    TypeVariable capture =
        (TypeVariable)
            ((ReferenceArgument) listOfWildcard.applyCaptureConversion().getTypeArguments().get(0))
                .getReferenceType();
    ParameterBound bound = new EagerReferenceBound(list.instantiate(capture));
    assertFalse(
        bound.isUpperBound(list.instantiate(JavaTypes.STRING_TYPE), new Substitution(capture, e)));
  }

  /**
   * A generic interface.
   *
   * @param <X> the type parameter
   */
  @SuppressWarnings("unused")
  private interface SelfContaining<X> {}

  /**
   * A class whose supertype contains a wildcard bounded by the class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("unused")
  private static class SelfContainingImpl<T>
      implements SelfContaining<SelfContaining<? super SelfContainingImpl<T>>> {}

  /**
   * Checking that {@code SelfContainingImpl<String>} is a subtype of {@code SelfContaining<? super
   * SelfContainingImpl<String>>} checks the same subtyping again, which terminates and fails, as
   * javac rejects the subtype relationship. As a control, {@code SelfContainingImpl<String>} is a
   * subtype of {@code SelfContaining<?>}, as javac accepts.
   */
  @Test
  public void testSubtypingThatRepeatsItselfTerminates() {
    InstantiatedType implOfString =
        GenericClassType.forClass(SelfContainingImpl.class).instantiate(JavaTypes.STRING_TYPE);
    InstantiatedType containingSuperImpl =
        GenericClassType.forClass(SelfContaining.class)
            .instantiate(new WildcardType(new EagerReferenceBound(implOfString), false));
    assertFalse(Subtyping.isSubtypeOrEqual(implOfString, containingSuperImpl, Substitution.EMPTY));
    InstantiatedType containingAny =
        GenericClassType.forClass(SelfContaining.class)
            .instantiate(new WildcardType(new EagerReferenceBound(JavaTypes.OBJECT_TYPE), true));
    assertTrue(Subtyping.isSubtypeOrEqual(implOfString, containingAny, Substitution.EMPTY));
  }

  /**
   * A class whose second type parameter's bound mentions the first one twice.
   *
   * @param <K> a type parameter
   * @param <X> a type parameter bounded by {@code Map<K, K>}
   */
  static class RepeatedVariableBound<K, X extends Map<K, K>> {}

  /** A bound-to-bound comparison chooses one type for each occurrence of an unknown. */
  @Test
  public void testBoundComparisonChoosesOneTypePerUnknown() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(RepeatedVariableBound.class).getTypeParameters();
    TypeVariable k = parameters.get(0);
    TypeVariable x = parameters.get(1);
    GenericClassType map = GenericClassType.forClass(Map.class);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    InstantiatedType stringToInteger = map.instantiate(JavaTypes.STRING_TYPE, integerType);
    InstantiatedType stringToString = map.instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);
    Substitution substitution = new Substitution(x, stringToInteger);
    EagerReferenceBound bound = new EagerReferenceBound(map.instantiate(k, k));
    assertFalse(bound.isUpperBound(new EagerReferenceBound(stringToInteger), substitution));
    assertFalse(bound.isUpperBound(stringToInteger, substitution));
    assertTrue(bound.isUpperBound(new EagerReferenceBound(stringToString), substitution));
  }

  /**
   * A type whose supertype {@code Comparable} has a wildcard type argument.
   *
   * @param <T> a type parameter
   */
  interface Carrier<T> extends Comparable<Carrier<? extends CharSequence>> {}

  /** A subtype of {@code Carrier<String>}. */
  interface StringCarrier extends Carrier<String> {}

  /**
   * A class with a type parameter that has a recursive bound and another bounded by it.
   *
   * @param <K> a type parameter that is comparable to itself
   * @param <V> a type parameter bounded by {@code K}
   */
  static class ComparableChain<K extends Comparable<K>, V extends K> {}

  /**
   * A bound-to-bound comparison finds a supertype of the other bound that an unknown can be, as the
   * comparison with a type does: {@code K} can be {@code Carrier<? extends CharSequence>}, a
   * supertype of {@code StringCarrier}.
   */
  @Test
  public void testBoundComparisonFindsWildcardSupertype() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(ComparableChain.class).getTypeParameters();
    TypeVariable k = parameters.get(0);
    TypeVariable v = parameters.get(1);
    ReferenceType stringCarrier = ClassOrInterfaceType.forClass(StringCarrier.class);
    Substitution substitution = new Substitution(v, stringCarrier);
    EagerReferenceBound bound = new EagerReferenceBound(k);
    assertTrue(bound.isUpperBound(stringCarrier, substitution));
    assertTrue(bound.isUpperBound(new EagerReferenceBound(stringCarrier), substitution));
  }

  /**
   * A class whose type parameter has a recursive bound.
   *
   * @param <T> a type parameter that is comparable to itself
   */
  abstract static class SelfComparableHolder<T extends Comparable<T>> {
    /**
     * Has a parameter whose type argument is a wildcard whose lower bound mentions {@code T}.
     *
     * @param list a list
     */
    abstract void superListOfT(List<? super List<T>> list);
  }

  /**
   * A type is a subtype of a capture variable whose lower bound is that type, even if the lower
   * bound is lazy.
   */
  @Test
  public void testCaptureWithLazyLowerBound() throws NoSuchMethodException {
    java.lang.reflect.Type wildcard =
        ((java.lang.reflect.ParameterizedType)
                SelfComparableHolder.class.getDeclaredMethod("superListOfT", List.class)
                    .getGenericParameterTypes()[0])
            .getActualTypeArguments()[0];
    CaptureTypeVariable capture = new CaptureTypeVariable(WildcardArgument.forType(wildcard));
    assertTrue(capture.getLowerTypeBound() instanceof LazyParameterBound);
    TypeVariable t =
        GenericClassType.forClass(SelfComparableHolder.class).getTypeParameters().get(0);
    ReferenceType listOfT = GenericClassType.forClass(List.class).instantiate(t);
    assertTrue(listOfT.isSubtypeOfOrEqualTo(capture));
    assertTrue(
        new EagerReferenceBound(capture)
            .hasLowerBound(new EagerReferenceBound(listOfT), Substitution.EMPTY));
  }
}
