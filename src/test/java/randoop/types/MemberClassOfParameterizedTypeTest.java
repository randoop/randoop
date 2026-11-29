package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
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

    /** A non-generic member class whose interface uses the type parameter of the generic class. */
    @SuppressWarnings("ComparableType")
    abstract class ComparableInner implements Comparable<T> {}

    /** A non-generic member class of a generic class, whose superclass is a member class. */
    class InnerSub extends Inner {}
  }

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

    abstract Outer<String>.Other otherType();

    abstract Sub<Integer> subType();

    abstract List<Integer> integerList();

    abstract List<? extends Outer<String>.Inner> innerUpperWildcardList();

    abstract List<? super Outer<String>.Inner> innerLowerWildcardList();

    abstract Outer<?>.Inner wildcardInnerType();

    abstract List<? extends Outer<?>.Inner> wildcardInnerUpperWildcardList();

    abstract Outer<?>.ComparableInner wildcardComparableInnerType();

    abstract Outer<? extends CharSequence>.Inner charSequenceInnerType();

    abstract Outer<Long>.Inner longInnerType();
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
   * The type is constructed by substitution of the generic member class {@code Outer<T>.C}, rather
   * than by {@link Type#forType}.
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

    TypeArgument upper = typeArgument("innerUpperWildcardList");
    assertTrue(upper.contains(inner));
    assertTrue(upper.contains(sub));
    assertFalse(upper.contains(other));

    TypeArgument lower = typeArgument("innerLowerWildcardList");
    assertTrue(lower.contains(inner));
    assertFalse(lower.contains(sub));
    assertFalse(lower.contains(other));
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
   * The matching supertype of a member class whose enclosing type has a wildcard has the same
   * capture variables as the supertypes that {@link ClassOrInterfaceType#getInterfaces()} returns.
   */
  @Test
  public void testMatchingSupertypeReusesEnclosingCapture() throws NoSuchMethodException {
    ClassOrInterfaceType comparableInner =
        (ClassOrInterfaceType) returnType("wildcardComparableInnerType");
    GenericClassType comparable = GenericClassType.forClass(Comparable.class);
    ClassOrInterfaceType fromInterfaces = comparableInner.getInterfaces().get(0);
    InstantiatedType fromMatching = comparableInner.getMatchingSupertype(comparable);
    assertTrue(fromInterfaces.hasCaptureVariable());
    assertEquals(fromInterfaces, fromMatching);
    assertEquals(fromMatching, comparableInner.getMatchingSupertype(comparable));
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
    ReferenceType wildcardInner = returnType("charSequenceInnerType");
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
  }
}
