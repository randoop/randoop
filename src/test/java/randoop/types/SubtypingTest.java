package randoop.types;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/** Tests {@link Subtyping}. */
public class SubtypingTest {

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
   * A generic class with a non-generic member class.
   *
   * @param <T> the type parameter
   */
  static class Outer<T> {
    /** A non-generic member class of a generic class. */
    class Inner {}
  }

  /**
   * A subclass of a member class whose owner type argument is a bounded type parameter.
   *
   * @param <N> a type parameter bounded by {@code Number}
   */
  static class NumberChild<N extends Number> extends Outer<N>.Inner {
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
   * A class with fields whose types are member classes of parameterizations of {@link
   * TripleOuter}.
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
   * TripleOuter<X, X, ?>.Plain} as containment compares {@code Xcopy} with {@code X}.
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
    assertTrue(Subtyping.isSubtypeOrEqual(withCopy, repeated, Substitution.EMPTY));
  }
}
