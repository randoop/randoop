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
}
