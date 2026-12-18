package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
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
   * A generic class with a generic member class, which has a member class.
   *
   * @param <A> the type parameter
   */
  static class MemberOuter<A> {
    /**
     * A generic member class.
     *
     * @param <B> the type parameter
     */
    class Middle<B> {
      /** A member class with no type parameters of its own. */
      class Deep {}
    }
  }

  /**
   * Type parameters whose recursive bounds differ only in the owner type of a generic member class.
   *
   * @param <U> a type parameter bounded by {@code List<MemberOuter<String>.Middle<U>.Deep>}
   * @param <V> a type parameter bounded by {@code List<MemberOuter<Long>.Middle<U>.Deep>}
   */
  static class OwnerOfGenericMemberBound<
      U extends List<MemberOuter<String>.Middle<U>.Deep>,
      V extends List<MemberOuter<Long>.Middle<U>.Deep>> {}

  /**
   * Returns the enclosing type of the enclosing type of the type argument of the given bound, whose
   * type is {@code List<MemberOuter<X>.Middle<U>.Deep>}.
   *
   * @param bound the bound
   * @return the type {@code MemberOuter<X>} in the bound
   */
  private static ClassOrInterfaceType getOuterOfDeep(ReferenceBound bound) {
    InstantiatedType list = (InstantiatedType) bound.getBoundType();
    ClassOrInterfaceType deep =
        (ClassOrInterfaceType)
            ((ReferenceArgument) list.getTypeArguments().get(0)).getReferenceType();
    ClassOrInterfaceType middle = deep.enclosingType;
    assertTrue(middle != null);
    return middle.enclosingType;
  }

  /** Converting a bound preserves the owner type of a generic member class. */
  @Test
  public void testOwnerOfGenericMemberClassPreserved() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(OwnerOfGenericMemberBound.class).getTypeParameters();
    ParameterBound uBound = parameters.get(0).getUpperTypeBound();
    ParameterBound vBound = parameters.get(1).getUpperTypeBound();
    assertTrue(uBound instanceof LazyParameterBound);
    assertTrue(vBound instanceof LazyParameterBound);
    ReferenceBound uConverted = ((LazyParameterBound) uBound).toReferenceBound();
    ReferenceBound vConverted = ((LazyParameterBound) vBound).toReferenceBound();
    GenericClassType outer = GenericClassType.forClass(MemberOuter.class);
    assertEquals(outer.instantiate(JavaTypes.STRING_TYPE), getOuterOfDeep(uConverted));
    assertEquals(outer.instantiate(ReferenceType.forClass(Long.class)), getOuterOfDeep(vConverted));
    assertFalse(Subtyping.isIdentical(uConverted.getBoundType(), vConverted.getBoundType()));
  }

  /**
   * A generic class with a member class, and a member class whose type parameter's bound contains
   * the first member class with a declaration-form owner.
   *
   * @param <A> the type parameter
   */
  static class DeclarationOwner<A> {
    /**
     * A generic member class.
     *
     * @param <B> the type parameter
     */
    class Inner<B> {}

    /**
     * A member class whose type parameter's bound is {@code List<DeclarationOwner<A>.Inner<T>>}.
     *
     * @param <T> the type parameter
     */
    class Holder<T extends List<Inner<T>>> {}

    /** A member class with no type parameters of its own. */
    class Plain {}

    /**
     * A member class whose type parameter's bound is {@code List<DeclarationOwner<A>.Plain>}.
     *
     * @param <T> the type parameter
     */
    class PlainHolder<T extends List<Plain>> {}
  }

  /**
   * Substituting a copy of a type parameter with other bounds into the declaration-form owner of a
   * non-generic member class keeps the copy, rather than restoring the declaration.
   */
  @Test
  public void testDeclarationFormOwnerOfNonGenericMemberKeepsSubstitutedCopy() {
    TypeVariable a = GenericClassType.forClass(DeclarationOwner.class).getTypeParameters().get(0);
    // The bound of PlainHolder's type parameter does not mention that type parameter, so
    // TypeVariable.forType gives it an eager bound.  Construct the lazy bound directly.
    ParameterBound bound =
        new LazyParameterBound(
            DeclarationOwner.PlainHolder.class.getTypeParameters()[0].getBounds()[0]);
    TypeVariable aCopy =
        a.createCopyWithBounds(
            a.getLowerTypeBound(), new EagerReferenceBound(ReferenceType.forClass(Number.class)));
    ParameterBound substituted = bound.substitute(new Substitution(a, aCopy));
    InstantiatedType list = (InstantiatedType) ((ReferenceBound) substituted).getBoundType();
    ClassOrInterfaceType plain =
        (ClassOrInterfaceType)
            ((ReferenceArgument) list.getTypeArguments().get(0)).getReferenceType();
    ClassOrInterfaceType owner = plain.enclosingType;
    ReferenceType ownerArgument =
        ((ReferenceArgument) owner.getTypeArguments().get(0)).getReferenceType();
    assertTrue(TypeVariable.areIdentical(aCopy, ownerArgument));
  }

  /**
   * Substituting a copy of a type parameter with other bounds into a declaration-form owner keeps
   * the copy, rather than restoring the declaration.
   */
  @Test
  public void testDeclarationFormOwnerKeepsSubstitutedCopy() {
    TypeVariable a = GenericClassType.forClass(DeclarationOwner.class).getTypeParameters().get(0);
    // GenericClassType.getTypeParameters() lists the enclosing class's parameter A first, so use
    // the declared parameter of Holder directly.
    TypeVariable t = TypeVariable.forType(DeclarationOwner.Holder.class.getTypeParameters()[0]);
    ParameterBound bound = t.getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    TypeVariable aCopy =
        a.createCopyWithBounds(
            a.getLowerTypeBound(), new EagerReferenceBound(ReferenceType.forClass(Number.class)));
    List<TypeVariable> variables = new ArrayList<>();
    variables.add(t);
    variables.add(a);
    List<ReferenceType> types = new ArrayList<>();
    types.add(JavaTypes.STRING_TYPE);
    types.add(aCopy);
    ParameterBound substituted = bound.substitute(new Substitution(variables, types));
    InstantiatedType list = (InstantiatedType) ((ReferenceBound) substituted).getBoundType();
    ClassOrInterfaceType inner =
        (ClassOrInterfaceType)
            ((ReferenceArgument) list.getTypeArguments().get(0)).getReferenceType();
    ClassOrInterfaceType owner = inner.enclosingType;
    assertTrue(owner instanceof InstantiatedType);
    ReferenceType ownerArgument =
        ((ReferenceArgument) owner.getTypeArguments().get(0)).getReferenceType();
    assertTrue(TypeVariable.areIdentical(aCopy, ownerArgument));
  }

  /**
   * A class with a field whose type is a generic array type.
   *
   * @param <T> the component type of the field
   * @param <U> another type parameter
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class VariableArrayField<T, U> {
    /** A field whose type is the generic array type {@code T[]}. */
    T[] array;
  }

  /** A lazy bound-to-bound lower-bound comparison applies the substitution only once. */
  @Test
  public void testLowerBoundComparisonSubstitutesOnce() throws NoSuchFieldException {
    java.lang.reflect.Type arrayType =
        VariableArrayField.class.getDeclaredField("array").getGenericType();
    assertTrue(arrayType instanceof java.lang.reflect.GenericArrayType);
    LazyParameterBound bound = new LazyParameterBound(arrayType);
    List<TypeVariable> parameters =
        GenericClassType.forClass(VariableArrayField.class).getTypeParameters();
    TypeVariable t = parameters.get(0);
    TypeVariable u = parameters.get(1);
    EagerReferenceBound stringArray =
        new EagerReferenceBound(ArrayType.ofComponentType(JavaTypes.STRING_TYPE));
    // T := String makes the bound String[].
    assertTrue(bound.isLowerBound(stringArray, new Substitution(t, JavaTypes.STRING_TYPE)));
    // T := U makes the bound U[], which is not a lower bound of String[], though U := String.
    Substitution chain = new Substitution(parameters, u, JavaTypes.STRING_TYPE);
    assertFalse(bound.isLowerBound(stringArray, chain));
  }

  /**
   * A generic class whose second type parameter's bound mentions the first, with a member class
   * that has no type parameters of its own.
   *
   * @param <A> the first type parameter
   * @param <B> the second type parameter, bounded by {@code List<A>}
   */
  static class BoundedDeclarationOwner<A, B extends List<A>> {
    /** A member class with no type parameters of its own. */
    class Plain {}

    /**
     * A member class whose type parameter's bound is {@code Map<T, BoundedDeclarationOwner<A,
     * B>.Plain>}.
     *
     * @param <T> the type parameter
     */
    class Holder<T extends Map<T, Plain>> {}
  }

  /**
   * Substituting into a declaration-form owner of a member class that has no type parameters of its
   * own also substitutes into the bounds of the type parameters of the owner that the substitution
   * does not map: substituting {@code String} for {@code A} in {@code BoundedDeclarationOwner<A,
   * B>.Plain} gives {@code B} the bound {@code List<String>}.
   */
  @Test
  public void testDeclarationFormOwnerOfNonGenericMemberSubstitutesBounds() {
    TypeVariable a = TypeVariable.forType(BoundedDeclarationOwner.class.getTypeParameters()[0]);
    TypeVariable t =
        TypeVariable.forType(BoundedDeclarationOwner.Holder.class.getTypeParameters()[0]);
    ParameterBound bound = t.getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    ParameterBound substituted = bound.substitute(new Substitution(a, JavaTypes.STRING_TYPE));
    InstantiatedType map = (InstantiatedType) ((ReferenceBound) substituted).getBoundType();
    ClassOrInterfaceType plain =
        (ClassOrInterfaceType)
            ((ReferenceArgument) map.getTypeArguments().get(1)).getReferenceType();
    ClassOrInterfaceType owner = plain.enclosingType;
    assertTrue(owner != null);
    List<TypeArgument> ownerArguments = owner.getTypeArguments();
    assertEquals(
        JavaTypes.STRING_TYPE, ((ReferenceArgument) ownerArguments.get(0)).getReferenceType());
    TypeVariable b = (TypeVariable) ((ReferenceArgument) ownerArguments.get(1)).getReferenceType();
    assertEquals(
        JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE),
        ((ReferenceBound) b.getUpperTypeBound()).getBoundType());
  }

  @Test
  public void testObjectIsUpperBoundOfLazyBound() {
    TypeVariable t =
        GenericClassType.forClass(OtherNestedArgumentBound.class).getTypeParameters().get(1);
    ParameterBound bound = t.getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    // Object is an upper bound of every reference type, including the type of a lazy bound.
    assertTrue(
        new EagerReferenceBound(JavaTypes.OBJECT_TYPE).isUpperBound(bound, Substitution.EMPTY));
    assertFalse(
        new EagerReferenceBound(JavaTypes.STRING_TYPE).isUpperBound(bound, Substitution.EMPTY));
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
    /** A wildcard whose upper bound is an array of a member class of a parameterized type. */
    List<? extends Outer<String>.Inner[]> arrayOfMemberWildcard;
  }

  /**
   * A generic class with an inner class.
   *
   * @param <T> the type parameter
   */
  static class Outer<T> {
    /** An inner class that declares no type parameters. */
    class Inner {}
  }

  @Test
  public void testMemberClassArrayBoundWithEmptySubstitution() throws NoSuchFieldException {
    java.lang.reflect.ParameterizedType fieldType =
        (java.lang.reflect.ParameterizedType)
            FieldTypes.class.getDeclaredField("arrayOfMemberWildcard").getGenericType();
    java.lang.reflect.WildcardType wildcard =
        (java.lang.reflect.WildcardType) fieldType.getActualTypeArguments()[0];
    ParameterBound bound = new LazyParameterBound(wildcard.getUpperBounds()[0]);
    // Converting Outer<String>.Inner does not create a GenericClassType for Inner, which declares
    // no type parameters and for which GenericClassType.forClass would throw.
    ParameterBound substituted = bound.substitute(Substitution.EMPTY);
    assertTrue(substituted instanceof ReferenceBound);
    ReferenceType boundType = ((ReferenceBound) substituted).getBoundType();
    assertTrue(boundType.isArray());
    ClassOrInterfaceType elementType =
        (ClassOrInterfaceType) ((ArrayType) boundType).getComponentType();
    assertTrue(elementType.isParameterized());
    assertEquals(
        TypeArgument.forType(JavaTypes.STRING_TYPE),
        elementType.enclosingType.getTypeArguments().get(0));
    assertTrue(bound.isUpperBound(boundType, Substitution.EMPTY));
    assertFalse(bound.isUpperBound(JavaTypes.STRING_TYPE, Substitution.EMPTY));
  }

  /**
   * A generic class with member classes.
   *
   * @param <T> the type parameter
   */
  static class GenericOuter<T> {
    /** A non-generic member class of a generic class. */
    class Inner {}

    /**
     * A generic member class of a generic class.
     *
     * @param <V> the type parameter
     */
    class Holder<V> {}
  }

  /** Fields whose types contain no type variable. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class TypesWithoutVariables {
    /** A generic array type. */
    List<String>[] genericArray;

    /** A non-generic member class of a generic class. */
    GenericOuter<String>.Inner memberClass;

    /** A generic member class of a generic class. */
    GenericOuter<String>.Holder<Integer> genericMemberClass;

    /** A parameterized type. */
    List<String> parameterized;
  }

  /**
   * {@link ParameterBound#forType(java.util.Set, java.lang.reflect.Type)} creates an eager bound
   * for a type that contains no type variable. This tests a {@link LazyParameterBound} for such a
   * type, which an empty substitution must materialize.
   */
  @Test
  public void testBoundWithoutTypeVariable() {
    for (java.lang.reflect.Field field : TypesWithoutVariables.class.getDeclaredFields()) {
      if (field.isSynthetic()) {
        // A coverage tool such as JaCoCo can add a synthetic field.
        continue;
      }
      java.lang.reflect.Type type = field.getGenericType();
      ReferenceType referenceType = ReferenceType.forType(type);
      LazyParameterBound bound = new LazyParameterBound(type);
      assertEquals(
          field.getName(),
          new EagerReferenceBound(referenceType),
          bound.substitute(Substitution.EMPTY));
      assertTrue(field.getName(), bound.isUpperBound(referenceType, Substitution.EMPTY));
      assertTrue(field.getName(), bound.isLowerBound(referenceType, Substitution.EMPTY));
      assertFalse(field.getName(), bound.isUpperBound(JavaTypes.STRING_TYPE, Substitution.EMPTY));
    }
  }

  /**
   * A generic class with a field whose type is a generic array type.
   *
   * @param <T> the component type of the array
   * @param <U> another type parameter
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class ArrayField<T, U> {
    /** A field whose type is {@code T[]}. */
    T[] array;
  }

  @Test
  public void testTypeComparisonAppliesSubstitutionOnce() throws NoSuchFieldException {
    List<TypeVariable> parameters = GenericClassType.forClass(ArrayField.class).getTypeParameters();
    TypeVariable t = parameters.get(0);
    TypeVariable u = parameters.get(1);
    LazyParameterBound bound =
        new LazyParameterBound(ArrayField.class.getDeclaredField("array").getGenericType());
    ArrayType stringArray = ArrayType.ofComponentType(JavaTypes.STRING_TYPE);

    Substitution direct = new Substitution(t, JavaTypes.STRING_TYPE);
    assertTrue(bound.isUpperBound(stringArray, direct));
    assertTrue(bound.isLowerBound(stringArray, direct));

    // The substitution replaces T[] by U[], in which U stands for itself rather than for String.
    Substitution chained =
        new Substitution(t, u).extend(new Substitution(u, JavaTypes.STRING_TYPE));
    assertFalse(bound.isUpperBound(stringArray, chained));
    assertFalse(bound.isLowerBound(stringArray, chained));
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
   * A class with a field whose type is an array of a type parameter that is bounded by another.
   * (Java does not permit an array type as the bound of a type parameter.)
   *
   * @param <F> the bound of {@code T}
   * @param <T> the component type of the field
   */
  static class ArrayOfBoundedVariable<F, T extends F> {
    /** A field of type {@code T[]}. */
    @SuppressWarnings("UnusedVariable") // the field is read reflectively
    T[] array;
  }

  /**
   * A class whose type parameter is bounded by {@code CharSequence}.
   *
   * @param <E> a type parameter bounded by {@code CharSequence}
   */
  static class CharSequenceBounded<E extends CharSequence> {}

  /**
   * A type variable that the substitution maps a type variable in the bound to keeps its own bound,
   * not the substituted bound of the type variable that it replaces.
   */
  @Test
  public void testLowerBoundKeepsBoundOfReplacementVariable() throws NoSuchFieldException {
    java.lang.reflect.TypeVariable<?>[] parameters =
        ArrayOfBoundedVariable.class.getTypeParameters();
    // T[]
    LazyParameterBound bound =
        new LazyParameterBound(
            ArrayOfBoundedVariable.class.getDeclaredField("array").getGenericType());
    TypeVariable f = TypeVariable.forType(parameters[0]);
    TypeVariable t = TypeVariable.forType(parameters[1]);
    TypeVariable e = TypeVariable.forType(CharSequenceBounded.class.getTypeParameters()[0]);
    ReferenceType charSequenceType = ReferenceType.forClass(CharSequence.class);
    // T := E, F := Number.  The bound is E[], where E is bounded by CharSequence, not by Number.
    Substitution substitution =
        new Substitution(t, e).extend(new Substitution(f, ReferenceType.forClass(Number.class)));
    assertTrue(bound.isLowerBound(ArrayType.ofComponentType(charSequenceType), substitution));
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
   * A type parameter whose bound has a wildcard whose lower bound is a type parameter whose bound
   * mentions another type parameter.
   *
   * @param <X> the type parameter that occurs in the bound of {@code Y}
   * @param <Y> the type parameter that is the lower bound of the wildcard
   * @param <Z> the type parameter with the bound
   */
  static class WildcardLowerBoundVariableBound<
      X, Y extends List<X>, Z extends Map<Z, Comparable<? super Y>>> {}

  @Test
  public void testSubstituteIntoBoundOfWildcardLowerBound() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(WildcardLowerBoundVariableBound.class).getTypeParameters();
    TypeVariable x = parameters.get(0);
    TypeVariable z = parameters.get(2);
    assertTrue(z.getUpperTypeBound() instanceof LazyParameterBound);
    ParameterBound substituted =
        z.getUpperTypeBound().substitute(new Substitution(x, JavaTypes.STRING_TYPE));
    // The bound is now Map<Z, Comparable<? super Y>>, where Y extends List<String>.
    InstantiatedType mapType = (InstantiatedType) ((ReferenceBound) substituted).getBoundType();
    InstantiatedType comparableType =
        (InstantiatedType)
            ((ReferenceArgument) mapType.getTypeArguments().get(1)).getReferenceType();
    ParameterBound wildcardBound =
        ((WildcardArgument) comparableType.getTypeArguments().get(0)).getTypeBound();
    assertTrue(wildcardBound instanceof ReferenceBound);
    TypeVariable y = (TypeVariable) ((ReferenceBound) wildcardBound).getBoundType();
    assertEquals(
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE),
        ((ReferenceBound) y.getUpperTypeBound()).getBoundType());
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
    // A substitution can map a type variable to a wildcard, as when a wildcard type argument
    // instantiates a supertype.  The substitution materializes the type argument of the bound as an
    // array of the wildcard.
    WildcardType wildcard = new WildcardType(new EagerReferenceBound(JavaTypes.OBJECT_TYPE), true);
    ParameterBound substituted = bound.substitute(new Substitution(t, wildcard));
    assertTrue(String.valueOf(substituted), substituted instanceof ReferenceBound);
    assertEquals(
        GenericClassType.forClass(Map.class).instantiate(u, ArrayType.ofComponentType(wildcard)),
        ((ReferenceBound) substituted).getBoundType());
  }

  /** A class that is within the bound of U in {@link ArrayOfSiblingBound}, if T is String. */
  @SuppressWarnings("serial")
  abstract static class SelfMapOfStringArrays
      extends AbstractMap<SelfMapOfStringArrays, String[]> {}

  @Test
  public void testWildcardArrayComponentContainsNoArray() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(ArrayOfSiblingBound.class).getTypeParameters();
    TypeVariable t = parameters.get(0);
    TypeVariable u = parameters.get(1);
    ParameterBound bound = u.getUpperTypeBound();
    ClassOrInterfaceType selfMap = ClassOrInterfaceType.forClass(SelfMapOfStringArrays.class);
    assertTrue(
        bound.isUpperBound(
            selfMap, new Substitution(Arrays.asList(t, u), JavaTypes.STRING_TYPE, selfMap)));
    // For a wildcard T, the bound is Map<SelfMapOfStringArrays, (? extends Object)[]>.  Its type
    // argument `(? extends Object)[]` contains no other type argument, such as String[].  So the
    // bound rejects SelfMapOfStringArrays.  So does Java, after capture conversion replaces the
    // wildcard by a fresh type variable CAP:  Map<SelfMapOfStringArrays, String[]> is not a subtype
    // of Map<SelfMapOfStringArrays, CAP[]>.
    WildcardType wildcard = new WildcardType(new EagerReferenceBound(JavaTypes.OBJECT_TYPE), true);
    assertFalse(
        bound.isUpperBound(selfMap, new Substitution(Arrays.asList(t, u), wildcard, selfMap)));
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

  /**
   * A class with fields whose types contain a type parameter with a recursive bound.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("UnusedVariable") // the tests read the fields reflectively
  static class SelfComparableFields<T extends Comparable<T>> {
    /** A field of type {@code List<List<T>>}. */
    List<List<T>> listOfListField;

    /** A field of type {@code List<? extends List<T>>}. */
    List<? extends List<T>> wildcardListField;
  }

  @Test
  public void testWildcardWithLazyBoundContainsTypeArgument() throws NoSuchFieldException {
    InstantiatedType listOfList =
        (InstantiatedType)
            Type.forType(
                SelfComparableFields.class.getDeclaredField("listOfListField").getGenericType());
    InstantiatedType wildcardList =
        (InstantiatedType)
            Type.forType(
                SelfComparableFields.class.getDeclaredField("wildcardListField").getGenericType());
    WildcardArgument wildcard = (WildcardArgument) wildcardList.getTypeArguments().get(0);
    assertTrue(wildcard.getTypeBound() instanceof LazyParameterBound);
    assertTrue(wildcard.contains(listOfList.getTypeArguments().get(0)));
  }

  /** A non-generic class with a generic inner class. */
  static class PlainOwner {
    /**
     * A generic inner class.
     *
     * @param <T> the type parameter
     */
    class Inner<T> {}
  }

  /**
   * A type parameter whose bound is a generic inner class of a non-generic class.
   *
   * @param <U> the type parameter
   */
  static class PlainOwnerInnerBound<U extends PlainOwner.Inner<U>> {}

  /** Fields whose types are used in {@link #testNonGenericOwnerOfGenericMemberBound}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class PlainOwnerFields {
    /** An instantiation of a generic inner class of a non-generic class. */
    PlainOwner.Inner<String> innerOfString;
  }

  /**
   * A generic class with an inner class that declares no type parameters.
   *
   * @param <A> a type parameter
   * @param <B> a type parameter
   */
  static class Box<A, B> {
    /** An inner class that declares no type parameters. */
    class Inner {}
  }

  /**
   * A generic class with a generic method whose type parameter has a bound that mentions a type
   * parameter of this class.
   *
   * @param <V> a type parameter
   * @param <S> a type parameter
   */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  abstract static class Host<V, S> {
    /** A type whose enclosing type has type arguments {@code V} and {@code Integer}. */
    Box<V, Integer>.Inner vInteger;

    /** A type whose enclosing type has type arguments {@code String} and {@code Integer}. */
    Box<String, Integer>.Inner stringInteger;

    /**
     * A generic method.
     *
     * @param <T> a type parameter
     * @param <U> a type parameter bounded by {@code Box<T, S>.Inner}
     */
    abstract <T, U extends Box<T, S>.Inner> void m();
  }

  /**
   * Applying a substitution to a bound once does not make the siblings of a type parameter that the
   * substitution instantiates stand for themselves.
   */
  @Test
  public void testSiblingStaysUnknownAfterReplacement() throws ReflectiveOperationException {
    List<TypeVariable> hostParameters = GenericClassType.forClass(Host.class).getTypeParameters();
    TypeVariable v = hostParameters.get(0);
    java.lang.reflect.TypeVariable<?>[] methodParameters =
        Host.class.getDeclaredMethod("m").getTypeParameters();
    TypeVariable t = TypeVariable.forType(methodParameters[0]);
    // ParameterBound.forType makes an eager bound for Box<T, S>.Inner, whose type variables do not
    // require a lazy bound, so create the lazy bound directly.
    ParameterBound bound = new LazyParameterBound(methodParameters[1].getBounds()[0]);
    Substitution substitution =
        new Substitution(Arrays.asList(t, v), Arrays.asList(v, JavaTypes.STRING_TYPE));
    // The bound becomes Box<V, S>.Inner.  V stands for itself, but S, a sibling of V, which the
    // substitution instantiates, can be Integer.
    ReferenceType vInteger =
        ReferenceType.forType(Host.class.getDeclaredField("vInteger").getGenericType());
    assertTrue(bound.isUpperBound(vInteger, substitution));
    // V is not substituted a second time.
    ReferenceType stringInteger =
        ReferenceType.forType(Host.class.getDeclaredField("stringInteger").getGenericType());
    assertFalse(bound.isUpperBound(stringInteger, substitution));
  }

  /** Substituting into a bound keeps a non-generic owner of a generic member class. */
  @Test
  public void testNonGenericOwnerOfGenericMemberBound() throws NoSuchFieldException {
    TypeVariable u =
        GenericClassType.forClass(PlainOwnerInnerBound.class).getTypeParameters().get(0);
    ParameterBound bound = u.getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    ReferenceType substituted =
        ((ReferenceBound) bound.substitute(new Substitution(u, JavaTypes.STRING_TYPE)))
            .getBoundType();
    ReferenceType reflected =
        ReferenceType.forType(
            PlainOwnerFields.class.getDeclaredField("innerOfString").getGenericType());
    assertTrue(((ClassOrInterfaceType) substituted).isMemberClass());
    assertEquals(reflected, substituted);
    assertTrue(Subtyping.isSubtypeOrEqual(reflected, substituted, Substitution.EMPTY));
    assertTrue(Subtyping.isSubtypeOrEqual(substituted, reflected, Substitution.EMPTY));
  }

  /**
   * A generic class with a type parameter whose bound is another type parameter, and an inner class
   * that declares no type parameters.
   *
   * @param <A> a type parameter
   * @param <B> a type parameter bounded by {@code A}
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  static class DependentOuter<A, B extends A> {
    /** An inner class that declares no type parameters. */
    class Inner {}

    /** A field whose type is {@code DependentOuter<A, B>.Inner}, with a declaration-form owner. */
    Inner inner;
  }

  /**
   * Substituting into a non-generic member class whose owner is in declaration form substitutes
   * into the bounds of a type parameter of the owner that the substitution does not map.
   */
  @Test
  public void testDeclarationFormOwnerSubstitutesDependentBound() throws NoSuchFieldException {
    List<TypeVariable> parameters =
        GenericClassType.forClass(DependentOuter.class).getTypeParameters();
    TypeVariable a = parameters.get(0);
    LazyParameterBound bound =
        new LazyParameterBound(DependentOuter.class.getDeclaredField("inner").getGenericType());
    ParameterBound substituted = bound.substitute(new Substitution(a, JavaTypes.STRING_TYPE));
    ClassOrInterfaceType inner =
        (ClassOrInterfaceType) ((ReferenceBound) substituted).getBoundType();
    ClassOrInterfaceType owner = inner.enclosingType;
    assertTrue(owner instanceof InstantiatedType);
    List<TypeArgument> ownerArguments = owner.getTypeArguments();
    assertEquals(
        JavaTypes.STRING_TYPE, ((ReferenceArgument) ownerArguments.get(0)).getReferenceType());
    // B remains a type variable, but its bound is String rather than A.
    TypeVariable b = (TypeVariable) ((ReferenceArgument) ownerArguments.get(1)).getReferenceType();
    ParameterBound bBound = b.getUpperTypeBound();
    assertTrue(bBound instanceof ReferenceBound);
    assertEquals(JavaTypes.STRING_TYPE, ((ReferenceBound) bBound).getBoundType());

    // A substitution that changes nothing in the owner leaves the declaration form.
    ParameterBound unchanged = bound.substitute(new Substitution(a, a));
    ReferenceType unchangedType = ((ReferenceBound) unchanged).getBoundType();
    assertTrue(
        TypeVariable.areIdentical(
            ReferenceType.forType(DependentOuter.class.getDeclaredField("inner").getGenericType()),
            unchangedType));
    // areIdentical treats a GenericClassType as the equivalent InstantiatedType, so check the
    // representation of the owner too.
    assertTrue(((ClassOrInterfaceType) unchangedType).enclosingType instanceof GenericClassType);
  }

  /** A generic class with an inner class that declares no type parameters. */
  static class InnerOwner<T> {
    /** An inner class that declares no type parameters. */
    class Inner {}
  }

  /**
   * A generic class whose superclass is a member class of a parameterized type.
   *
   * @param <U> a type parameter
   */
  static class Child<U> extends InnerOwner<String>.Inner {
    /**
     * Creates a Child.
     *
     * @param owner the enclosing instance of the superclass
     */
    Child(InnerOwner<String> owner) {
      owner.super();
    }
  }

  /** Fields whose types are used in {@link #testGenericClassCandidateForMemberClassBound}. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class InnerOwnerFields {
    /** An inner class of {@code InnerOwner<String>}. */
    InnerOwner<String>.Inner stringInner;

    /** An inner class of {@code InnerOwner<Integer>}. */
    InnerOwner<Integer>.Inner integerInner;
  }

  /**
   * A generic class declaration is within a bound that is a member class of a parameterized type,
   * if the declared superclass of the class is that member class. So is a bound whose type is that
   * declaration.
   */
  @Test
  public void testGenericClassCandidateForMemberClassBound() throws NoSuchFieldException {
    GenericClassType child = GenericClassType.forClass(Child.class);
    LazyParameterBound stringBound =
        new LazyParameterBound(
            InnerOwnerFields.class.getDeclaredField("stringInner").getGenericType());
    LazyParameterBound integerBound =
        new LazyParameterBound(
            InnerOwnerFields.class.getDeclaredField("integerInner").getGenericType());
    assertTrue(stringBound.isUpperBound(child, Substitution.EMPTY));
    assertFalse(integerBound.isUpperBound(child, Substitution.EMPTY));
    ParameterBound childBound = new EagerReferenceBound(child);
    assertTrue(stringBound.isUpperBound(childBound, Substitution.EMPTY));
    assertFalse(integerBound.isUpperBound(childBound, Substitution.EMPTY));
  }

  /**
   * A generic class with an array field whose component type is a type parameter with a bound.
   *
   * @param <S> a type parameter
   * @param <T> a type parameter bounded by {@code Number}
   */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  abstract static class SiblingArray<S, T extends Number> {
    /** An array of {@code T}. */
    T[] array;
  }

  /**
   * An unknown component type of a lazy array bound can be any subtype of its upper bound: when the
   * substitution instantiates {@code S}, its sibling {@code T extends Number} is an unknown, so
   * {@code T[]} is a lower bound of {@code Integer[]} but not of {@code String[]}.
   */
  @Test
  public void testUnknownArrayComponentIsLowerBound() throws NoSuchFieldException {
    LazyParameterBound bound =
        new LazyParameterBound(SiblingArray.class.getDeclaredField("array").getGenericType());
    TypeVariable s = GenericClassType.forClass(SiblingArray.class).getTypeParameters().get(0);
    Substitution substitution = new Substitution(s, JavaTypes.STRING_TYPE);
    assertTrue(
        bound.isLowerBound(
            ArrayType.ofComponentType(JavaTypes.INT_TYPE.toBoxedPrimitive()), substitution));
    assertFalse(bound.isLowerBound(ArrayType.ofComponentType(JavaTypes.STRING_TYPE), substitution));
  }

  /**
   * A type parameter whose bound has a wildcard bounded by another type parameter.
   *
   * @param <T> the bound of the wildcard
   * @param <K> the type parameter with the bound
   */
  static class WildcardOfSiblingBound<T, K extends List<? extends T>> {}

  /**
   * A type parameter bounded by {@code Number}, to substitute for another one.
   *
   * @param <F> the type parameter
   */
  static class NumberParameter<F extends Number> {}

  /**
   * Tests that a type variable that a substitution fixes stands for itself in a wildcard bound. For
   * {@code K extends List<? extends T>} and the substitution {@code [T := F]}, where {@code F
   * extends Number} is a type parameter of another class, {@code List<F>} is within the bound of
   * {@code K}, but {@code List<Integer>} is not, because {@code F} can be a type other than {@code
   * Integer}. Without the substitution, {@code T} is unknown, so {@code List<Integer>} is within
   * the bound.
   */
  @Test
  public void testFixedVariableInWildcardBound() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(WildcardOfSiblingBound.class).getTypeParameters();
    TypeVariable t = parameters.get(0);
    TypeVariable k = parameters.get(1);
    TypeVariable f = GenericClassType.forClass(NumberParameter.class).getTypeParameters().get(0);
    GenericClassType list = GenericClassType.forClass(List.class);
    InstantiatedType listOfInteger = list.instantiate(JavaTypes.INT_TYPE.toBoxedPrimitive());
    ParameterBound bound = k.getUpperTypeBound();

    Substitution substitution = new Substitution(t, f);
    assertFalse(bound.isUpperBound(listOfInteger, substitution));
    assertTrue(bound.isUpperBound(list.instantiate(f), substitution));

    // Instantiating the sibling K makes T, which maps to itself, stand for an unknown.
    Substitution unknownT = new Substitution(Arrays.asList(t, k), t, listOfInteger);
    assertTrue(unknownT.isUnknown(t));
    assertTrue(bound.isUpperBound(listOfInteger, unknownT));
  }

  /**
   * A class whose type parameter {@code K} has a lazy bound that mentions {@code T}, a sibling of
   * {@code S}.
   *
   * @param <S> a type parameter
   * @param <T> a type parameter
   * @param <K> a list
   */
  static class SiblingOfComparable<S, T extends Comparable<T>, K extends List<T>> {}

  /**
   * Tests that a lazy lower bound whose type variable is an unknown, because the substitution
   * instantiates a sibling of it, is compared by inferring the unknown: {@code List<T>} is a lower
   * bound of {@code List<String>}, by choosing {@code String} for {@code T}, but not of {@code
   * List<Object>}, because {@code Object} is not within the bound of {@code T}.
   */
  @Test
  public void testUnknownInLazyLowerBoundIsInferred() {
    List<TypeVariable> parameters =
        GenericClassType.forClass(SiblingOfComparable.class).getTypeParameters();
    TypeVariable s = parameters.get(0);
    ParameterBound bound = parameters.get(2).getUpperTypeBound();
    assertTrue(bound instanceof LazyParameterBound);
    Substitution substitution = new Substitution(s, JavaTypes.INT_TYPE.toBoxedPrimitive());
    GenericClassType list = GenericClassType.forClass(List.class);
    assertTrue(bound.isLowerBound(list.instantiate(JavaTypes.STRING_TYPE), substitution));
    assertFalse(bound.isLowerBound(list.instantiate(JavaTypes.OBJECT_TYPE), substitution));
  }

  /**
   * A class with two unbounded type parameters.
   *
   * @param <T> a type parameter
   * @param <U> a type parameter
   */
  static class TwoParameters<T, U> {}

  /**
   * Under {@code [T := U, U := String]}, the lazy bound {@code T} is {@code U}, which stands for
   * itself. So {@code U} is within the bound, but neither {@code Integer} nor {@code String} is,
   * though some choice of {@code U} would put either within it.
   */
  @Test
  public void testReplacementVariableInLazyBoundIsFixed() {
    java.lang.reflect.TypeVariable<?>[] reflectionParameters =
        TwoParameters.class.getTypeParameters();
    TypeVariable t = TypeVariable.forType(reflectionParameters[0]);
    TypeVariable u = TypeVariable.forType(reflectionParameters[1]);
    LazyParameterBound bound = new LazyParameterBound(reflectionParameters[0]);
    Substitution substitution = new Substitution(Arrays.asList(t, u), u, JavaTypes.STRING_TYPE);
    assertTrue(bound.isUpperBound(u, substitution));
    assertFalse(bound.isUpperBound(JavaTypes.INT_TYPE.toBoxedPrimitive(), substitution));
    assertFalse(bound.isUpperBound(JavaTypes.STRING_TYPE, substitution));
    // A direct replacement is the bound.
    Substitution direct =
        new Substitution(
            Arrays.asList(t, u), JavaTypes.INT_TYPE.toBoxedPrimitive(), JavaTypes.STRING_TYPE);
    assertTrue(bound.isUpperBound(JavaTypes.INT_TYPE.toBoxedPrimitive(), direct));
  }
}
