package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.junit.Test;

/** Tests {@link LazyParameterBound}. */
public class LazyParameterBoundTest {

  /**
   * A type parameter whose bound contains the type parameter and, nested in a type argument,
   * another type parameter.
   *
   * @param <U> the type parameter that occurs nested in the bound
   * @param <T> the type parameter with the bound
   */
  static class OtherNestedArgumentBound<U, T extends Map<List<U>, T>> {}

  @Test
  public void testSubstituteWithoutNestedVariable() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(OtherNestedArgumentBound.class).getTypeParameters();
    TypeVariable u = parameters.get(0);
    TypeVariable t = parameters.get(1);
    ParameterBound bound = t.getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    // The substitution does not map U, which occurs in the bound.  U remains a type variable in
    // the result, rather than becoming a null type argument.
    ParameterBound substituted = bound.substitute(new Substitution(t, JavaTypes.STRING_TYPE));
    assertTrue(
        "bound " + substituted + " should be lazy since it contains a type variable",
        substituted instanceof LazyReferenceBound);
    assertEquals(
        GenericClassType.forClass(Map.class)
            .instantiate(
                GenericClassType.forClass(List.class).instantiate(u), JavaTypes.STRING_TYPE),
        ((ReferenceBound) substituted).getBoundType());
  }

  /**
   * A type parameter whose self-referential bound contains an array of the type parameter.
   *
   * @param <T> the type parameter
   */
  static class ArrayArgumentBound<T extends List<T[]>> {}

  @Test
  public void testSubstituteNullTypeForArrayComponent() {
    TypeVariable t = GenericClassType.forClass(ArrayArgumentBound.class).getTypeParameters().get(0);
    ParameterBound bound = t.getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    ParameterBound substituted = bound.substitute(new Substitution(t, JavaTypes.NULL_TYPE));
    assertEquals(
        GenericClassType.forClass(List.class)
            .instantiate(ArrayType.ofComponentType(JavaTypes.NULL_TYPE)),
        ((ReferenceBound) substituted).getBoundType());
  }

  /** Fields whose types are used in tests. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class FieldTypes {
    /** A wildcard whose upper bound is a generic array type that contains no type variable. */
    List<? extends List<String>[]> arrayOfListWildcard;
  }

  @Test
  public void testGenericArrayBoundWithoutTypeVariable() throws NoSuchFieldException {
    java.lang.reflect.ParameterizedType fieldType =
        (java.lang.reflect.ParameterizedType)
            FieldTypes.class.getDeclaredField("arrayOfListWildcard").getGenericType();
    java.lang.reflect.WildcardType wildcard =
        (java.lang.reflect.WildcardType) fieldType.getActualTypeArguments()[0];
    ParameterBound bound = ParameterBound.forTypes(new HashSet<>(0), wildcard.getUpperBounds());
    // The bound contains no type variable, so it is eager, and a substitution does not change it.
    assertTrue(bound instanceof EagerReferenceBound);
    ArrayType arrayOfList =
        ArrayType.ofComponentType(
            GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE));
    assertEquals(new EagerReferenceBound(arrayOfList), bound.substitute(Substitution.EMPTY));
    assertTrue(bound.isUpperBound(arrayOfList, Substitution.EMPTY));
    assertFalse(bound.isUpperBound(JavaTypes.STRING_TYPE, Substitution.EMPTY));
  }

  @Test
  public void testNullTypeCannotInstantiateArrayComponentBound() {
    TypeVariable t = GenericClassType.forClass(ArrayArgumentBound.class).getTypeParameters().get(0);
    // The null type is a subtype of List<NullType[]>, as of every reference type.  But the bound
    // check accepts, for a parameterized bound such as List<NullType[]>, only a class or interface
    // type that has a matching supertype, as it does for a bound such as T extends List<T>.
    assertFalse(t.canBeInstantiatedBy(JavaTypes.NULL_TYPE));
  }

  @Test
  public void testReferenceBoundWithNullTypeForArrayComponent() {
    TypeVariable t = GenericClassType.forClass(ArrayArgumentBound.class).getTypeParameters().get(0);
    ReferenceBound bound = ReferenceBound.forTypeLazyIfGeneric(ArrayType.ofComponentType(t));
    assertTrue(bound instanceof LazyReferenceBound);
    Substitution nullSubstitution = new Substitution(t, JavaTypes.NULL_TYPE);
    ArrayType stringArray = ArrayType.ofComponentType(JavaTypes.STRING_TYPE);
    // The substituted bound is NullType[], which is a subtype of String[].  String[] is not a
    // subtype of NullType[].
    assertTrue(bound.isLowerBound(stringArray, nullSubstitution));
    assertFalse(bound.isUpperBound(stringArray, nullSubstitution));
    assertFalse(bound.isUpperBound(new EagerReferenceBound(stringArray), nullSubstitution));
  }

  /**
   * A type parameter whose bound contains, in a type argument, an array of the type parameter, and
   * another type parameter.
   *
   * @param <K> the other type parameter
   * @param <U> the type parameter with the bound
   */
  static class NestedArrayArgumentBound<K, U extends Map<K, U[]>> {}

  @Test
  public void testSubstituteNullTypeForNestedArrayComponent() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(NestedArrayArgumentBound.class).getTypeParameters();
    TypeVariable k = parameters.get(0);
    TypeVariable u = parameters.get(1);
    // Substituting for K leaves the bound lazy:  Map<String, U[]>.
    ParameterBound bound =
        u.getUpperTypeBound().substitute(new Substitution(k, JavaTypes.STRING_TYPE));
    assertTrue(bound instanceof LazyReferenceBound);
    // Substituting the null type for U resolves the bound to Map<String, NullType[]>.
    Substitution nullSubstitution = new Substitution(u, JavaTypes.NULL_TYPE);
    assertEquals(
        GenericClassType.forClass(Map.class)
            .instantiate(JavaTypes.STRING_TYPE, ArrayType.ofComponentType(JavaTypes.NULL_TYPE)),
        ((ReferenceBound) bound.substitute(nullSubstitution)).getBoundType());
    // As in testNullTypeCannotInstantiateArrayComponentBound, the null type is not within the
    // parameterized bound, because the null type is not a class or interface type, even though it
    // is a subtype of the bound type.  Neither comparison throws an exception.
    assertFalse(bound.isUpperBound(JavaTypes.NULL_TYPE, nullSubstitution));
    assertFalse(bound.isLowerBound(JavaTypes.NULL_TYPE, nullSubstitution));
  }

  /**
   * A type parameter whose bound has a wildcard bounded by an array of another type parameter.
   *
   * @param <T> the component type
   * @param <U> the type parameter with the bound
   */
  static class WildcardArrayOfSiblingBound<T, U extends List<? extends T[]>> {}

  /**
   * A type parameter, to substitute for another one.
   *
   * @param <V> the type parameter
   */
  static class OneParameter<V> {}

  @Test
  public void testSubstituteVariableThenNullTypeForArrayComponent() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(WildcardArrayOfSiblingBound.class).getTypeParameters();
    TypeVariable t = parameters.get(0);
    TypeVariable u = parameters.get(1);
    TypeVariable v = GenericClassType.forClass(OneParameter.class).getTypeParameters().get(0);
    ParameterBound bound = u.getUpperTypeBound().substitute(new Substitution(t, v));
    // Substituting the null type resolves the array bound, as substituting String does.
    ParameterBound nullBound = bound.substitute(new Substitution(v, JavaTypes.NULL_TYPE));
    assertEquals(
        u.getUpperTypeBound().substitute(new Substitution(t, JavaTypes.NULL_TYPE)), nullBound);
    // The bound is List<? extends NullType[]>.
    InstantiatedType nullBoundType = (InstantiatedType) ((ReferenceBound) nullBound).getBoundType();
    WildcardArgument wildcard = (WildcardArgument) nullBoundType.getTypeArguments().get(0);
    assertTrue(wildcard.hasUpperBound());
    assertEquals(
        ArrayType.ofComponentType(JavaTypes.NULL_TYPE),
        ((ReferenceBound) wildcard.getTypeBound()).getBoundType());
    ParameterBound stringBound = bound.substitute(new Substitution(v, JavaTypes.STRING_TYPE));
    assertEquals(
        u.getUpperTypeBound().substitute(new Substitution(t, JavaTypes.STRING_TYPE)), stringBound);
  }

  /**
   * A type parameter whose bound contains an array of a parameterized type with a concrete array
   * type argument.
   *
   * @param <T> the type parameter
   */
  static class ConcreteArrayArgumentBound<T extends List<Map<T, String[]>[]>> {}

  /** A class that satisfies the bound of {@link ConcreteArrayArgumentBound}. */
  @SuppressWarnings("serial")
  static class ConcreteArrayArgumentList
      extends ArrayList<Map<ConcreteArrayArgumentList, String[]>[]> {}

  /**
   * A type parameter whose bound has a wildcard bounded below by a type parameter with a recursive
   * bound that mentions another type parameter.
   *
   * @param <T> a type parameter
   * @param <U> a type parameter bounded by {@code Map<T, U>}
   * @param <W> a type parameter bounded by {@code List<? super U>}
   */
  static class LowerWildcardOfRecursiveBound<T, U extends Map<T, U>, W extends List<? super U>> {}

  @Test
  public void testSubstituteIntoLowerWildcardVariable() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(LowerWildcardOfRecursiveBound.class).getTypeParameters();
    TypeVariable t = parameters.get(0);
    TypeVariable u = parameters.get(1);
    TypeVariable w = parameters.get(2);
    ParameterBound bound =
        w.getUpperTypeBound().substitute(new Substitution(t, JavaTypes.STRING_TYPE));
    InstantiatedType boundType = (InstantiatedType) ((ReferenceBound) bound).getBoundType();
    WildcardArgument wildcard = (WildcardArgument) boundType.getTypeArguments().get(0);
    assertFalse(wildcard.hasUpperBound());
    // The bound of U in the wildcard is Map<String, U>.
    TypeVariable substitutedU =
        (TypeVariable) ((ReferenceBound) wildcard.getTypeBound()).getBoundType();
    assertEquals(u, substitutedU);
    assertEquals(
        GenericClassType.forClass(Map.class).instantiate(JavaTypes.STRING_TYPE, u),
        ((ReferenceBound) substitutedU.getUpperTypeBound()).getBoundType());
  }

  /**
   * A type parameter whose bound has a generic array type as a type argument. The bound mentions
   * the type parameter itself, so the bound is lazy. Java does not permit a generic array type as
   * the bound itself.
   *
   * @param <T> the component type
   * @param <U> the type parameter with the bound
   */
  static class ArrayOfSiblingBound<T, U extends Map<U, T[]>> {}

  @Test
  public void testSubstituteWildcardForArrayComponent() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(ArrayOfSiblingBound.class).getTypeParameters();
    TypeVariable t = parameters.get(0);
    TypeVariable u = parameters.get(1);
    ParameterBound bound = u.getUpperTypeBound();
    assertTrue(bound.getClass() + " " + bound, bound instanceof LazyParameterBound);
    // A substitution can map a type variable to a wildcard, as when a supertype is instantiated by
    // a wildcard type argument.  The type argument of the bound is materialized as an array of the
    // wildcard.
    WildcardType wildcard = new WildcardType(new EagerReferenceBound(JavaTypes.OBJECT_TYPE), true);
    ParameterBound substituted = bound.substitute(new Substitution(t, wildcard));
    assertTrue(String.valueOf(substituted), substituted instanceof ReferenceBound);
    assertEquals(
        GenericClassType.forClass(Map.class).instantiate(u, ArrayType.ofComponentType(wildcard)),
        ((ReferenceBound) substituted).getBoundType());
  }

  @Test
  public void testConcreteArrayTypeArgument() {
    TypeVariable t =
        GenericClassType.forClass(ConcreteArrayArgumentBound.class).getTypeParameters().get(0);
    assertTrue(
        t.canBeInstantiatedBy(ClassOrInterfaceType.forClass(ConcreteArrayArgumentList.class)));
  }

  /**
   * A generic class one of whose type parameters has a bound that mentions the other.
   *
   * @param <T> a type parameter whose bound mentions {@code U}
   * @param <U> a type parameter
   */
  @SuppressWarnings("UnusedTypeParameter") // only the type parameters are of interest
  static class ComparableOwner<T extends Comparable<U>, U> {

    /** A member class that declares no type parameters. */
    class Inner {}

    /**
     * A member class whose type parameter has a bound with an owner type in declaration form.
     *
     * @param <X> a type parameter whose bound is {@code ComparableOwner<T, U>.Inner}
     */
    class Holder<X extends Inner> {}
  }

  /**
   * Tests that substituting into a bound {@code ComparableOwner<T, U>.Inner}, whose owner type is
   * in declaration form, applies the substitution to the bound of {@code T}, which the substitution
   * does not instantiate.
   */
  @Test
  public void testSubstituteDeclarationFormOwnerBound() {
    java.lang.reflect.Type innerType =
        ComparableOwner.Holder.class.getTypeParameters()[0].getBounds()[0];
    LazyParameterBound bound = new LazyParameterBound(innerType);
    TypeVariable u = GenericClassType.forClass(ComparableOwner.class).getTypeParameters().get(1);
    ParameterBound substituted = bound.substitute(new Substitution(u, JavaTypes.STRING_TYPE));
    ClassOrInterfaceType substitutedType =
        (ClassOrInterfaceType) ((ReferenceBound) substituted).getBoundType();
    InstantiatedType owner = (InstantiatedType) substitutedType.enclosingType;
    List<ReferenceType> ownerArguments = owner.getReferenceArguments();
    assertEquals(JavaTypes.STRING_TYPE, ownerArguments.get(1));
    TypeVariable t = (TypeVariable) ownerArguments.get(0);
    assertEquals(
        GenericClassType.forClass(Comparable.class).instantiate(JavaTypes.STRING_TYPE),
        ((ReferenceBound) t.getUpperTypeBound()).getBoundType());
  }

  /** A non-generic class with a generic member class. */
  static class Plain {
    /**
     * A generic member class of a non-generic class.
     *
     * @param <U> the type parameter
     */
    class Inner<U> {}
  }

  /**
   * A type parameter whose bound is a generic member class of a non-generic class.
   *
   * @param <T> the type parameter
   */
  static class MemberOfPlainBound<T extends Plain.Inner<T>> {}

  /** A field whose type is the bound of {@link MemberOfPlainBound}, instantiated with String. */
  Plain.Inner<String> plainInnerString;

  @Test
  public void testSubstituteMemberClassOfNonGenericClass() throws NoSuchFieldException {
    TypeVariable t = GenericClassType.forClass(MemberOfPlainBound.class).getTypeParameters().get(0);
    ParameterBound bound = t.getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    ParameterBound substituted = bound.substitute(new Substitution(t, JavaTypes.STRING_TYPE));
    ClassOrInterfaceType expected =
        ClassOrInterfaceType.forType(
            LazyParameterBoundTest.class.getDeclaredField("plainInnerString").getGenericType());
    assertEquals(expected, ((ReferenceBound) substituted).getBoundType());
  }
}
