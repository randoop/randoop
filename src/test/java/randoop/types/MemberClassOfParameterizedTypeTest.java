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
     * A generic member class of a generic class.
     *
     * @param <V> the type parameter
     */
    class GenericInner<V> {}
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

  /** Methods whose return types are used in the tests. */
  @SuppressWarnings("unused")
  abstract static class TypeHolder {
    abstract Outer<String>.Inner innerType();

    abstract Outer<Integer>.Inner integerInnerType();

    abstract Outer<? extends CharSequence>.Inner wildcardInnerType();

    abstract Outer<String>.Other otherType();

    abstract Sub<Integer> subType();

    abstract List<Integer> integerList();

    abstract Outer<?>.Inner unboundedWildcardInnerType();

    abstract Outer<? extends Number>.Inner numberInnerType();

    abstract Outer<String>.GenericInner<String> stringGenericInnerType();

    abstract List<? extends Outer<String>.Inner> innerUpperWildcardList();

    abstract List<? super Outer<String>.Inner> innerLowerWildcardList();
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
   * The type is constructed by substitution, because {@link Type#forType} discards the type
   * arguments of the enclosing type of a non-generic member class, yielding {@code Outer<T>.C}.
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
    Substitution empty = new Substitution();

    EagerReferenceBound innerBound = new EagerReferenceBound(inner);
    assertTrue(innerBound.isUpperBound(sub, empty));
    assertTrue(innerBound.isUpperBound(inner, empty));
    assertFalse(innerBound.isUpperBound(returnType("integerList"), empty));

    EagerReferenceBound subBound = new EagerReferenceBound(sub);
    assertTrue(subBound.isLowerBound(inner, empty));
    assertFalse(subBound.isLowerBound(returnType("otherType"), empty));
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
    ReferenceType charSequenceInner = returnType("wildcardInnerType");
    assertTrue(returnType("innerType").isSubtypeOfOrEqualTo(charSequenceInner));
    assertTrue(returnType("subType").isSubtypeOfOrEqualTo(charSequenceInner));
    assertFalse(returnType("integerInnerType").isSubtypeOfOrEqualTo(charSequenceInner));
    assertFalse(charSequenceInner.isSubtypeOfOrEqualTo(returnType("innerType")));
    assertFalse(returnType("otherType").isSubtypeOfOrEqualTo(charSequenceInner));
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
    Substitution empty = new Substitution();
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

    ReferenceType integerList = returnType("integerList");
    Substitution empty = new Substitution();

    assertFalse(new EagerReferenceBound(integerList).isLowerBound(inner, empty));
    assertFalse(new EagerReferenceBound(inner).isUpperBound(integerList, empty));
    assertFalse(integerList.isSubtypeOfOrEqualTo(inner));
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
    ReferenceType wildcardInner = returnType("wildcardInnerType");
    assertTrue(inner.isSubtypeOfOrEqualTo(wildcardInner));
    assertFalse(wildcardInner.isSubtypeOfOrEqualTo(inner));
    assertFalse(returnType("integerInnerType").isSubtypeOfOrEqualTo(wildcardInner));

    Substitution empty = new Substitution();
    assertTrue(new EagerReferenceBound(wildcardInner).isUpperBound(inner, empty));
    assertTrue(new EagerReferenceBound(inner).isLowerBound(wildcardInner, empty));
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
    ReferenceType wildcardInner = returnType("wildcardInnerType");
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
  }
}
