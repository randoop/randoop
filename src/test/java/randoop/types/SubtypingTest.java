package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import org.junit.Test;

/** Tests {@link Subtyping} and the supertypes of member classes of parameterized types. */
public class SubtypingTest {

  /**
   * A generic class with member classes.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings({"ClassCanBeStatic", "serial"})
  static class Outer<T> {
    /**
     * A generic member class.
     *
     * @param <X> the type parameter
     */
    class A<X> {}

    /**
     * Another generic member class, unrelated to {@link A}.
     *
     * @param <X> the type parameter
     */
    class B<X> {}

    /** A non-generic member class whose supertypes mention the type parameter {@code T}. */
    abstract class Inner extends ArrayList<T> implements Supplier<T> {}
  }

  /** Fields whose types are used in tests. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class FieldTypes {
    /** A member class of a parameterized type, with a wildcard type argument. */
    Outer<String>.B<?> bOfWildcard;

    /** A non-generic member class of a parameterized type. */
    Outer<String>.Inner innerOfString;

    /** A list of a member class whose enclosing type is {@code Outer<Integer>}. */
    List<Outer<Integer>.A<Long>> listOfIntegerA;

    /** A list of a member class whose enclosing type is {@code Outer<Number>}. */
    List<Outer<Number>.A<Long>> listOfNumberA;

    /** A list whose type argument is an unbounded wildcard. */
    List<?> listOfUnbounded;

    /** A list whose type argument is a wildcard bounded below by {@code Number}. */
    List<? super Number> listOfSuperNumber;

    /** A list whose type argument is a wildcard bounded below by {@code Integer}. */
    List<? super Integer> listOfSuperInteger;
  }

  /**
   * Returns the type of the given field of {@link FieldTypes}.
   *
   * @param fieldName the name of the field
   * @return the type of the field
   * @throws NoSuchFieldException if there is no such field
   */
  private static ClassOrInterfaceType fieldType(String fieldName) throws NoSuchFieldException {
    return ClassOrInterfaceType.forType(
        FieldTypes.class.getDeclaredField(fieldName).getGenericType());
  }

  @Test
  public void testGenericClassIsSubtypeOfWildcardInstantiation() {
    GenericClassType comparable = JavaTypes.COMPARABLE_TYPE;
    TypeArgument wildcard =
        new WildcardArgument(
            new WildcardType(new EagerReferenceBound(JavaTypes.OBJECT_TYPE), true));
    InstantiatedType comparableOfWildcard =
        new InstantiatedType(comparable, Collections.singletonList(wildcard));
    // Comparable<E> is a subtype of Comparable<?>.
    assertTrue(Subtyping.isSubtypeOrEqual(comparable, comparableOfWildcard));
  }

  @Test
  public void testUnrelatedMemberClassesAreNotSubtypes() throws NoSuchFieldException {
    GenericClassType aType = (GenericClassType) ClassOrInterfaceType.forClass(Outer.A.class);
    InstantiatedType aOfStringInteger =
        aType.instantiate(JavaTypes.STRING_TYPE, JavaTypes.INT_TYPE.toBoxedPrimitive());
    ClassOrInterfaceType bOfWildcard = fieldType("bOfWildcard");
    assertTrue(bOfWildcard instanceof InstantiatedType);
    // Outer<String>.A<Integer> is not a subtype of Outer<String>.B<?>, though the enclosing types
    // are the same and ? contains Integer.
    assertFalse(Subtyping.isSubtypeOrEqual(aOfStringInteger, bOfWildcard));
  }

  @Test
  public void testSupertypesOfMemberOfParameterizedType() throws NoSuchFieldException {
    ClassOrInterfaceType innerOfString = fieldType("innerOfString");
    assertEquals(
        GenericClassType.forClass(ArrayList.class).instantiate(JavaTypes.STRING_TYPE),
        innerOfString.getSuperclass());
    assertEquals(
        GenericClassType.forClass(Supplier.class).instantiate(JavaTypes.STRING_TYPE),
        innerOfString.getInterfaces().get(0));
  }

  @Test
  public void testNonWildcardArgumentComparesEnclosingTypes() throws NoSuchFieldException {
    ClassOrInterfaceType listOfIntegerA = fieldType("listOfIntegerA");
    ClassOrInterfaceType listOfNumberA = fieldType("listOfNumberA");
    assertTrue(listOfIntegerA.isSubtypeOfOrEqualTo(listOfIntegerA));
    // Outer<Integer>.A<Long> and Outer<Number>.A<Long> are different types.
    assertFalse(listOfIntegerA.isSubtypeOfOrEqualTo(listOfNumberA));
    assertFalse(listOfNumberA.isSubtypeOfOrEqualTo(listOfIntegerA));
  }

  @Test
  public void testContainmentOfLowerBoundedWildcards() throws NoSuchFieldException {
    ClassOrInterfaceType listOfUnbounded = fieldType("listOfUnbounded");
    ClassOrInterfaceType listOfSuperNumber = fieldType("listOfSuperNumber");
    ClassOrInterfaceType listOfSuperInteger = fieldType("listOfSuperInteger");
    // ? contains ? super Number, but not the reverse.
    assertTrue(listOfSuperNumber.isSubtypeOfOrEqualTo(listOfUnbounded));
    assertFalse(listOfUnbounded.isSubtypeOfOrEqualTo(listOfSuperNumber));
    // ? super Integer contains ? super Number, but not the reverse.
    assertTrue(listOfSuperNumber.isSubtypeOfOrEqualTo(listOfSuperInteger));
    assertFalse(listOfSuperInteger.isSubtypeOfOrEqualTo(listOfSuperNumber));
  }

  /** The type {@code Integer}. */
  private static final ReferenceType integerType = ReferenceType.forClass(Integer.class);

  /**
   * Returns the Randoop type of the given field.
   *
   * @param c the class that declares the field
   * @param fieldName the name of the field
   * @return the type of the field
   */
  private static ReferenceType fieldType(Class<?> c, String fieldName) {
    try {
      return (ReferenceType) Type.forType(c.getDeclaredField(fieldName).getGenericType());
    } catch (NoSuchFieldException e) {
      throw new Error(e);
    }
  }

  /** Fields whose types have no type variables. */
  @SuppressWarnings("unused")
  private static class Fields {
    /** A comparable of a lower-bounded wildcard. */
    Comparable<? super List<String>> superListOfString;

    /** A comparable of a lower-bounded wildcard. */
    Comparable<? super String> superString;

    /** A list of a pair whose second type argument is a lower-bounded wildcard. */
    List<Pair<String, ? super String[]>> pairList;

    /** A member class whose owner type has an upper-bounded wildcard. */
    Outer<? extends Number>.Inner extendsNumberInner;

    /** A member class whose owner type has an upper-bounded wildcard. */
    Outer<? extends Integer>.Inner extendsIntegerInner;

    /** A subclass of a member class, with a wildcard type argument. */
    NumberChild<?> wildcardChild;
  }

  /**
   * A class whose third type parameter is bounded by a list of the first.
   *
   * @param <X> an unbounded type parameter
   * @param <S> an unbounded type parameter
   * @param <Z> a type parameter bounded by {@code List<X>}
   */
  @SuppressWarnings("unused")
  private static class UpperBoundMentionsX<X, S, Z extends List<X>> {
    /** A comparable of a wildcard whose lower bound is {@code Z}. */
    Comparable<? super Z> superZ;
  }

  /**
   * Under a substitution in which {@code X} is an unknown and {@code Z extends List<X>} stands for
   * itself, the capture of {@code ? super List<String>} is contained by {@code ? super Z}: choosing
   * {@code String} for {@code X} makes {@code Z} a subtype of {@code List<String>}, the lower bound
   * of the capture variable.
   */
  @Test
  public void testFixedVariableWhoseUpperBoundMentionsUnknown() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(UpperBoundMentionsX.class).getTypeParameters();
    TypeVariable x = parameters.get(0);
    TypeVariable s = parameters.get(1);
    Substitution xIsUnknown = new Substitution(Arrays.asList(x, s), x, integerType);
    assertTrue(xIsUnknown.isUnknown(x));
    ReferenceType superZ = fieldType(UpperBoundMentionsX.class, "superZ");
    ReferenceType superListOfString = fieldType(Fields.class, "superListOfString");
    assertTrue(Subtyping.isSubtypeOrEqual(superListOfString, superZ, xIsUnknown));
    // No choice of X makes List<X> a subtype of String.
    ReferenceType superString = fieldType(Fields.class, "superString");
    assertFalse(Subtyping.isSubtypeOrEqual(superString, superZ, xIsUnknown));
    // With no unknowns, X stands for itself, so Z is not a subtype of List<String>.
    assertFalse(Subtyping.isSubtypeOrEqual(superListOfString, superZ, Substitution.EMPTY));
  }

  /**
   * A generic interface with two type parameters.
   *
   * @param <P> the first type parameter
   * @param <Q> the second type parameter
   */
  interface Pair<P, Q> {}

  /**
   * A class that implements {@code Pair<A, B[]>}.
   *
   * @param <A> the first type parameter
   * @param <B> the type parameter whose array type is the second type argument of the pair
   */
  private static class PairOfArray<A, B> implements Pair<A, B[]> {}

  /**
   * A class whose fields have lists of lower-bounded wildcards whose bounds mention {@code X}.
   *
   * @param <X> a type parameter
   * @param <Y> another type parameter
   */
  @SuppressWarnings("unused")
  private static class PairHolder<X, Y> {
    /** A list of a wildcard whose lower bound has a capturable wildcard. */
    List<? super PairOfArray<X, ? super String>> superStringPair;

    /** A list of a wildcard whose lower bound has a capturable wildcard. */
    List<? super PairOfArray<X, ? super Integer>> superIntegerPair;

    /** A list of a wildcard whose lower bound has a capturable wildcard and no type variable. */
    List<? super PairOfArray<String, ? super String>> stringPair;
  }

  /**
   * {@code PairOfArray<X, ? super String>}, where {@code X} is an unknown, can be a subtype of
   * {@code Pair<String, ? super String[]>}: choosing {@code String} for {@code X}, and capturing
   * the wildcard as {@code CAP super String}, gives {@code Pair<String, CAP[]>}, and {@code
   * String[]} is a subtype of {@code CAP[]}. The capture of {@code ? super Integer} does not give
   * such a subtype.
   */
  @Test
  public void testUnknownInTypeWithWildcardIsCapturedBeforeFindingSupertype() {
    List<TypeVariable> parameters = GenericClassType.forClass(PairHolder.class).getTypeParameters();
    TypeVariable x = parameters.get(0);
    TypeVariable y = parameters.get(1);
    Substitution xIsUnknown = new Substitution(Arrays.asList(x, y), x, integerType);
    assertTrue(xIsUnknown.isUnknown(x));
    ReferenceType pairList = fieldType(Fields.class, "pairList");
    assertTrue(
        Subtyping.isSubtypeOrEqual(
            pairList, fieldType(PairHolder.class, "superStringPair"), xIsUnknown));
    assertTrue(
        Subtyping.isSubtypeOrEqual(
            pairList, fieldType(PairHolder.class, "stringPair"), xIsUnknown));
    assertFalse(
        Subtyping.isSubtypeOrEqual(
            pairList, fieldType(PairHolder.class, "superIntegerPair"), xIsUnknown));
  }

  /**
   * A subclass of a member class whose owner type argument is a bounded type parameter. It is
   * abstract because {@link Outer.Inner} is.
   *
   * @param <N> a type parameter bounded by {@code Number}
   */
  @SuppressWarnings("serial")
  abstract static class NumberChild<N extends Number> extends Outer<N>.Inner {
    /**
     * Creates a NumberChild.
     *
     * @param outer an enclosing instance for the superclass
     */
    NumberChild(Outer<N> outer) {
      outer.super();
    }
  }

  /**
   * {@code NumberChild<?>} is a subtype of {@code Outer<? extends Number>.Inner}: its capture is
   * {@code NumberChild<CAP>}, where {@code CAP extends Number}, whose superclass is {@code
   * Outer<CAP>.Inner}. It is not a subtype of {@code Outer<? extends Integer>.Inner}.
   */
  @Test
  public void testMemberClassSupertypeOfCapture() {
    ReferenceType wildcardChild = fieldType(Fields.class, "wildcardChild");
    assertTrue(
        Subtyping.isSubtypeOrEqual(
            wildcardChild, fieldType(Fields.class, "extendsNumberInner"), Substitution.EMPTY));
    assertFalse(
        Subtyping.isSubtypeOrEqual(
            wildcardChild, fieldType(Fields.class, "extendsIntegerInner"), Substitution.EMPTY));
  }

  /**
   * A class whose first type parameter is bounded by {@code Number}.
   *
   * @param <N> a type parameter bounded by {@code Number}
   * @param <V> an unbounded type parameter
   */
  @SuppressWarnings("unused")
  private static class Bounded<N extends Number, V> {}

  /**
   * A class with fields whose types are parameterizations of {@link Bounded}.
   *
   * @param <X> a type parameter
   * @param <Y> another type parameter
   */
  @SuppressWarnings("unused")
  private static class BoundedHolder<X, Y> {
    /** A {@link Bounded} with an unbounded wildcard and a type variable. */
    Bounded<?, X> wildcardOfX;

    /** A {@link Bounded} with no type variables. */
    Bounded<? extends Number, String> numberString;

    /** A {@link Bounded} with no type variables. */
    Bounded<? extends Integer, String> integerString;
  }

  /**
   * For an unknown {@code X}, {@code Bounded<?, X>} can be a subtype of {@code Bounded<? extends
   * Number, String>}, by choosing {@code String} for {@code X}: the capture of {@code ?} has the
   * declared bound {@code Number} of the type parameter. It cannot be a subtype of {@code Bounded<?
   * extends Integer, String>}.
   */
  @Test
  public void testSameClassComparisonUsesDeclaredBoundOfCapture() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(BoundedHolder.class).getTypeParameters();
    TypeVariable x = parameters.get(0);
    TypeVariable y = parameters.get(1);
    Substitution xIsUnknown = new Substitution(Arrays.asList(x, y), x, integerType);
    assertTrue(xIsUnknown.isUnknown(x));
    ReferenceType wildcardOfX = fieldType(BoundedHolder.class, "wildcardOfX");
    assertTrue(
        Subtyping.canBeSubtypeOrEqual(
            wildcardOfX, fieldType(BoundedHolder.class, "numberString"), xIsUnknown));
    assertFalse(
        Subtyping.canBeSubtypeOrEqual(
            wildcardOfX, fieldType(BoundedHolder.class, "integerString"), xIsUnknown));
  }

  /**
   * A generic class with three type parameters and a non-generic member class.
   *
   * @param <A> the first type parameter
   * @param <B> the second type parameter
   * @param <C> the third type parameter
   */
  static class TripleOuter<A, B, C> {
    /** A non-generic member class of a generic class. */
    class Plain {}
  }

  /**
   * A class with fields whose types are member classes of parameterizations of {@link TripleOuter}.
   *
   * @param <X> a type parameter
   * @param <Y> another type parameter
   */
  @SuppressWarnings("unused")
  private static class TripleHolder<X, Y> {
    /** A member class whose owner type has a repeated type variable. */
    TripleOuter<X, X, ?>.Plain repeated;

    /** A member class whose owner type has no type variables. */
    TripleOuter<String, Integer, String>.Plain stringIntegerString;

    /** A member class whose owner type has no type variables. */
    TripleOuter<String, String, Integer>.Plain stringStringInteger;
  }

  /**
   * An unknown that occurs more than once in the owner type of a member class must stand for one
   * type. A type variable that is not an unknown stands for itself, and containment alone compares
   * it: for {@code X} and a copy {@code Xcopy} of it with other bounds, under the empty
   * substitution, {@code TripleOuter<X, Xcopy, String>.Plain} is compared with {@code
   * TripleOuter<X, X, ?>.Plain} as containment compares {@code Xcopy} with {@code X}. {@code X}
   * contains only itself, and {@code Xcopy} is another type, so the result is false.
   */
  @Test
  public void testRepeatedOwnerVariableConsistencyOnlyForUnknowns() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(TripleHolder.class).getTypeParameters();
    TypeVariable x = parameters.get(0);
    TypeVariable y = parameters.get(1);
    Substitution xIsUnknown = new Substitution(Arrays.asList(x, y), x, integerType);
    ReferenceType repeated = fieldType(TripleHolder.class, "repeated");
    assertFalse(
        Subtyping.isSubtypeOrEqual(
            fieldType(TripleHolder.class, "stringIntegerString"), repeated, xIsUnknown));
    assertTrue(
        Subtyping.isSubtypeOrEqual(
            fieldType(TripleHolder.class, "stringStringInteger"), repeated, xIsUnknown));

    TypeVariable xCopy =
        x.createCopyWithBounds(x.getLowerTypeBound(), new EagerReferenceBound(integerType));
    ClassOrInterfaceType plain = ClassOrInterfaceType.forClass(TripleOuter.Plain.class);
    ClassOrInterfaceType withCopy =
        plain.substitute(
            new Substitution(plain.getTypeParameters(), x, xCopy, JavaTypes.STRING_TYPE));
    assertFalse(
        Subtyping.contains(
            TypeArgument.forType(x), TypeArgument.forType(xCopy), Substitution.EMPTY));
    assertFalse(Subtyping.isSubtypeOrEqual(withCopy, repeated, Substitution.EMPTY));
  }

  /** A class whose type parameters form a long chain of bounds, ending in {@code Number}. */
  @SuppressWarnings("unused")
  private static class BoundChain<
      T00 extends T01,
      T01 extends T02,
      T02 extends T03,
      T03 extends T04,
      T04 extends T05,
      T05 extends T06,
      T06 extends T07,
      T07 extends T08,
      T08 extends T09,
      T09 extends T10,
      T10 extends T11,
      T11 extends T12,
      T12 extends T13,
      T13 extends T14,
      T14 extends T15,
      T15 extends T16,
      T16 extends T17,
      T17 extends T18,
      T18 extends T19,
      T19 extends T20,
      T20 extends T21,
      T21 extends T22,
      T22 extends T23,
      T23 extends T24,
      T24 extends T25,
      T25 extends T26,
      T26 extends T27,
      T27 extends T28,
      T28 extends T29,
      T29 extends T30,
      T30 extends T31,
      T31 extends T32,
      T32 extends T33,
      T33 extends T34,
      T34 extends T35,
      T35 extends T36,
      T36 extends T37,
      T37 extends T38,
      T38 extends T39,
      T39 extends T40,
      T40 extends T41,
      T41 extends T42,
      T42 extends T43,
      T43 extends T44,
      T44 extends T45,
      T45 extends T46,
      T46 extends T47,
      T47 extends T48,
      T48 extends T49,
      T49 extends T50,
      T50 extends T51,
      T51 extends T52,
      T52 extends T53,
      T53 extends T54,
      T54 extends T55,
      T55 extends T56,
      T56 extends T57,
      T57 extends T58,
      T58 extends T59,
      T59 extends Number> {}

  /**
   * A finite chain of type-variable bounds is traversed to its end, however long it is: the limit
   * on nested queries, which ensures termination for expansive declarations, does not apply to it.
   */
  @Test
  public void testLongBoundChain() {
    List<TypeVariable> parameters = GenericClassType.forClass(BoundChain.class).getTypeParameters();
    TypeVariable first = parameters.get(0);
    ReferenceType numberType = ReferenceType.forClass(Number.class);
    assertTrue(Subtyping.isSubtypeOrEqual(first, numberType));
    assertTrue(Subtyping.isSubtypeOrEqual(first, parameters.get(parameters.size() - 1)));
    assertFalse(Subtyping.isSubtypeOrEqual(first, integerType));
  }

  /**
   * Deeply nested wildcards are compared to the end, however deeply they are nested: the limit on
   * nested queries, which ensures termination for expansive declarations, does not apply to the
   * comparison of a type argument with the bound of a wildcard, which compares smaller types. So
   * {@code List<List<...<String>...>>} is a subtype of {@code List<? extends List<? extends
   * ...<Object>...>>}, but not of {@code List<? extends List<? extends ...<Integer>...>>}.
   */
  @Test
  public void testDeeplyNestedWildcards() {
    GenericClassType listType = GenericClassType.forClass(List.class);
    ReferenceType strings = JavaTypes.STRING_TYPE;
    ReferenceType objects = JavaTypes.OBJECT_TYPE;
    ReferenceType integers = integerType;
    for (int i = 0; i < 60; i++) {
      strings = listType.instantiate(strings);
      objects = listType.instantiate(new WildcardType(new EagerReferenceBound(objects), true));
      integers = listType.instantiate(new WildcardType(new EagerReferenceBound(integers), true));
    }
    assertTrue(Subtyping.isSubtypeOrEqual(strings, objects));
    assertFalse(Subtyping.isSubtypeOrEqual(strings, integers));
  }
}
