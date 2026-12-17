package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

/**
 * Tests a non-generic member class of a parameterized type, such as {@code Outer<String>.Inner}.
 * Such a type is parameterized (through its enclosing type), but it is a {@link
 * NonParameterizedType}, not an {@link InstantiatedType}.
 */
public class MemberClassOfParameterizedTypeTest {

  /**
   * A generic class with non-generic member classes.
   *
   * @param <T> the type parameter
   */
  static class Outer<T> {
    /** A non-generic member class of a generic class. */
    class Inner {}

    /** Another non-generic member class of a generic class. */
    class Other {}

    /** A non-generic member class of a generic class, whose superclass is a member class. */
    class InnerSub extends Inner {}

    /**
     * A non-generic member class of a generic class, whose superclass is a member class of a
     * parameterized type.
     */
    class StringInnerSub extends Outer<String>.Inner {
      /**
       * Creates a StringInnerSub.
       *
       * @param outer an enclosing instance for the superclass
       */
      StringInnerSub(Outer<String> outer) {
        outer.super();
      }
    }

    /**
     * A generic member class of a generic class.
     *
     * @param <V> the type parameter
     */
    class GenericInner<V> {}

    /**
     * A generic member class of a generic class.
     *
     * @param <G> the type parameter
     */
    class GenericMember<G> {}

    /** A non-generic member class of a generic class, which has a generic member class. */
    class Middle {
      /**
       * A generic member class of a non-generic member class of a generic class.
       *
       * @param <I> the type parameter
       */
      class GenericInner<I> {}
    }

    /**
     * Never returns normally. Its return type is {@code Outer<T>.Middle.GenericInner<String>},
     * where {@code T} is the type parameter of {@code Outer}.
     *
     * @return never returns
     */
    Middle.GenericInner<String> genericInnerOfString() {
      throw new UnsupportedOperationException();
    }

    /** A non-generic member class whose interface uses the type parameter of the generic class. */
    @SuppressWarnings("ComparableType")
    abstract class ComparableInner implements Comparable<T> {}
  }

  /**
   * A generic class whose type parameter has a bound, with a non-generic member class.
   *
   * @param <N> the type parameter
   */
  static class NumberOuter<N extends Number> {
    /** A non-generic member class of a generic class. */
    class Inner {}
  }

  /**
   * A class whose type parameter's bound is a generic member class whose owner type and type
   * argument contain the type parameter.
   *
   * @param <T> the type parameter
   */
  static class GenericMemberBound<T extends Outer<T>.GenericInner<T>> {}

  /**
   * A class whose type parameter's bound is a generic member class whose owner type, but not its
   * type argument, contains the type parameter.
   *
   * @param <T> the type parameter
   */
  static class OwnerOnlyBound<T extends Outer<T>.GenericInner<String>> {}

  /**
   * A generic subclass of a member class of a parameterized type.
   *
   * @param <U> the type parameter
   */
  static class Sub<U> extends Outer<String>.Inner {
    /**
     * Creates a Sub.
     *
     * @param outer an enclosing instance for the superclass
     */
    Sub(Outer<String> outer) {
      outer.super();
    }
  }

  /**
   * A generic subclass of a generic member class of a parameterized type.
   *
   * @param <X> the type parameter
   */
  static class GenericMemberSub<X> extends Outer<String>.GenericMember<Integer> {
    /**
     * Creates a GenericMemberSub.
     *
     * @param outer an enclosing instance for the superclass
     */
    GenericMemberSub(Outer<String> outer) {
      outer.super();
    }
  }

  /**
   * A class whose type parameter is bounded by {@code CharSequence}.
   *
   * @param <K> the type parameter
   */
  static class CharSequenceHolder<K extends CharSequence> {}

  /**
   * A class whose type parameter is unbounded.
   *
   * @param <K> the type parameter
   */
  static class UnboundedHolder<K> {}

  /** A non-generic subclass of a member class of a parameterized type. */
  static class NonGenericSub extends Outer<String>.Inner {
    /**
     * Creates a NonGenericSub.
     *
     * @param outer an enclosing instance for the superclass
     */
    NonGenericSub(Outer<String> outer) {
      outer.super();
    }
  }

  /**
   * A generic class with a non-generic member class that implements two interfaces that mention the
   * type parameter.
   *
   * @param <T> the type parameter
   */
  static class TwoInterfacesOuter<T> {
    /** A member class whose two interfaces have the type argument {@code T}. */
    abstract class Both implements java.util.function.Supplier<T>, Comparable<T> {}
  }

  /**
   * A generic subclass of a non-generic class, {@link NonGenericSub}, that extends a member class
   * of a parameterized type. The erasure of its superclass {@link NonGenericSub} is {@link
   * NonGenericSub} itself, whose superclass is {@code Outer<String>.Inner}. The raw type inherits
   * {@code Outer<String>.Inner} through {@link NonGenericSub}, whose supertypes are not erased.
   *
   * @param <X> the type parameter
   */
  @SuppressWarnings("UnusedTypeParameter") // only the type is of interest
  static class GenericSubOfNonGenericSub<X> extends NonGenericSub {
    /**
     * Creates a GenericSubOfNonGenericSub.
     *
     * @param outer an enclosing instance for the superclass
     */
    GenericSubOfNonGenericSub(Outer<String> outer) {
      super(outer);
    }
  }

  /** Methods whose return types are used in the tests. */
  @SuppressWarnings("unused")
  abstract static class TypeHolder {
    abstract Outer<String>.Inner innerType();

    abstract Outer<Integer>.Inner integerInnerType();

    abstract Outer<? extends Number>.Inner numberWildcardInnerType();

    abstract NumberOuter<? extends Number>.Inner numberOuterWildcardInnerType();

    abstract Outer<String>.Other otherType();

    abstract Sub<Integer> subType();

    abstract Outer<?>.Inner wildcardOwnerInnerType();

    abstract Outer<Integer>.Inner integerOwnerInnerType();

    abstract List<Integer> integerList();

    abstract Outer<?>.Inner unboundedWildcardInnerType();

    abstract Outer<String>.GenericInner<String> stringGenericInnerType();

    abstract List<? extends Outer<String>.Inner> innerUpperWildcardList();

    abstract List<? super Outer<String>.Inner> innerLowerWildcardList();

    abstract TwoInterfacesOuter<?>.Both wildcardBoth();

    abstract java.util.function.Supplier<?> wildcardSupplier();

    abstract Comparable<?> wildcardComparable();

    abstract Outer<? super Integer>.Inner superIntegerInnerType();

    abstract Outer<?>.Inner wildcardInnerType();

    abstract Outer<? extends CharSequence>.Inner charSequenceInnerType();

    abstract Outer<? extends Number>.Inner numberInnerType();

    abstract List<? extends Outer<?>.Inner> wildcardInnerUpperWildcardList();

    abstract Outer<?>.ComparableInner wildcardComparableInnerType();

    abstract Outer<Long>.Inner longInnerType();
  }

  /**
   * A class with a method whose return type is a member class of a parameterized type that mentions
   * a type parameter of the class.
   *
   * @param <U> a type parameter
   * @param <S> a sibling of {@code U}
   */
  @SuppressWarnings("unused")
  abstract static class SiblingHolder<U, S> {
    abstract Outer<U>.Inner siblingInner();
  }

  /**
   * Returns the Randoop type for the return type of the given method of {@link TypeHolder}.
   *
   * @param methodName a method name of {@link TypeHolder}, such as {@code "innerType"}
   * @return the return type of the method
   * @throws NoSuchMethodException if {@link TypeHolder} has no method named {@code methodName}
   */
  private static ReferenceType returnType(String methodName) throws NoSuchMethodException {
    return (ReferenceType)
        Type.forType(TypeHolder.class.getDeclaredMethod(methodName).getGenericReturnType());
  }

  /**
   * Returns the type {@code Outer<String>.C} for the given member class {@code C} of {@link Outer}.
   * {@link Type#forType} preserves the parameterized owner type {@code Outer<String>} when it
   * converts the reflection type {@code Outer<String>.C}; this method instead constructs the same
   * type by substitution into {@code Outer<T>.C}, so that tests can exercise that path separately.
   *
   * @param memberClass a non-generic member class of {@link Outer}
   * @return the member class, with {@code Outer<String>} as its enclosing type
   */
  private static ClassOrInterfaceType memberOfOuterOfString(Class<?> memberClass) {
    ClassOrInterfaceType genericMember = ClassOrInterfaceType.forClass(memberClass);
    return genericMember.substitute(
        new Substitution(genericMember.getTypeParameters(), JavaTypes.STRING_TYPE));
  }

  @Test
  public void testEagerBoundOfMemberClassOfParameterizedType() throws NoSuchMethodException {
    ReferenceType inner = returnType("innerType");
    ReferenceType sub = returnType("subType");
    Substitution empty = Substitution.EMPTY;

    EagerReferenceBound innerBound = new EagerReferenceBound(inner);
    assertTrue(innerBound.isUpperBound(sub, empty));
    assertTrue(innerBound.isUpperBound(inner, empty));
    assertFalse(innerBound.isUpperBound(returnType("integerList"), empty));

    EagerReferenceBound subBound = new EagerReferenceBound(sub);
    assertTrue(subBound.isLowerBound(inner, empty));
    assertFalse(subBound.isLowerBound(returnType("otherType"), empty));
  }

  /**
   * A generic subclass of a member class of a parameterized type is a subtype of that member class
   * of each type whose type arguments contain those of the enclosing type, and so is an array of
   * it.
   */
  @Test
  public void testGenericSubclassSubtypeOfMemberClassWithWildcardOwner()
      throws NoSuchMethodException {
    ReferenceType sub = returnType("subType");
    ReferenceType charSequenceInner = returnType("charSequenceInnerType");
    ReferenceType numberInner = returnType("numberInnerType");
    assertTrue(sub.isSubtypeOfOrEqualTo(returnType("innerType")));
    assertTrue(sub.isSubtypeOfOrEqualTo(charSequenceInner));
    assertFalse(sub.isSubtypeOfOrEqualTo(numberInner));
    assertTrue(
        ArrayType.ofComponentType(sub)
            .isSubtypeOfOrEqualTo(ArrayType.ofComponentType(charSequenceInner)));
    assertFalse(
        ArrayType.ofComponentType(sub)
            .isSubtypeOfOrEqualTo(ArrayType.ofComponentType(numberInner)));
  }

  /**
   * The generic form {@code Sub<U>} of a class that extends {@code Outer<String>.Inner} is within
   * the bound {@code Outer<String>.Inner}, but not within {@code Outer<Integer>.Inner}.
   */
  @Test
  public void testEagerBoundOfGenericSubclassOfMemberClass() throws NoSuchMethodException {
    ClassOrInterfaceType genericSub = ClassOrInterfaceType.forClass(Sub.class);
    assertTrue(genericSub instanceof GenericClassType);
    Substitution empty = Substitution.EMPTY;
    assertTrue(new EagerReferenceBound(returnType("innerType")).isUpperBound(genericSub, empty));
    ClassOrInterfaceType genericInner = ClassOrInterfaceType.forClass(Outer.Inner.class);
    ClassOrInterfaceType integerInner =
        genericInner.substitute(
            new Substitution(
                genericInner.getTypeParameters(), ReferenceType.forClass(Integer.class)));
    assertEquals(returnType("integerInnerType"), integerInner);
    assertFalse(new EagerReferenceBound(integerInner).isUpperBound(genericSub, empty));
  }

  /**
   * Returns the type argument of the return type of the given method of {@link TypeHolder}.
   *
   * @param methodName the method name
   * @return the type argument of the return type of the method
   * @throws NoSuchMethodException if {@link TypeHolder} has no method named {@code methodName}
   */
  private static TypeArgument typeArgument(String methodName) throws NoSuchMethodException {
    return ((InstantiatedType) returnType(methodName)).getTypeArguments().get(0);
  }

  @Test
  public void testWildcardBoundedByMemberClassOfParameterizedType() throws NoSuchMethodException {
    TypeArgument inner = TypeArgument.forType(returnType("innerType"));
    TypeArgument sub = TypeArgument.forType(returnType("subType"));
    TypeArgument other = TypeArgument.forType(returnType("otherType"));
    TypeArgument integerInner = TypeArgument.forType(returnType("integerInnerType"));

    TypeArgument upper = typeArgument("innerUpperWildcardList");
    assertTrue(upper.contains(inner));
    assertTrue(upper.contains(sub));
    assertFalse(upper.contains(other));
    assertFalse(upper.contains(integerInner));

    TypeArgument lower = typeArgument("innerLowerWildcardList");
    assertTrue(lower.contains(inner));
    assertFalse(lower.contains(sub));
    assertFalse(lower.contains(other));
    assertFalse(lower.contains(integerInner));
  }

  /** The conversion of a member class of a parameterized type preserves the owner type. */
  @Test
  public void testOwnerTypeIsPreserved() throws NoSuchMethodException {
    ReferenceType inner = returnType("innerType");
    ReferenceType integerInner = returnType("integerInnerType");
    assertNotEquals(inner, integerInner);
    assertFalse(inner.isSubtypeOfOrEqualTo(integerInner));
    assertFalse(integerInner.isSubtypeOfOrEqualTo(inner));
    assertFalse(returnType("subType").isSubtypeOfOrEqualTo(integerInner));
    assertTrue(returnType("subType").isSubtypeOfOrEqualTo(inner));
  }

  /**
   * A member class whose owner type's type argument is contained by that of another owner type is a
   * subtype of the member class of the other owner type.
   */
  @Test
  public void testOwnerTypeArgumentContainment() throws NoSuchMethodException {
    ReferenceType charSequenceInner = returnType("charSequenceInnerType");
    assertTrue(returnType("innerType").isSubtypeOfOrEqualTo(charSequenceInner));
    assertTrue(returnType("subType").isSubtypeOfOrEqualTo(charSequenceInner));
    assertFalse(returnType("integerInnerType").isSubtypeOfOrEqualTo(charSequenceInner));
    assertFalse(charSequenceInner.isSubtypeOfOrEqualTo(returnType("innerType")));
    assertFalse(returnType("otherType").isSubtypeOfOrEqualTo(charSequenceInner));
  }

  @Test
  public void testEagerBoundRejectsRawSubclassOfMemberClass() throws NoSuchMethodException {
    ReferenceType sub = returnType("subType");
    ReferenceType wildcardInner = returnType("wildcardInnerType");
    ReferenceType rawSub = NonParameterizedType.forClass(Sub.class);
    Substitution empty = Substitution.EMPTY;

    EagerReferenceBound wildcardInnerBound = new EagerReferenceBound(wildcardInner);
    assertTrue(wildcardInnerBound.isUpperBound(sub, empty));
    // Raw Sub is assignable to Outer<?>.Inner only by unchecked conversion, not by subtyping.
    assertFalse(wildcardInnerBound.isUpperBound(rawSub, empty));

    EagerReferenceBound rawSubBound = new EagerReferenceBound(rawSub);
    assertFalse(rawSubBound.isLowerBound(wildcardInner, empty));
    assertTrue(new EagerReferenceBound(sub).isLowerBound(wildcardInner, empty));
  }

  /**
   * Erasure applies to the direct supertypes of a raw type, not to the declared supertypes of a
   * non-generic superclass. Raw {@code GenericSubOfNonGenericSub}, where {@code
   * GenericSubOfNonGenericSub<X> extends NonGenericSub} and {@code NonGenericSub extends
   * Outer<String>.Inner}, is a subtype of {@code Outer<String>.Inner} and of {@code
   * Outer<?>.Inner}, but not of {@code Outer<Long>.Inner}.
   */
  @Test
  public void testRawSubclassThroughNonGenericSuperclass() throws NoSuchMethodException {
    ReferenceType rawBridgedSub = NonParameterizedType.forClass(GenericSubOfNonGenericSub.class);
    assertTrue(rawBridgedSub.isRawtype());
    ReferenceType wildcardInner = returnType("wildcardInnerType");
    assertTrue(rawBridgedSub.isSubtypeOfOrEqualTo(returnType("innerType")));
    assertTrue(rawBridgedSub.isSubtypeOfOrEqualTo(wildcardInner));
    assertFalse(rawBridgedSub.isSubtypeOfOrEqualTo(returnType("longInnerType")));
    assertTrue(
        new EagerReferenceBound(wildcardInner).isUpperBound(rawBridgedSub, Substitution.EMPTY));
  }

  /** A class whose declared superclass is raw {@code Sub}. */
  @SuppressWarnings({"rawtypes", "unchecked"}) // the superclass is raw by design
  static class RawSubChild extends Sub {
    /**
     * Creates a RawSubChild.
     *
     * @param outer an enclosing instance for the superclass of Sub
     */
    RawSubChild(Outer<String> outer) {
      super(outer);
    }
  }

  /**
   * A raw superclass that a class declares is not produced by erasure: {@code RawSubChild}, which
   * extends raw {@code Sub}, is a subtype of raw {@code Sub} and of the generic class {@code
   * Sub<U>}, but not of {@code Outer<?>.Inner}, which only the erased supertypes of raw {@code Sub}
   * lead to.
   */
  @Test
  public void testDeclaredRawSuperclass() throws NoSuchMethodException {
    ClassOrInterfaceType child = ClassOrInterfaceType.forClass(RawSubChild.class);
    assertTrue(child.isSubtypeOfOrEqualTo(NonParameterizedType.forClass(Sub.class)));
    assertTrue(child.isSubtypeOfOrEqualTo(GenericClassType.forClass(Sub.class)));
    assertFalse(child.isSubtypeOfOrEqualTo(returnType("wildcardInnerType")));
  }

  /**
   * A generic class whose declared superclass is raw {@code Sub}.
   *
   * @param <X> an unused type parameter
   */
  @SuppressWarnings({"rawtypes", "unchecked"}) // the superclass is raw by design
  static class GenericRawSubChild<X> extends Sub {
    /**
     * Creates a GenericRawSubChild.
     *
     * @param outer an enclosing instance for the superclass of Sub
     */
    GenericRawSubChild(Outer<String> outer) {
      super(outer);
    }
  }

  /**
   * The erasure of a raw superclass that a class declares is that superclass itself: raw {@code
   * GenericRawSubChild}, which extends raw {@code Sub}, is a subtype of raw {@code Sub} and of the
   * generic class {@code Sub<U>}, but not of {@code Outer<?>.Inner}, which only the erased
   * supertypes of raw {@code Sub} lead to.
   */
  @Test
  public void testDeclaredRawSuperclassOfRawType() throws NoSuchMethodException {
    ClassOrInterfaceType rawChild =
        GenericClassType.forClass(GenericRawSubChild.class).getRawtype();
    assertTrue(rawChild.isRawtype());
    assertTrue(rawChild.isSubtypeOfOrEqualTo(NonParameterizedType.forClass(Sub.class)));
    assertTrue(rawChild.isSubtypeOfOrEqualTo(GenericClassType.forClass(Sub.class)));
    assertFalse(rawChild.isSubtypeOfOrEqualTo(returnType("wildcardInnerType")));
  }

  /**
   * The generic form {@code Sub<U>}, a {@link GenericClassType}, is a subtype of the superclass
   * that its class declares, {@code Outer<String>.Inner}, and of {@code Outer<?>.Inner}, but not of
   * {@code Outer<Long>.Inner}.
   */
  @Test
  public void testGenericFormSubtypeOfDeclaredMemberSuperclass() throws NoSuchMethodException {
    ClassOrInterfaceType genericSub = ClassOrInterfaceType.forClass(Sub.class);
    assertTrue(genericSub instanceof GenericClassType);
    assertTrue(genericSub.isSubtypeOfOrEqualTo(returnType("innerType")));
    assertTrue(genericSub.isSubtypeOfOrEqualTo(returnType("wildcardInnerType")));
    assertFalse(genericSub.isSubtypeOfOrEqualTo(returnType("longInnerType")));
  }

  @Test
  public void testSubtypeOfMemberClassWithWildcardOwner() throws NoSuchMethodException {
    ReferenceType sub = returnType("subType");
    // Sub<Integer> extends Outer<String>.Inner, and Outer<String> is a subtype of Outer<?>.
    assertTrue(sub.isSubtypeOfOrEqualTo(returnType("unboundedWildcardInnerType")));
    assertTrue(sub.isSubtypeOfOrEqualTo(returnType("innerType")));
    assertFalse(sub.isSubtypeOfOrEqualTo(returnType("integerInnerType")));
    assertFalse(sub.isSubtypeOfOrEqualTo(returnType("numberInnerType")));

    ReferenceType integerInner = returnType("integerInnerType");
    assertTrue(integerInner.isSubtypeOfOrEqualTo(returnType("numberInnerType")));
    assertTrue(integerInner.isSubtypeOfOrEqualTo(returnType("unboundedWildcardInnerType")));
    assertFalse(integerInner.isSubtypeOfOrEqualTo(returnType("innerType")));
    assertFalse(returnType("innerType").isSubtypeOfOrEqualTo(returnType("numberInnerType")));
  }

  @Test
  public void testEagerBoundOfMemberClassWithWildcardOwner() throws NoSuchMethodException {
    Substitution empty = Substitution.EMPTY;
    EagerReferenceBound numberInnerBound = new EagerReferenceBound(returnType("numberInnerType"));
    assertTrue(numberInnerBound.isUpperBound(returnType("integerInnerType"), empty));
    assertFalse(numberInnerBound.isUpperBound(returnType("innerType"), empty));
    assertFalse(numberInnerBound.isUpperBound(returnType("subType"), empty));
  }

  @Test
  public void testLazyBoundOfGenericMemberClassKeepsOwner() throws NoSuchMethodException {
    TypeVariable t = GenericClassType.forClass(GenericMemberBound.class).getTypeParameters().get(0);
    ParameterBound bound = t.getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    ParameterBound substituted = bound.substitute(new Substitution(t, JavaTypes.STRING_TYPE));
    assertEquals(
        returnType("stringGenericInnerType"), ((ReferenceBound) substituted).getBoundType());
  }

  @Test
  public void testBoundWithTypeVariableOnlyInOwnerIsLazy() throws NoSuchMethodException {
    TypeVariable t = GenericClassType.forClass(OwnerOnlyBound.class).getTypeParameters().get(0);
    ParameterBound bound = t.getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    assertEquals(Collections.singletonList(t), bound.getTypeParameters());
    ParameterBound substituted = bound.substitute(new Substitution(t, JavaTypes.STRING_TYPE));
    assertEquals(
        returnType("stringGenericInnerType"), ((ReferenceBound) substituted).getBoundType());
  }

  @Test
  public void testSubstitutedMemberClassOfParameterizedType() throws NoSuchMethodException {
    ClassOrInterfaceType inner = memberOfOuterOfString(Outer.Inner.class);
    assertTrue(inner.isParameterized());
    assertFalse(inner instanceof InstantiatedType);
    assertEquals(
        GenericClassType.forClass(Outer.class).instantiate(JavaTypes.STRING_TYPE),
        inner.enclosingType);

    ReferenceType integerList = returnType("integerList");
    Substitution empty = Substitution.EMPTY;

    assertFalse(new EagerReferenceBound(integerList).isLowerBound(inner, empty));
    assertFalse(new EagerReferenceBound(inner).isUpperBound(integerList, empty));
    assertFalse(integerList.isSubtypeOfOrEqualTo(inner));
  }

  @Test
  public void testSubclassOfMemberClassWithWildcardOwner() throws NoSuchMethodException {
    ReferenceType sub = returnType("subType");
    assertTrue(sub instanceof InstantiatedType);
    // The superclass of Sub<Integer> is Outer<String>.Inner, whose enclosing type is contained in
    // Outer<?> but not in Outer<Integer>.
    assertTrue(sub.isSubtypeOfOrEqualTo(returnType("wildcardOwnerInnerType")));
    assertFalse(sub.isSubtypeOfOrEqualTo(returnType("integerOwnerInnerType")));
  }

  @Test
  public void testSuperclassOfGenericFormMemberClass() {
    ClassOrInterfaceType innerSub = ClassOrInterfaceType.forClass(Outer.InnerSub.class);
    ClassOrInterfaceType inner = ClassOrInterfaceType.forClass(Outer.Inner.class);

    assertEquals(inner, innerSub.getSuperclass());
    assertTrue(innerSub.isSubtypeOfOrEqualTo(inner));
  }

  /**
   * {@code Outer<String>.Inner} is a subtype of {@code Outer<? extends CharSequence>.Inner}, as
   * {@code Outer<String>} is a subtype of {@code Outer<? extends CharSequence>}.
   */
  @Test
  public void testMemberClassOfParameterizedTypeSubtypeOfWildcard() throws NoSuchMethodException {
    ReferenceType inner = returnType("innerType");
    ReferenceType wildcardInner = returnType("charSequenceInnerType");
    assertTrue(inner.isSubtypeOfOrEqualTo(wildcardInner));
    assertFalse(wildcardInner.isSubtypeOfOrEqualTo(inner));
    assertFalse(returnType("integerInnerType").isSubtypeOfOrEqualTo(wildcardInner));

    Substitution empty = Substitution.EMPTY;
    assertTrue(new EagerReferenceBound(wildcardInner).isUpperBound(inner, empty));
    assertTrue(new EagerReferenceBound(inner).isLowerBound(wildcardInner, empty));
  }

  /**
   * A type variable in the owner type of a bound stands for an unknown if the substitution makes it
   * one. For sibling type parameters {@code U} and {@code S} and the substitution {@code [U := U, S
   * := String]}, {@code Outer<U>.Inner} is a lower bound of {@code Outer<? super Integer>.Inner},
   * by choosing {@code Integer} for {@code U}. With no substitution, {@code U} stands for itself,
   * and {@code Outer<U>.Inner} is not a lower bound of {@code Outer<? super Integer>.Inner}.
   */
  @Test
  public void testUnknownInOwnerOfLowerBound() throws NoSuchMethodException {
    ReferenceType siblingInner =
        (ReferenceType)
            Type.forType(
                SiblingHolder.class.getDeclaredMethod("siblingInner").getGenericReturnType());
    ReferenceType superIntegerInner = returnType("superIntegerInnerType");
    TypeVariable u = TypeVariable.forType(SiblingHolder.class.getTypeParameters()[0]);
    TypeVariable s = TypeVariable.forType(SiblingHolder.class.getTypeParameters()[1]);
    Substitution siblingSubstitution =
        new Substitution(Arrays.asList(u, s), Arrays.asList(u, JavaTypes.STRING_TYPE));
    EagerReferenceBound bound = new EagerReferenceBound(siblingInner);
    assertTrue(bound.isLowerBound(superIntegerInner, siblingSubstitution));
    assertFalse(bound.isLowerBound(superIntegerInner, Substitution.EMPTY));
  }

  /**
   * A subclass of {@code Outer<String>.Inner} has a substitution that instantiates the generic form
   * {@code Outer<T>.Inner}, and it is a subtype of each type that {@code Outer<String>.Inner} is a
   * subtype of.
   */
  @Test
  public void testSubclassOfMemberClassOfParameterizedType() throws NoSuchMethodException {
    ClassOrInterfaceType genericInner = ClassOrInterfaceType.forClass(Outer.Inner.class);
    TypeVariable outerParameter = genericInner.getTypeParameters().get(0);
    ReferenceType wildcardInner = returnType("charSequenceInnerType");
    ReferenceType integerInner = returnType("integerInnerType");
    List<ClassOrInterfaceType> subclasses =
        Arrays.asList(
            // a class that is not a member class
            ClassOrInterfaceType.forClass(NonGenericSub.class),
            // Sub<Integer>, an InstantiatedType
            (ClassOrInterfaceType) returnType("subType"),
            // Outer<String>.InnerSub, a member class of the same class as the goal type
            memberOfOuterOfString(Outer.InnerSub.class));
    for (ClassOrInterfaceType subclass : subclasses) {
      Substitution substitution = subclass.getInstantiatingSubstitution(genericInner);
      assertNotNull(subclass.toString(), substitution);
      assertEquals(subclass.toString(), JavaTypes.STRING_TYPE, substitution.get(outerParameter));
      assertTrue(subclass.toString(), subclass.isSubtypeOfOrEqualTo(genericInner));
      assertTrue(subclass.toString(), subclass.isSubtypeOfOrEqualTo(wildcardInner));
      assertFalse(subclass.toString(), subclass.isSubtypeOfOrEqualTo(integerInner));
    }

    // The GenericClassType Sub<U>, whose declared superclass Outer<String>.Inner binds T.
    Substitution substitution =
        ClassOrInterfaceType.forClass(Sub.class).getInstantiatingSubstitution(genericInner);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(outerParameter));
  }

  /**
   * The generic form {@code Outer<T>.Inner} is a subtype of {@code Outer<? extends B>.Inner} only
   * if the bound of {@code T} is a subtype of {@code B}. The same holds for a member class whose
   * superclass is {@code Outer<T>.Inner}.
   */
  @Test
  public void testGenericFormMemberClassSubtypeOfBoundedWildcard() throws NoSuchMethodException {
    ReferenceType numberWildcardInner = returnType("numberWildcardInnerType");
    assertFalse(
        ClassOrInterfaceType.forClass(Outer.Inner.class).isSubtypeOfOrEqualTo(numberWildcardInner));
    assertTrue(returnType("integerInnerType").isSubtypeOfOrEqualTo(numberWildcardInner));
    assertTrue(
        ClassOrInterfaceType.forClass(NumberOuter.Inner.class)
            .isSubtypeOfOrEqualTo(returnType("numberOuterWildcardInnerType")));

    // The same holds for a member class whose superclass is Outer<T>.Inner:  Outer<T>.InnerSub is
    // not a subtype of Outer<? extends Number>.Inner, nor is Outer<String>.InnerSub, but
    // Outer<Integer>.InnerSub is.
    ClassOrInterfaceType genericInnerSub = ClassOrInterfaceType.forClass(Outer.InnerSub.class);
    assertFalse(genericInnerSub.isSubtypeOfOrEqualTo(numberWildcardInner));
    assertFalse(
        memberOfOuterOfString(Outer.InnerSub.class).isSubtypeOfOrEqualTo(numberWildcardInner));
    ClassOrInterfaceType integerInnerSub =
        genericInnerSub.substitute(
            new Substitution(
                genericInnerSub.getTypeParameters(), ReferenceType.forClass(Integer.class)));
    assertTrue(integerInnerSub.isSubtypeOfOrEqualTo(numberWildcardInner));
  }

  /**
   * {@code Outer<T>.Middle.GenericInner<String>} from reflection, in which the enclosing type of
   * {@code Middle} is a {@link GenericClassType}, is identical to the same type constructed by
   * {@link GenericClassType#instantiate}, in which it is an {@link InstantiatedType}.
   */
  @Test
  public void testIdenticalRepresentationsOfGenericFormEnclosingType()
      throws NoSuchMethodException {
    ReferenceType reflected =
        (ReferenceType)
            Type.forType(
                Outer.class.getDeclaredMethod("genericInnerOfString").getGenericReturnType());
    GenericClassType genericInner =
        (GenericClassType) ClassOrInterfaceType.forClass(Outer.Middle.GenericInner.class);
    TypeVariable outerParameter = genericInner.getTypeParameters().get(0);
    InstantiatedType instantiated = genericInner.instantiate(outerParameter, JavaTypes.STRING_TYPE);
    assertEquals(reflected, instantiated);
    assertTrue(TypeVariable.areIdentical(reflected, instantiated));
    TypeVariable variable = TypeVariable.forType(Outer.class.getTypeParameters()[0]);
    assertTrue(
        new Substitution(variable, reflected)
            .isConsistentWith(new Substitution(variable, instantiated)));
  }

  /** A subclass of the raw type {@link Sub}, whose supertypes are erased. */
  @SuppressWarnings({"rawtypes", "unchecked"}) // tests a subclass of a raw type
  static class ViaRaw extends Sub {
    /**
     * Creates a ViaRaw.
     *
     * @param outer an enclosing instance for the superclass
     */
    ViaRaw(Outer<String> outer) {
      super(outer);
    }
  }

  @Test
  public void testSubclassOfMemberClassWithWildcardEnclosingType() throws NoSuchMethodException {
    ReferenceType inner = returnType("innerType");
    ReferenceType sub = returnType("subType");
    ReferenceType wildcardInner = returnType("wildcardInnerType");
    ReferenceType charSequenceInner = returnType("charSequenceInnerType");
    ReferenceType longInner = returnType("longInnerType");

    assertTrue(inner.isSubtypeOfOrEqualTo(wildcardInner));
    assertTrue(sub.isSubtypeOfOrEqualTo(inner));
    assertTrue(sub.isSubtypeOfOrEqualTo(wildcardInner));
    assertTrue(sub.isSubtypeOfOrEqualTo(charSequenceInner));
    assertFalse(sub.isSubtypeOfOrEqualTo(longInner));
    assertFalse(inner.isSubtypeOfOrEqualTo(longInner));

    // Raw Sub is assignable to Outer<?>.Inner only by unchecked conversion, not by subtyping.
    ReferenceType rawSub = NonParameterizedType.forClass(Sub.class);
    assertTrue(rawSub.isRawtype());
    assertFalse(rawSub.isSubtypeOfOrEqualTo(wildcardInner));

    // ViaRaw is not raw, but its superclass is raw Sub, whose superclass is erased to Outer.Inner.
    ReferenceType viaRaw = ClassOrInterfaceType.forClass(ViaRaw.class);
    assertFalse(viaRaw.isRawtype());
    assertFalse(viaRaw.isSubtypeOfOrEqualTo(wildcardInner));
    assertFalse(viaRaw.isSubtypeOfOrEqualTo(inner));

    // `? extends Outer<?>.Inner` contains Sub<Integer>, but not raw Sub or ViaRaw.
    TypeArgument upper = typeArgument("wildcardInnerUpperWildcardList");
    assertTrue(upper.contains(TypeArgument.forType(sub)));
    assertFalse(upper.contains(TypeArgument.forType(rawSub)));
    assertFalse(upper.contains(TypeArgument.forType(viaRaw)));
  }

  /**
   * The matching supertype of a member class whose enclosing type has a wildcard, such as {@code
   * Comparable<CAP>} for {@code Outer<?>.ComparableInner} where {@code ComparableInner implements
   * Comparable<T>}, is computed from the capture conversion of the enclosing type. It is a subtype
   * of the upward projection {@code Comparable<?>} that {@link
   * ClassOrInterfaceType#getInterfaces()} returns.
   */
  @Test
  public void testMatchingSupertypeCapturesEnclosingType() throws NoSuchMethodException {
    ClassOrInterfaceType comparableInner =
        (ClassOrInterfaceType) returnType("wildcardComparableInnerType");
    GenericClassType comparable = GenericClassType.forClass(Comparable.class);
    ClassOrInterfaceType fromInterfaces = comparableInner.getInterfaces().get(0);
    InstantiatedType fromMatching = comparableInner.getMatchingSupertype(comparable);
    assertFalse(fromInterfaces.hasCaptureVariable());
    assertTrue(fromMatching.hasCaptureVariable());
    assertTrue(fromMatching.isSubtypeOfOrEqualTo(fromInterfaces));
    assertTrue(comparableInner.isSubtypeOfOrEqualTo(fromInterfaces));
  }

  /**
   * A member class whose enclosing type mentions a copy of the enclosing class's type parameter
   * with other bounds, as {@code Outer<Tcopy>.GenericMember<G>} with {@code Tcopy extends String},
   * is not identical to the member class with no enclosing type. A member class whose enclosing
   * type is the generic form of its class, with the declared bounds, is.
   */
  @Test
  public void testEnclosingTypeWithCopiedTypeParameterIsDistinguishing() {
    GenericClassType genericMember =
        (GenericClassType) ClassOrInterfaceType.forClass(Outer.GenericMember.class);
    TypeVariable t = TypeVariable.forType(Outer.class.getTypeParameters()[0]);
    TypeVariable tCopy =
        t.createCopyWithBounds(
            t.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.STRING_TYPE));

    ClassOrInterfaceType narrowed = genericMember.substitute(new Substitution(t, tCopy));
    assertTrue(narrowed.isMemberClass());
    assertFalse(
        TypeVariable.areIdentical(narrowed, ((InstantiatedType) narrowed).getGenericClassType()));

    ClassOrInterfaceType unchanged = genericMember.substitute(Substitution.EMPTY);
    assertTrue(unchanged.isMemberClass());
    assertTrue(
        TypeVariable.areIdentical(unchanged, ((InstantiatedType) unchanged).getGenericClassType()));
  }

  /**
   * The generic form {@code Sub<U>} is within the bound {@code Outer<K>.Inner}, where {@code K
   * extends CharSequence}, because the superclass that {@code Sub} declares, {@code
   * Outer<String>.Inner}, instantiates it. So is {@code Sub<Integer>}. But raw {@code Sub}, whose
   * superclass is erased, is not. Raw {@code GenericSubOfNonGenericSub} is, because it inherits
   * {@code Outer<String>.Inner} through a non-generic superclass, whose supertypes are not erased.
   */
  @Test
  public void testGenericFormWithinBoundOfMemberClass() throws NoSuchMethodException {
    ClassOrInterfaceType genericInner = ClassOrInterfaceType.forClass(Outer.Inner.class);
    TypeVariable k = TypeVariable.forType(CharSequenceHolder.class.getTypeParameters()[0]);
    ClassOrInterfaceType boundedOwnerInner =
        genericInner.substitute(new Substitution(genericInner.getTypeParameters(), k));
    ParameterBound bound = new EagerReferenceBound(boundedOwnerInner);
    assertTrue(bound.isUpperBound(ClassOrInterfaceType.forClass(Sub.class), Substitution.EMPTY));
    assertTrue(bound.isUpperBound(returnType("subType"), Substitution.EMPTY));
    ReferenceType rawSub = NonParameterizedType.forClass(Sub.class);
    assertTrue(rawSub.isRawtype());
    assertFalse(bound.isUpperBound(rawSub, Substitution.EMPTY));
    ReferenceType rawSubOfNonGenericSub =
        NonParameterizedType.forClass(GenericSubOfNonGenericSub.class);
    assertTrue(rawSubOfNonGenericSub.isRawtype());
    assertTrue(bound.isUpperBound(rawSubOfNonGenericSub, Substitution.EMPTY));
  }

  /**
   * Raw {@code Outer.StringInnerSub}, a member class of a raw type, is not within the bound {@code
   * Outer<K>.Inner}, where {@code K} is unbounded, because its superclass is raw {@code
   * Outer.Inner}, the erasure of the declared superclass {@code Outer<String>.Inner}. Raw {@code
   * Outer.StringInnerSub} is assignable to {@code Outer<K>.Inner} only by unchecked conversion.
   */
  @Test
  public void testRawMemberClassNotWithinBoundOfMemberClass() {
    ClassOrInterfaceType genericInner = ClassOrInterfaceType.forClass(Outer.Inner.class);
    TypeVariable k = TypeVariable.forType(UnboundedHolder.class.getTypeParameters()[0]);
    ClassOrInterfaceType outerOfKInner =
        genericInner.substitute(new Substitution(genericInner.getTypeParameters(), k));
    ParameterBound bound = new EagerReferenceBound(outerOfKInner);
    ClassOrInterfaceType rawStringInnerSub =
        ClassOrInterfaceType.forClass(Outer.StringInnerSub.class).getRawtype();
    assertFalse(rawStringInnerSub.isRawtype());
    assertFalse(bound.isUpperBound(rawStringInnerSub, Substitution.EMPTY));
  }

  /**
   * Raw {@code Outer.InnerSub}, a member class of a raw type, is a subtype of raw {@code
   * Outer.Inner}, its erased superclass, and so of the generic form {@code Outer<T>.Inner}, of
   * which every type of {@code Inner} is a subtype by {@link Type#isSubtypeOfOrEqualTo(Type)}. It
   * is not a subtype of {@code Outer<?>.Inner}.
   */
  @Test
  public void testRawMemberClassSubtypeOfGenericFormOfSuperclass() throws NoSuchMethodException {
    ClassOrInterfaceType rawInnerSub =
        ClassOrInterfaceType.forClass(Outer.InnerSub.class).getRawtype();
    ClassOrInterfaceType genericInner = ClassOrInterfaceType.forClass(Outer.Inner.class);
    assertTrue(genericInner.isGenericForm());
    assertTrue(rawInnerSub.isSubtypeOfOrEqualTo(genericInner.getRawtype()));
    assertTrue(rawInnerSub.isSubtypeOfOrEqualTo(genericInner));
    assertTrue(rawInnerSub.isSubclassOf(genericInner));
    assertFalse(rawInnerSub.isSubtypeOfOrEqualTo(returnType("wildcardInnerType")));
  }

  /**
   * A class whose second type parameter is bounded by a member class whose owner type mentions the
   * first type parameter.
   *
   * @param <K> an unbounded type parameter
   * @param <V> a type parameter bounded by {@code Outer<K>.Inner}
   */
  static class MemberBoundHolder<K, V extends Outer<K>.Inner> {}

  /**
   * As in {@link #testGenericFormWithinBoundOfMemberClass()}, raw {@code Sub}, whose superclass is
   * erased, cannot instantiate {@code V extends Outer<K>.Inner}, even when {@code K} stands for an
   * unknown type. {@code Sub<Integer>}, whose superclass is {@code Outer<String>.Inner}, can.
   */
  @Test
  public void testRawSubclassNotWithinBoundWithUnknownOwnerArgument() throws NoSuchMethodException {
    List<TypeVariable> parameters =
        GenericClassType.forClass(MemberBoundHolder.class).getTypeParameters();
    TypeVariable k = parameters.get(0);
    TypeVariable v = parameters.get(1);
    Substitution kIsUnknown = new Substitution(k, k);
    assertFalse(v.canBeInstantiatedBy(NonParameterizedType.forClass(Sub.class), kIsUnknown));
    assertTrue(v.canBeInstantiatedBy(returnType("subType"), kIsUnknown));
  }

  /**
   * A generic class with two type parameters and a non-generic member class.
   *
   * @param <A> the first type parameter
   * @param <B> the second type parameter
   */
  static class PairOuter<A, B> {
    /** A non-generic member class of a generic class. */
    class Inner {}
  }

  /**
   * A class whose third type parameter is bounded by a member class whose owner type mentions the
   * other type parameters, one of which is bounded by the other.
   *
   * @param <L> an unbounded type parameter
   * @param <K> a type parameter bounded by {@code L}
   * @param <V> a type parameter bounded by {@code PairOuter<L, K>.Inner}
   */
  static class JointOwnerBound<L, K extends L, V extends PairOuter<L, K>.Inner> {}

  /** Methods whose return types are used in {@link #testOwnerBindingsCheckedJointly()}. */
  @SuppressWarnings("unused")
  abstract static class PairOuterTypeHolder {
    abstract PairOuter<String, Integer>.Inner stringIntegerInner();

    abstract PairOuter<String, String>.Inner stringStringInner();
  }

  /**
   * For {@code <L, K extends L, V extends PairOuter<L, K>.Inner>}, where {@code L} and {@code K}
   * stand for unknown types, {@code PairOuter<String, Integer>.Inner} cannot instantiate {@code V}:
   * it chooses {@code String} for {@code L}, so {@code Integer} is not within the bound of {@code
   * K}. {@code PairOuter<String, String>.Inner} can.
   */
  @Test
  public void testOwnerBindingsCheckedJointly() throws NoSuchMethodException {
    List<TypeVariable> parameters =
        GenericClassType.forClass(JointOwnerBound.class).getTypeParameters();
    TypeVariable l = parameters.get(0);
    TypeVariable k = parameters.get(1);
    TypeVariable v = parameters.get(2);
    Substitution unknowns = new Substitution(Arrays.asList(l, k), l, k);
    assertFalse(v.canBeInstantiatedBy(pairOuterInner("stringIntegerInner"), unknowns));
    assertTrue(v.canBeInstantiatedBy(pairOuterInner("stringStringInner"), unknowns));
  }

  /**
   * Returns the Randoop type for the return type of the given method of {@link
   * PairOuterTypeHolder}.
   *
   * @param methodName a method name of {@link PairOuterTypeHolder}
   * @return the return type of the method
   * @throws NoSuchMethodException if {@link PairOuterTypeHolder} has no method named {@code
   *     methodName}
   */
  private static ReferenceType pairOuterInner(String methodName) throws NoSuchMethodException {
    return (ReferenceType)
        Type.forType(
            PairOuterTypeHolder.class.getDeclaredMethod(methodName).getGenericReturnType());
  }

  /**
   * A generic class with a generic member class, used only by {@link
   * #testGenericFormOfReflectedMemberClassHasEnclosingType}, so that the first conversion of its
   * member class is the one in that test.
   *
   * @param <T> the type parameter
   */
  static class FreshOuter<T> {
    /**
     * A generic member class of a generic class.
     *
     * @param <U> the type parameter
     */
    class FreshInner<U> {}

    /**
     * Never returns normally.
     *
     * @return never returns
     */
    static FreshOuter<String>.FreshInner<Integer> freshInner() {
      throw new UnsupportedOperationException();
    }
  }

  /**
   * The generic form of a member class has its enclosing type, even if the member class is first
   * converted from a reflected parameterized type, here {@code
   * FreshOuter<String>.FreshInner<Integer>}.
   */
  @Test
  public void testGenericFormOfReflectedMemberClassHasEnclosingType() throws NoSuchMethodException {
    InstantiatedType reflected =
        (InstantiatedType)
            Type.forType(FreshOuter.class.getDeclaredMethod("freshInner").getGenericReturnType());
    GenericClassType genericInner = reflected.getGenericClassType();
    assertEquals(ClassOrInterfaceType.forClass(FreshOuter.class), genericInner.getEnclosingType());
    assertEquals(
        ClassOrInterfaceType.forClass(FreshOuter.class),
        genericInner.toInstantiatedType().getEnclosingType());
    assertEquals(2, genericInner.getTypeParameters().size());
  }

  /**
   * The generic form {@code GenericMemberSub<X>} has a substitution that instantiates the generic
   * form {@code Outer<T>.GenericMember<G>}, from the superclass that {@code GenericMemberSub}
   * declares, {@code Outer<String>.GenericMember<Integer>}.
   */
  @Test
  public void testGenericFormSubclassOfGenericMemberClass() {
    ClassOrInterfaceType genericMember = ClassOrInterfaceType.forClass(Outer.GenericMember.class);
    List<TypeVariable> parameters = genericMember.getTypeParameters();
    Substitution substitution =
        ClassOrInterfaceType.forClass(GenericMemberSub.class)
            .getInstantiatingSubstitution(genericMember);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(parameters.get(0)));
    assertEquals(ClassOrInterfaceType.forClass(Integer.class), substitution.get(parameters.get(1)));
  }

  /**
   * The interfaces of a member class of a wildcard-parameterized type are the upward projections of
   * its declared interfaces: for {@code TwoInterfacesOuter<?>.Both}, whose class implements {@code
   * Supplier<T>} and {@code Comparable<T>}, they are {@code Supplier<?>} and {@code Comparable<?>}.
   */
  @Test
  public void testInterfacesOfMemberOfWildcardOwner() throws NoSuchMethodException {
    ClassOrInterfaceType both = (ClassOrInterfaceType) returnType("wildcardBoth");
    assertEquals(
        Arrays.asList(returnType("wildcardSupplier"), returnType("wildcardComparable")),
        both.getInterfaces());
  }

  /**
   * A generic class with a generic member class and a subclass of it.
   *
   * @param <T> the type parameter
   */
  static class WildcardOuter<T> {
    /**
     * A generic member class.
     *
     * @param <S> the type parameter
     */
    class Base<S> {}

    /**
     * A subclass of {@link Base} that passes its type parameter to it.
     *
     * @param <S> the type parameter
     */
    class Derived<S> extends Base<S> {}
  }

  /** Methods whose return types are used in {@link #testOwnerCapturedMemberWildcardKept()}. */
  @SuppressWarnings({"unused", "TypeParameterUnusedInFormals"})
  abstract static class WildcardOuterHolder {
    abstract WildcardOuter<?>.Derived<? super Integer> wildcardDerived();

    abstract <X> WildcardOuter<X>.Base<? super Integer> baseOfX();
  }

  /**
   * {@code WildcardOuter<?>.Derived<? super Integer>} instantiates {@code WildcardOuter<X>.Base<?
   * super Integer>}: its supertype, with the wildcard of the enclosing type captured and the type
   * argument {@code ? super Integer} kept, is {@code WildcardOuter<CAP>.Base<? super Integer>},
   * which binds {@code X} to the capture variable.
   *
   * @throws NoSuchMethodException if a method of {@link WildcardOuterHolder} is missing
   */
  @Test
  public void testOwnerCapturedMemberWildcardKept() throws NoSuchMethodException {
    ReferenceType derived =
        (ReferenceType)
            Type.forType(
                WildcardOuterHolder.class
                    .getDeclaredMethod("wildcardDerived")
                    .getGenericReturnType());
    java.lang.reflect.Method baseOfX = WildcardOuterHolder.class.getDeclaredMethod("baseOfX");
    ReferenceType goal = (ReferenceType) Type.forType(baseOfX.getGenericReturnType());
    TypeVariable x = TypeVariable.forType(baseOfX.getTypeParameters()[0]);
    Substitution substitution = derived.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    ReferenceType xBinding = substitution.get(x);
    assertNotNull(xBinding);
    assertTrue(xBinding.isCaptureVariable());
  }

  /**
   * A class whose type parameter is bounded by {@code Number}.
   *
   * @param <K> the type parameter
   */
  static class NumberHolder<K extends Number> {}

  /**
   * The generic form {@code Outer<T>.Inner}, where {@code T} is unbounded, is not within the bound
   * {@code Outer<K>.Inner}, where {@code K extends Number}: {@code T} is not within the bound of
   * {@code K}. {@code Outer<Integer>.Inner} is.
   *
   * @throws NoSuchMethodException if a method of {@link TypeHolder} is missing
   */
  @Test
  public void testDeclarationFormNotWithinBoundWithBoundedOwnerArgument()
      throws NoSuchMethodException {
    ClassOrInterfaceType genericInner = ClassOrInterfaceType.forClass(Outer.Inner.class);
    TypeVariable k = TypeVariable.forType(NumberHolder.class.getTypeParameters()[0]);
    ClassOrInterfaceType outerOfKInner =
        genericInner.substitute(new Substitution(genericInner.getTypeParameters(), k));
    ParameterBound bound = new EagerReferenceBound(outerOfKInner);
    assertFalse(bound.isUpperBound(genericInner, Substitution.EMPTY));
    assertTrue(bound.isUpperBound(returnType("integerInnerType"), Substitution.EMPTY));
  }

  /**
   * A class with two type parameters, of which copies with other bounds are made.
   *
   * @param <A> a type parameter
   * @param <Y> a type parameter
   */
  static class CopiedParameters<A, Y> {}

  /**
   * {@code Outer<Acopy>.GenericInner<Integer>}, where {@code Acopy} is a copy of {@code A} whose
   * bound is {@code String}, instantiates {@code Outer<A>.GenericInner<Y>} by binding {@code A} to
   * {@code Acopy}: the enclosing types are equal, but not identical, so {@code A} is not fixed.
   */
  @Test
  public void testRefinedOwnerVariableIsBound() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(CopiedParameters.class).getTypeParameters();
    TypeVariable a = parameters.get(0);
    TypeVariable y = parameters.get(1);
    TypeVariable aCopy =
        a.createCopyWithBounds(
            a.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.STRING_TYPE));
    ClassOrInterfaceType genericInner = ClassOrInterfaceType.forClass(Outer.GenericInner.class);
    List<TypeVariable> innerParameters = genericInner.getTypeParameters();
    ClassOrInterfaceType goal = genericInner.substitute(new Substitution(innerParameters, a, y));
    ClassOrInterfaceType refined =
        genericInner.substitute(
            new Substitution(innerParameters, aCopy, ReferenceType.forClass(Integer.class)));
    Substitution substitution = refined.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    ReferenceType aBinding = substitution.get(a);
    assertNotNull(aBinding);
    assertTrue(TypeVariable.areIdentical(aCopy, aBinding));
  }

  /**
   * {@code ? extends Outer<Acopy>.Inner}, where {@code Acopy} is a copy of {@code A} whose bound is
   * {@code String}, equals {@code ? extends Outer<A>.Inner}, but instantiates it only by binding
   * {@code A} to {@code Acopy}. A wildcard with identical bounds instantiates it with the empty
   * substitution.
   */
  @Test
  public void testWildcardWithRefinedOwnerBindsVariable() {
    TypeVariable a = TypeVariable.forType(CopiedParameters.class.getTypeParameters()[0]);
    TypeVariable aCopy =
        a.createCopyWithBounds(
            a.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.STRING_TYPE));
    ClassOrInterfaceType genericInner = ClassOrInterfaceType.forClass(Outer.Inner.class);
    List<TypeVariable> innerParameters = genericInner.getTypeParameters();
    WildcardArgument goal =
        new WildcardArgument(
            new WildcardType(
                new EagerReferenceBound(
                    genericInner.substitute(new Substitution(innerParameters, a))),
                true));
    WildcardArgument refined =
        new WildcardArgument(
            new WildcardType(
                new EagerReferenceBound(
                    genericInner.substitute(new Substitution(innerParameters, aCopy))),
                true));
    assertEquals(goal, refined);
    Substitution substitution = refined.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    ReferenceType aBinding = substitution.get(a);
    assertNotNull(aBinding);
    assertTrue(TypeVariable.areIdentical(aCopy, aBinding));

    WildcardArgument same =
        new WildcardArgument(
            new WildcardType(
                new EagerReferenceBound(
                    genericInner.substitute(new Substitution(innerParameters, a))),
                true));
    assertEquals(Substitution.EMPTY, same.getInstantiatingSubstitution(goal));
  }
}
