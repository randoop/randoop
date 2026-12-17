package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import org.junit.Test;

/**
 * Tests a generic member class of a parameterized type, such as {@code
 * Outer<String>.Inner<Integer>}, whose enclosing type or own type arguments are wildcards.
 */
public class GenericMemberClassOfParameterizedTypeTest {

  /**
   * A generic class with generic member classes.
   *
   * @param <T> the type parameter
   */
  static class Outer<T> {
    /**
     * A generic member class whose superclass mentions the type parameter of the enclosing class.
     *
     * @param <U> the type parameter
     */
    @SuppressWarnings("serial")
    class Inner<U> extends ArrayList<T[]> {}

    /**
     * A generic member class whose type parameter's bound is the type parameter of the enclosing
     * class.
     *
     * @param <U> the type parameter
     */
    class Middle<U extends T> {}

    /**
     * Returns null. Its return type is {@code Outer<T>.Inner<Integer>}, whose owner type is in
     * declaration form.
     *
     * @return null
     */
    Inner<Integer> declarationOwnerInner() {
      return null;
    }
  }

  /** Methods whose return types the tests use. */
  @SuppressWarnings("unused")
  abstract static class TypeHolder {
    abstract Outer<? extends Number>.Inner<String> wildcardOwnerInner();

    // The owner's wildcard has a lower bound, so that Integer is within the bound of U, which is
    // the capture of the wildcard.
    abstract Outer<? super Integer>.Middle<Integer> wildcardOwnerMiddle();

    abstract Outer<String>.Middle<?> wildcardArgumentMiddle();

    abstract Outer<? extends Number>.Middle<?> wildcardOwnerWildcardArgumentMiddle();

    abstract Outer<String>.Inner<Integer> stringOwnerInner();

    abstract Outer<Number>.Middle<Integer> concreteMiddle();

    abstract Outer<? extends Number>.Inner<Integer> extendsNumberOwnerInner();

    abstract Outer<?>.Inner<Integer> unboundedOwnerInner();

    abstract ArrayList<? extends Number[]> numberArrayList();
  }

  /**
   * Returns the Randoop type for the return type of the given method of {@link TypeHolder}.
   *
   * @param methodName a method name of {@link TypeHolder}
   * @return the return type of the method
   * @throws NoSuchMethodException if {@link TypeHolder} has no method named {@code methodName}
   */
  private static InstantiatedType returnType(String methodName) throws NoSuchMethodException {
    return (InstantiatedType)
        Type.forType(TypeHolder.class.getDeclaredMethod(methodName).getGenericReturnType());
  }

  /**
   * An owner type in declaration form, as {@code Outer<T>} in {@code Outer<T>.Inner<Integer>}, has
   * its own type parameters as type arguments, which are compared with the type arguments of the
   * other owner type.
   */
  @Test
  public void testSubtypeOfMemberOfDeclarationFormOwner() throws NoSuchMethodException {
    ClassOrInterfaceType.forClass(Outer.Inner.class);
    InstantiatedType declarationOwner =
        (InstantiatedType)
            Type.forType(
                Outer.class.getDeclaredMethod("declarationOwnerInner").getGenericReturnType());
    // The bound of `T` is `Object`, so `? extends Number` does not contain `T`.
    assertFalse(declarationOwner.isSubtypeOfOrEqualTo(returnType("extendsNumberOwnerInner")));
    assertTrue(declarationOwner.isSubtypeOfOrEqualTo(returnType("unboundedOwnerInner")));
    assertTrue(declarationOwner.isSubtypeOfOrEqualTo(declarationOwner));
  }

  /**
   * The superclass of {@code Outer<? extends Number>.Inner<String>}, where {@code Inner} extends
   * {@code ArrayList<T[]>}, is the upward projection {@code ArrayList<? extends Number[]>}, not an
   * array of a wildcard.
   */
  @Test
  public void testSuperclassOfMemberOfWildcardOwner() throws NoSuchMethodException {
    InstantiatedType inner = returnType("wildcardOwnerInner");
    ClassOrInterfaceType superclass = inner.getSuperclass();
    assertEquals(returnType("numberArrayList"), superclass);
    assertTrue(inner.isSubtypeOfOrEqualTo(superclass));
  }

  @Test
  public void testCaptureConversionOfMemberOfWildcardOwner() throws NoSuchMethodException {
    InstantiatedType middle = returnType("wildcardOwnerMiddle");
    InstantiatedType captured = middle.applyCaptureConversion();
    assertTrue(captured.hasCaptureVariable());
    assertFalse(captured.hasWildcardArgument());
    assertEquals(middle.getTypeArguments(), captured.getTypeArguments());
  }

  @Test
  public void testCaptureConversionOfWildcardArgumentOfMember() throws NoSuchMethodException {
    InstantiatedType middle = returnType("wildcardArgumentMiddle");
    InstantiatedType captured = middle.applyCaptureConversion();
    assertFalse(captured.hasWildcardArgument());
    ReferenceType argument =
        ((ReferenceArgument) captured.getTypeArguments().get(0)).getReferenceType();
    assertTrue(argument.isCaptureVariable());
    // The bound of `U` is `T`, which the enclosing type `Outer<String>` maps to `String`.
    assertTrue(
        ((CaptureTypeVariable) argument)
            .getUpperTypeBound()
            .isSubtypeOfOrEqualTo(new EagerReferenceBound(JavaTypes.STRING_TYPE)));
  }

  @Test
  public void testCaptureConversionOfWildcardArgumentOfMemberOfWildcardOwner()
      throws NoSuchMethodException {
    InstantiatedType middle = returnType("wildcardOwnerWildcardArgumentMiddle");
    InstantiatedType captured = middle.applyCaptureConversion();
    assertFalse(captured.hasWildcardArgument());
    ReferenceType argument =
        ((ReferenceArgument) captured.getTypeArguments().get(0)).getReferenceType();
    assertTrue(argument.isCaptureVariable());
    // The bound of `U` is `T`, which the captured enclosing type maps to the capture of
    // `? extends Number`.
    ReferenceType ownerArgument =
        ((ReferenceArgument) ((InstantiatedType) captured.enclosingType).getTypeArguments().get(0))
            .getReferenceType();
    assertTrue(ownerArgument.isCaptureVariable());
    assertTrue(
        ((CaptureTypeVariable) argument)
            .getUpperTypeBound()
            .isSubtypeOfOrEqualTo(new EagerReferenceBound(ownerArgument)));
  }

  @Test
  public void testTypeSubstitutionOfMemberOfParameterizedType() throws NoSuchMethodException {
    Substitution substitution = returnType("stringOwnerInner").getTypeSubstitution();
    TypeVariable outerParameter = TypeVariable.forType(Outer.class.getTypeParameters()[0]);
    TypeVariable innerParameter = TypeVariable.forType(Outer.Inner.class.getTypeParameters()[0]);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(outerParameter));
    assertEquals(JavaTypes.INT_TYPE.toBoxedPrimitive(), substitution.get(innerParameter));

    Substitution middleSubstitution = returnType("concreteMiddle").getTypeSubstitution();
    // The substitution maps the type parameters of both Middle and its enclosing class Outer.
    assertEquals(
        ClassOrInterfaceType.forClass(Integer.class),
        middleSubstitution.get(TypeVariable.forType(Outer.Middle.class.getTypeParameters()[0])));
    assertEquals(
        ClassOrInterfaceType.forClass(Number.class),
        middleSubstitution.get(TypeVariable.forType(Outer.class.getTypeParameters()[0])));

    // As for a wildcard type argument of the member class, there is no substitution for a wildcard
    // type argument of the enclosing type.
    assertNull(returnType("wildcardOwnerInner").getTypeSubstitution());
    assertNull(returnType("wildcardArgumentMiddle").getTypeSubstitution());
  }

  /**
   * A generic class with a generic member class and a non-generic member class that extends it.
   *
   * @param <T> the type parameter
   */
  static class DerivedOuter<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    class Base<U> {}

    /** A non-generic member class that extends a generic member class. */
    class Derived extends Base<String> {}
  }

  /** Methods whose return types are used in {@link #testInstantiatedMemberGoalOfWildcardOwner}. */
  @SuppressWarnings("unused")
  abstract static class DerivedHolder {
    abstract DerivedOuter<?>.Derived wildcardDerived();

    abstract <X, U> DerivedOuter<X>.Base<U> genericBase();
  }

  /**
   * Matching a member class of a wildcard-parameterized type against an instantiated member class
   * goal binds the type parameter of the enclosing goal type and the goal's own type argument from
   * the same capture of the wildcard.
   */
  @Test
  public void testInstantiatedMemberGoalOfWildcardOwner() throws NoSuchMethodException {
    ClassOrInterfaceType derived =
        ClassOrInterfaceType.forType(
            DerivedHolder.class.getDeclaredMethod("wildcardDerived").getGenericReturnType());
    java.lang.reflect.Method genericBaseMethod =
        DerivedHolder.class.getDeclaredMethod("genericBase");
    ClassOrInterfaceType goal =
        ClassOrInterfaceType.forType(genericBaseMethod.getGenericReturnType());
    assertTrue(goal instanceof InstantiatedType);
    assertTrue(derived instanceof NonParameterizedType);
    Substitution substitution = derived.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    TypeVariable x = TypeVariable.forType(genericBaseMethod.getTypeParameters()[0]);
    TypeVariable u = TypeVariable.forType(genericBaseMethod.getTypeParameters()[1]);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(u));
    // X is bound to the capture of the wildcard, not to a type such as Object.
    assertTrue(substitution.get(x) instanceof CaptureTypeVariable);
  }

  /**
   * A generic class with a generic member class, which no other test looks up, so that the
   * declaration of the member class is first created by the conversion of a reflection type.
   *
   * @param <T> the type parameter
   */
  static class UncachedOuter<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    class Inner<U> {}
  }

  /** Methods whose return types are used in {@link #testDeclarationOfReflectedMemberType}. */
  @SuppressWarnings("unused")
  abstract static class UncachedHolder {
    abstract UncachedOuter<String>.Inner<Integer> stringInner();
  }

  /**
   * The declaration of a generic member class has the type parameters of its enclosing class even
   * if it is first created for a reflected type such as {@code Outer<String>.Inner<Integer>}.
   */
  @Test
  public void testDeclarationOfReflectedMemberType() throws NoSuchMethodException {
    InstantiatedType reflected =
        (InstantiatedType)
            Type.forType(
                UncachedHolder.class.getDeclaredMethod("stringInner").getGenericReturnType());
    GenericClassType declaration = reflected.getGenericClassType();
    assertEquals(2, declaration.getTypeParameters().size());
    InstantiatedType instantiated =
        declaration.instantiate(
            JavaTypes.STRING_TYPE, ClassOrInterfaceType.forClass(Integer.class));
    assertTrue(instantiated.isMemberClass());
    // The reflected owner type is on the reflected type only.
    assertTrue(declaration.isGenericForm());
  }
}
