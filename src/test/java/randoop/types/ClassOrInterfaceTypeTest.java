package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.Test;
import org.plumelib.util.CollectionsPlume;

public class ClassOrInterfaceTypeTest {

  // protected @Nullable ClassOrInterfaceType enclosingType = null;
  // public static ClassOrInterfaceType forClass(Class<?> classType) {
  // public static ClassOrInterfaceType forType(java.lang.reflect.Type type) {
  // public boolean equals(@Nullable Object obj) {
  // public int hashCode() {
  // public abstract ClassOrInterfaceType substitute(Substitution substitution);
  // public abstract ClassOrInterfaceType applyCaptureConversion();
  // public String getSimpleName() {
  // public @Nullable String getCanonicalName() {
  // public @Nullable String getFqName() {
  // public String getBinaryName() {
  // public String getUnqualifiedBinaryName() {
  // public abstract List<ClassOrInterfaceType> getInterfaces();
  // public @Nullable Package getPackage() {
  // public abstract NonParameterizedType getRawtype();
  // public @Nullable InstantiatedType getMatchingSupertype(GenericClassType goalType) {
  // public @Nullable Substitution getInstantiatingSubstitution(ReferenceType goalType) {
  // public abstract ClassOrInterfaceType getSuperclass();

  // public Collection<ClassOrInterfaceType> getSupertypes() {

  @Test
  public void getSupertypesTest() {
    ClassOrInterfaceType cType = ClassOrInterfaceType.forClass(C.class);

    Collection<ClassOrInterfaceType> cSupersStrict = cType.getSupertypesStrict();
    if (cSupersStrict.size() != 6) {
      throw new Error("Expected size 6: " + cSupersStrict);
    }
    assertTrue(CollectionsPlume.hasNoDuplicates(new ArrayList<>(cSupersStrict)));

    Collection<ClassOrInterfaceType> cSupersNonstrict = cType.getSupertypesInclusive();
    if (cSupersNonstrict.size() != 7) {
      throw new Error("Expected size 7: " + cSupersNonstrict);
    }
    assertTrue(CollectionsPlume.hasNoDuplicates(new ArrayList<>(cSupersNonstrict)));

    ClassOrInterfaceType dType = ClassOrInterfaceType.forClass(D.class);

    Collection<ClassOrInterfaceType> dSupersStrict = dType.getSupertypesStrict();
    if (dSupersStrict.size() != 7) {
      throw new Error("Expected size 7: " + dSupersStrict);
    }
    assertTrue(CollectionsPlume.hasNoDuplicates(new ArrayList<>(dSupersStrict)));

    Collection<ClassOrInterfaceType> dSupersNonstrict = dType.getSupertypesInclusive();
    if (dSupersNonstrict.size() != 8) {
      throw new Error("Expected size 8: " + dSupersNonstrict);
    }
    assertTrue(CollectionsPlume.hasNoDuplicates(new ArrayList<>(dSupersNonstrict)));

    ClassOrInterfaceType objectType = ClassOrInterfaceType.forClass(Object.class);

    assertTrue(objectType.getSupertypesStrict().isEmpty());
    assertEquals(1, objectType.getSupertypesInclusive().size());
  }

  // public List<ClassOrInterfaceType> getImmediateSupertypes() {
  // public Collection<ClassOrInterfaceType> getSupertypesInclusive() {
  // public abstract boolean isAbstract();
  // public boolean isGeneric(boolean ignoreWildcards) {
  // public boolean isInstantiationOf(ReferenceType otherType) {
  // public final boolean isNestedClass() {
  // public final boolean isMemberClass() {
  // public boolean isParameterized() {
  // public abstract boolean isStatic();
  // public boolean isSubtypeOf(Type otherType) {
  // public boolean hasWildcard() {
  // public boolean hasCaptureVariable() {
  // public List<TypeArgument> getTypeArguments() {
  // public List<TypeVariable> getTypeParameters() {
  // public boolean isClassOrInterfaceType() {

  // ///////////////////////////////////////////////////////////////////////////
  // Classes used within tests
  //

  interface I {}

  interface J extends I {}

  interface K extends I {}

  class A {}

  class B extends A implements J {}

  class C extends B implements K {}

  class D extends C {}

  /**
   * A generic class with two levels of non-static member classes that declare no type parameters.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("ClassCanBeStatic")
  static class TwoLevelOuter<T> {
    /** A member class that declares no type parameters. */
    class Middle {
      /** A member class of a member class; neither declares type parameters. */
      class Inner {}
    }

    /** A field whose type is the generic form of {@link Middle.Inner}. */
    @SuppressWarnings("UnusedVariable") // the field is read reflectively
    Middle.Inner genericFormField;
  }

  /** A field whose type is {@code TwoLevelOuter<String>.Middle.Inner}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  TwoLevelOuter<String>.Middle.Inner twoLevelField;

  @Test
  public void forTypePreservesParameterizedOwnerOfTwoMemberLevels() throws NoSuchFieldException {
    ClassOrInterfaceType ofString =
        ClassOrInterfaceType.forType(
            ClassOrInterfaceTypeTest.class.getDeclaredField("twoLevelField").getGenericType());
    // The outermost enclosing type is TwoLevelOuter<String>, not the declaration TwoLevelOuter<T>.
    assertFalse(ofString.isGenericForm());
    assertFalse(ofString.isGeneric());
    ClassOrInterfaceType outermost = ofString.enclosingType.enclosingType;
    assertEquals(
        Collections.singletonList(TypeArgument.forType(JavaTypes.STRING_TYPE)),
        outermost.getTypeArguments());

    ClassOrInterfaceType genericForm =
        ClassOrInterfaceType.forType(
            TwoLevelOuter.class.getDeclaredField("genericFormField").getGenericType());
    assertTrue(genericForm.isGenericForm());
  }

  /**
   * A generic class with a generic member class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("ClassCanBeStatic")
  static class GenericOuter<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    class GenericInner<U> {}
  }

  /**
   * A generic class with a generic member class whose superclass has another enclosing type.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("ClassCanBeStatic")
  static class OwnerChangingOuter<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    class Base<U> {}

    /**
     * A generic member class whose superclass is a member of {@code OwnerChangingOuter<String>},
     * whatever {@code T} is.
     *
     * @param <V> the type parameter
     */
    class Derived<V> extends OwnerChangingOuter<String>.Base<V> {
      /**
       * Creates a Derived.
       *
       * @param outer the enclosing instance of the superclass
       */
      Derived(OwnerChangingOuter<String> outer) {
        outer.super();
      }
    }
  }

  @Test
  public void instantiatingSubstitutionUsesEnclosingTypeOfSupertype() {
    GenericClassType derivedType =
        (GenericClassType) ClassOrInterfaceType.forClass(OwnerChangingOuter.Derived.class);
    GenericClassType baseType =
        (GenericClassType) ClassOrInterfaceType.forClass(OwnerChangingOuter.Base.class);
    GenericClassType outerType =
        (GenericClassType) ClassOrInterfaceType.forClass(OwnerChangingOuter.class);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    ReferenceType longType = JavaTypes.LONG_TYPE.toBoxedPrimitive();
    // OwnerChangingOuter<Integer>.Derived<Long>, whose superclass is
    // OwnerChangingOuter<String>.Base<Long>.
    InstantiatedType integerLong = derivedType.instantiate(integerType, longType);
    Substitution substitution = integerLong.getInstantiatingSubstitution(baseType);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(outerType.getTypeParameters().get(0)));
    assertEquals(longType, substitution.get(baseType.directTypeParameters().get(0)));
  }

  @Test
  public void instantiatingSubstitutionChecksNonGenericEnclosingType() {
    GenericClassType innerType =
        (GenericClassType) ClassOrInterfaceType.forClass(GenericOuter.GenericInner.class);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    ReferenceType longType = JavaTypes.LONG_TYPE.toBoxedPrimitive();
    TypeVariable x = GenericClassType.forClass(List.class).getTypeParameters().get(0);
    InstantiatedType stringInteger = innerType.instantiate(JavaTypes.STRING_TYPE, integerType);
    // GenericOuter<Long>.GenericInner<X>.  No substitution for X unifies the enclosing types.
    InstantiatedType longX = innerType.instantiate(longType, x);
    assertNull(stringInteger.getInstantiatingSubstitution(longX));
    // GenericOuter<String>.GenericInner<X>
    InstantiatedType stringX = innerType.instantiate(JavaTypes.STRING_TYPE, x);
    Substitution substitution = stringInteger.getInstantiatingSubstitution(stringX);
    assertNotNull(substitution);
    assertEquals(integerType, substitution.get(x));
  }

  /** A non-generic class with a generic member class. */
  @SuppressWarnings("ClassCanBeStatic")
  static class BaseHolder {
    /**
     * A generic member class.
     *
     * @param <T> the type parameter
     */
    class Base<T> {}
  }

  /** Another non-generic class, whose member class extends a member class of {@link BaseHolder}. */
  @SuppressWarnings("ClassCanBeStatic")
  static class DerivedOuter {
    /**
     * A member class that extends a member class of another class.
     *
     * @param <U> the type parameter
     */
    class Derived<U> extends BaseHolder.Base<U> {
      /**
       * Creates a Derived.
       *
       * @param outer the enclosing instance of the superclass
       */
      Derived(BaseHolder outer) {
        outer.super();
      }
    }
  }

  /**
   * {@code DerivedOuter.Derived<String>} instantiates {@code BaseHolder.Base<T>}, though their
   * enclosing classes differ.
   */
  @Test
  public void instantiatingSubstitutionForMemberClassInheritedFromOtherClass() {
    GenericClassType baseType =
        (GenericClassType) ClassOrInterfaceType.forClass(BaseHolder.Base.class);
    GenericClassType derivedType =
        (GenericClassType) ClassOrInterfaceType.forClass(DerivedOuter.Derived.class);
    InstantiatedType derivedString = derivedType.instantiate(JavaTypes.STRING_TYPE);
    assertTrue(derivedString.isMemberClass());
    Substitution substitution = derivedString.getInstantiatingSubstitution(baseType);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(baseType.getTypeParameters().get(0)));
  }

  /**
   * A generic class whose member classes extend a member class of another class, with a type
   * argument that is the type parameter of this class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("ClassCanBeStatic")
  static class EnclosingOuter<T> {
    /** A member class that declares no type parameters. */
    class Child extends BaseHolder.Base<T> {
      /**
       * Creates a Child.
       *
       * @param outer the enclosing instance of the superclass
       */
      Child(BaseHolder outer) {
        outer.super();
      }
    }

    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    class GenericChild<U> extends BaseHolder.Base<T> {
      /**
       * Creates a GenericChild.
       *
       * @param outer the enclosing instance of the superclass
       */
      GenericChild(BaseHolder outer) {
        outer.super();
      }
    }
  }

  /**
   * In {@code EnclosingOuter<String>.Child}, which extends {@code BaseHolder.Base<T>}, the type
   * argument of the enclosing type replaces {@code T} in the superclass.
   */
  @Test
  public void instantiatingSubstitutionForSuperclassMentioningEnclosingParameter() {
    GenericClassType baseType =
        (GenericClassType) ClassOrInterfaceType.forClass(BaseHolder.Base.class);
    TypeVariable baseParameter = baseType.getTypeParameters().get(0);
    TypeVariable outerParameter =
        GenericClassType.forClass(EnclosingOuter.class).getTypeParameters().get(0);
    Substitution toString = new Substitution(outerParameter, JavaTypes.STRING_TYPE);

    // EnclosingOuter<String>.Child
    ClassOrInterfaceType stringChild =
        ClassOrInterfaceType.forClass(EnclosingOuter.Child.class).substitute(toString);
    Substitution substitution = stringChild.getInstantiatingSubstitution(baseType);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(baseParameter));

    // EnclosingOuter<String>.GenericChild<Integer>
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    GenericClassType genericChildType =
        (GenericClassType) ClassOrInterfaceType.forClass(EnclosingOuter.GenericChild.class);
    InstantiatedType stringIntegerChild =
        genericChildType.instantiate(JavaTypes.STRING_TYPE, integerType);
    substitution = stringIntegerChild.getInstantiatingSubstitution(baseType);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(baseParameter));
  }

  /**
   * A generic class with member classes, one of which extends the other.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("ClassCanBeStatic")
  static class InheritingOuter<T> {
    /** A member class that declares no type parameters. */
    class Inner {}

    /** A member class that extends the member class of another instantiation of this class. */
    class StringChild extends InheritingOuter<String>.Inner {
      /**
       * Creates a StringChild.
       *
       * @param outer the enclosing instance of the superclass
       */
      StringChild(InheritingOuter<String> outer) {
        outer.super();
      }
    }

    /** A member class that extends the member class of the same instantiation of this class. */
    class SameChild extends Inner {}
  }

  /**
   * The enclosing type that instantiates the goal's enclosing type is that of the receiver's
   * supertype whose class is the goal's class, not that of the receiver.
   */
  @Test
  public void instantiatingSubstitutionForInheritedMemberClass() {
    TypeVariable outerParameter =
        GenericClassType.forClass(InheritingOuter.class).getTypeParameters().get(0);
    TypeVariable x = GenericClassType.forClass(List.class).getTypeParameters().get(0);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    Substitution toInteger = new Substitution(outerParameter, integerType);
    // InheritingOuter<X>.Inner
    ClassOrInterfaceType xInner =
        ClassOrInterfaceType.forClass(InheritingOuter.Inner.class)
            .substitute(new Substitution(outerParameter, x));

    // InheritingOuter<Integer>.StringChild extends InheritingOuter<String>.Inner.
    ClassOrInterfaceType integerStringChild =
        ClassOrInterfaceType.forClass(InheritingOuter.StringChild.class).substitute(toInteger);
    Substitution substitution = integerStringChild.getInstantiatingSubstitution(xInner);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(x));

    // InheritingOuter<Integer>.SameChild extends InheritingOuter<Integer>.Inner.
    ClassOrInterfaceType integerSameChild =
        ClassOrInterfaceType.forClass(InheritingOuter.SameChild.class).substitute(toInteger);
    substitution = integerSameChild.getInstantiatingSubstitution(xInner);
    assertNotNull(substitution);
    assertEquals(integerType, substitution.get(x));
  }

  /** Containment of a member class of a parameterized type compares the enclosing types. */
  @Test
  public void wildcardContainmentComparesEnclosingTypes() {
    GenericClassType innerType =
        (GenericClassType) ClassOrInterfaceType.forClass(GenericOuter.GenericInner.class);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    // GenericOuter<Integer>.GenericInner<String>
    InstantiatedType integerString = innerType.instantiate(integerType, JavaTypes.STRING_TYPE);
    // GenericOuter<String>.GenericInner<String>
    InstantiatedType stringString =
        innerType.instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);
    assertFalse(integerString.isSubtypeOfOrEqualTo(stringString));
    assertFalse(stringString.isSubtypeOfOrEqualTo(integerString));

    for (boolean hasUpperBound : new boolean[] {true, false}) {
      WildcardArgument wildcard =
          WildcardArgument.forType(
              new WildcardType(new EagerReferenceBound(stringString), hasUpperBound));
      assertFalse(wildcard.contains(TypeArgument.forType(integerString)));
      assertTrue(wildcard.contains(TypeArgument.forType(stringString)));
      // A wildcard bounded by a member class with another enclosing type is not contained.
      WildcardArgument integerWildcard =
          WildcardArgument.forType(
              new WildcardType(new EagerReferenceBound(integerString), hasUpperBound));
      assertFalse(wildcard.contains(integerWildcard));
      assertTrue(
          wildcard.contains(
              WildcardArgument.forType(
                  new WildcardType(new EagerReferenceBound(stringString), hasUpperBound))));
    }

    // A bound is a lower bound of another only if their enclosing types match.
    ParameterBound stringBound = new EagerReferenceBound(stringString);
    ParameterBound integerBound = new EagerReferenceBound(integerString);
    assertTrue(stringBound.isLowerBound(stringBound, Substitution.EMPTY));
    assertFalse(integerBound.isLowerBound(stringBound, Substitution.EMPTY));
  }

  @Test
  public void boundOfMemberOfParameterizedType() {
    GenericClassType outerType = (GenericClassType) ClassOrInterfaceType.forClass(Outer.class);
    ClassOrInterfaceType innerOfString =
        ClassOrInterfaceType.forClass(Outer.Inner.class)
            .substitute(
                new Substitution(
                    outerType.getTypeParameters(), ClassOrInterfaceType.forClass(String.class)));
    // Outer<String>.Inner is parameterized, but is not an InstantiatedType.
    assertTrue(innerOfString.isParameterized());
    ParameterBound bound = new EagerReferenceBound(innerOfString);
    assertTrue(bound.isUpperBound(innerOfString, Substitution.EMPTY));
    assertTrue(bound.isLowerBound(innerOfString, Substitution.EMPTY));
    assertFalse(bound.isUpperBound(JavaTypes.STRING_TYPE, Substitution.EMPTY));
    assertFalse(bound.isLowerBound(JavaTypes.STRING_TYPE, Substitution.EMPTY));
  }

  /** Declares methods whose parameter types are used in tests. */
  static class TypeVariableHolder {
    /**
     * A method whose parameter type mentions a type variable.
     *
     * @param <T> the element type
     * @param list a list
     */
    static <T> void m(List<T> list) {}

    /**
     * A method whose parameter types are parameterized types.
     *
     * @param strings a list of strings
     * @param comparables a collection of comparables
     * @param superStrings a list whose elements are supertypes of String
     * @param iterables a collection of iterables
     */
    static void n(
        List<String> strings,
        Collection<Comparable<String>> comparables,
        List<? super String> superStrings,
        Collection<? extends Iterable<Comparable<String>>> iterables) {}

    /**
     * A method whose parameter types are member classes of non-generic member classes of
     * parameterized types.
     *
     * @param <U> a type parameter
     * @param ofString an {@code Outer<String>.Middle.Deepest}
     * @param ofU an {@code Outer<U>.Middle.Deepest}
     */
    static <U> void deep(Outer<String>.Middle.Deepest ofString, Outer<U>.Middle.Deepest ofU) {}
  }

  /**
   * A generic interface with no methods.
   *
   * @param <H> the type parameter
   */
  interface HolderInterface<H> {}

  /**
   * A local class, which is declared in a method, has no enclosing type, though it is not static. A
   * non-static member class does.
   */
  @Test
  public void testEnclosingTypeOfLocalClass() {
    class Local {}
    assertNull(ClassOrInterfaceType.forClass(Local.class).getEnclosingType());
    assertNotNull(ClassOrInterfaceType.forClass(Outer.Inner.class).getEnclosingType());
  }

  /**
   * A generic class whose type parameter has a bound, with a generic inner class.
   *
   * @param <T> the type parameter
   */
  static class NumberOuter<T extends Number> {
    /**
     * A generic inner class whose type parameter has no bound.
     *
     * @param <U> the type parameter
     */
    class Inner<U> {}
  }

  /**
   * A generic class with an inner class.
   *
   * @param <T> the type parameter
   */
  static class Outer<T> {
    /** An inner class whose enclosing type is generic. */
    class Inner {}

    /** An inner class whose supertypes mention the type parameter of its enclosing class. */
    abstract class InnerWithSupertypes extends ClassOrInterfaceTypeTest.Parent<T>
        implements Comparable<T> {}

    /** An inner class that declares no type parameters and has inner classes. */
    class Middle {
      /** An inner class whose enclosing types are generic only through {@link Outer}. */
      class Inner {}

      /** An inner class of an inner class whose enclosing type is generic. */
      class Deepest {}

      /** An inner class whose enclosing type is non-generic, but is a member of a generic class. */
      class Innermost {}

      /** An inner class of an inner class, whose superclass mentions {@code T}. */
      @SuppressWarnings("serial")
      class DeepList extends ArrayList<T> {}

      /**
       * A generic inner class of an inner class that declares no type parameters.
       *
       * @param <V> the type parameter
       */
      class DeepGenericInner<V> {}
    }

    /**
     * A generic inner class whose enclosing type is generic and whose supertypes mention its type
     * parameter.
     *
     * @param <U> the type parameter
     */
    abstract class GenericInner<U> extends HolderClass<U> implements Comparable<U> {}

    /**
     * A generic inner class whose type parameter has a bound.
     *
     * @param <U> the type parameter
     */
    class NumberInner<U extends Number> {}

    /**
     * A generic inner class whose supertypes mention the type parameters of both it and its
     * enclosing class.
     *
     * @param <U> the type parameter
     */
    abstract class HolderPairInner<U> extends HolderClass<T> implements BiConsumer<T, U> {}

    /**
     * A generic inner class whose supertypes mention the type parameters of both the enclosing
     * class and the inner class.
     *
     * @param <U> the type parameter
     */
    class PairInner<U> extends Pair<T, U> implements PairInterface<T, U> {}

    /** An inner class whose supertypes mention {@code T}. */
    @SuppressWarnings("serial")
    abstract class ListOfT extends ArrayList<T> implements Supplier<T> {}

    /**
     * A generic inner class whose supertypes mention {@code T} and its own type parameter.
     *
     * @param <U> the type parameter
     */
    abstract class GenericChild<U> extends Inner implements java.util.Map<T, U> {}

    /**
     * A generic inner class whose enclosing type is generic.
     *
     * @param <U> a type parameter
     */
    class GenericMiddle<U> {
      /** A non-generic inner class of a generic inner class, whose supertype mentions {@code T}. */
      abstract class Leaf implements Supplier<T> {}

      /** An inner class whose enclosing types are generic. */
      class Inner {}

      /**
       * A generic inner class of a generic inner class.
       *
       * @param <V> the type parameter
       */
      class DeepGenericInner<V> {}
    }

    /** An inner class that an inner class with a different enclosing type extends. */
    class Parent {}

    /** An inner class whose superclass has an enclosing type that differs from its own. */
    class Child extends Outer<Integer>.Parent {
      /**
       * Creates a Child.
       *
       * @param enclosing the enclosing instance of the superclass
       */
      Child(Outer<Integer> enclosing) {
        enclosing.super();
      }
    }

    /**
     * A generic inner class whose supertypes mention the type parameter of the enclosing class.
     *
     * @param <U> the type parameter
     */
    abstract class EnclosingSupertypeInner<U> extends HolderClass<T> implements Comparable<U> {}

    /**
     * A generic inner class whose type parameter has a bound that mentions the type parameter of
     * the enclosing class.
     *
     * @param <U> the type parameter
     */
    class ComparableInner<U extends Comparable<T>> {}

    /** An inner class whose supertypes mention the type parameter of the enclosing class. */
    abstract class NonGenericSupertypeInner extends HolderClass<T> implements Comparable<T> {}

    /** An inner class whose supertypes mention an array of the type parameter of the class. */
    abstract class ArraySupertypeInner extends HolderClass<T[]> implements Comparable<T[]> {}

    /**
     * An inner class whose superclass is a member class of another instantiation of {@link Outer}.
     */
    abstract class OtherOuterSubInner extends Outer<Integer>.GenericInner<String> {
      /** Creates an OtherOuterSubInner. */
      OtherOuterSubInner() {
        new Outer<Integer>().super();
      }
    }

    /**
     * An inner class whose superclass is a non-generic member class of another instantiation of
     * {@link Outer}.
     */
    class OtherOuterNonGenericSubInner extends Outer<Integer>.Inner {
      /** Creates an OtherOuterNonGenericSubInner. */
      OtherOuterNonGenericSubInner() {
        new Outer<Integer>().super();
      }
    }

    /** An inner class whose superclass is a generic inner class of the same class. */
    abstract class StringInner extends GenericInner<String> {}

    /**
     * An inner class whose superclass is a generic inner class of the same class, whose type
     * argument is the type parameter of the enclosing class.
     */
    abstract class SameArgumentInner extends GenericInner<T> {}

    /** A field whose type has the generic form {@code Outer<T>} as its owner type. */
    public GenericInner<String> ownGenericInnerOfString;

    /** A field whose type, {@code Outer<T>.GenericInner<Integer>}, has a declaration-form owner. */
    @SuppressWarnings("UnusedVariable") // the field is read reflectively
    GenericInner<Integer> declarationFormOwner;

    /** A field of type {@code Outer<T>.GenericInner<T>}. */
    public GenericInner<T> ownGenericInnerOfOwnParameter;

    /** A field of type {@code Outer<T>.Middle.DeepGenericInner<String>}. */
    public Middle.DeepGenericInner<String> middleDeepGenericInnerOfString;

    /** A field of type {@code Outer<T>.Middle.DeepGenericInner<T>}. */
    public Middle.DeepGenericInner<T> middleDeepGenericInnerOfOwnParameter;

    /** A field of type {@code Outer<T>.GenericMiddle<String>.DeepGenericInner<String>}. */
    public GenericMiddle<String>.DeepGenericInner<String> genericMiddleDeepGenericInnerOfString;

    /** A field of type {@code Outer<T>.GenericMiddle<String>.DeepGenericInner<T>}. */
    public GenericMiddle<String>.DeepGenericInner<T> genericMiddleDeepGenericInnerOfOwnParameter;

    /**
     * A generic inner class whose superclass mentions {@code T}.
     *
     * @param <V> the type parameter
     */
    @SuppressWarnings("serial")
    abstract class GenericListOfT<V> extends ArrayList<T> implements Supplier<V> {}

    /** A field whose array element type has the generic form {@code Outer<T>} as its owner type. */
    public GenericInner<String>[] ownGenericInnerArray;

    /**
     * A generic inner class whose supertypes are a generic inner class of the same class and an
     * interface instantiated by the type parameter of {@link Outer}.
     *
     * @param <S> the type parameter
     */
    abstract class GenericSub<S> extends GenericInner<S> implements HolderInterface<T> {}

    /** An inner class whose interface is instantiated by the type parameter of {@link Outer}. */
    class HolderInner implements HolderInterface<T> {}

    /** An inner class whose interface is instantiated by an array of the type parameter. */
    class ArrayHolderInner implements HolderInterface<T[]> {}

    /** An inner class whose interface is instantiated by a list of the type parameter. */
    class ListHolderInner implements HolderInterface<List<T>> {}

    /** An inner class whose supertypes mention the type parameter of the enclosing class. */
    @SuppressWarnings("serial")
    class ListInner extends ArrayList<T> implements Supplier<T> {
      @Override
      public T get() {
        return get(0);
      }
    }
  }

  /** Declares a method whose parameter type is a generic member class of a parameterized type. */
  static class GenericMemberHolder {
    /**
     * A method whose parameter type is a generic member class of a parameterized type.
     *
     * @param list an {@code Outer<String>.GenericListOfT<Integer>}
     */
    static void m(Outer<String>.GenericListOfT<Integer> list) {}

    /**
     * A method whose parameter type has an owner type whose type argument is a type parameter of
     * the method.
     *
     * @param inner an {@code Outer<X>.GenericInner<String>}
     * @param <X> the type argument of the owner type
     */
    static <X> void ownerVariable(Outer<X>.GenericInner<String> inner) {}
  }

  /** A class that is not generic, with a generic inner class. */
  static class Plain {
    /**
     * A generic inner class of a class that is not generic.
     *
     * @param <U> the type parameter
     */
    class Inner<U> {}
  }

  /** A field whose type is {@code Plain.Inner<String>}. */
  public Plain.Inner<String> plainInnerOfString;

  /**
   * A class whose interface has a type argument that mentions the type parameter.
   *
   * @param <T> the type parameter
   */
  abstract static class ListComparable<T> implements Comparable<List<T>> {}

  /** A field whose type is {@code ListComparable<?>}. */
  public ListComparable<?> listComparableOfWildcard;

  /** A field whose type is {@code Comparable<List<?>>}. */
  public Comparable<List<?>> comparableOfListOfWildcard;

  /** A field whose type is {@code Comparable<? extends List<?>>}. */
  public Comparable<? extends List<?>> comparableOfExtendsListOfWildcard;

  /** A field whose type is {@code List<?>}. */
  public List<?> listOfWildcard;

  /**
   * A generic class that implements a parameterized interface whose type argument does not mention
   * the type parameter.
   *
   * @param <T> the type parameter
   */
  abstract static class Job<T> implements Supplier<String> {}

  /** A field whose type is {@code Supplier<? extends CharSequence>}. */
  public Supplier<? extends CharSequence> supplierOfExtendsCharSequence;

  /**
   * The generic form of a class, represented as a {@link GenericClassType}, has the supertypes that
   * its class declares, not the erased ones.
   */
  @Test
  public void genericClassTypeDeclaredInterfaceTest() {
    GenericClassType job = GenericClassType.forClass(Job.class);
    Substitution empty = Substitution.EMPTY;
    assertTrue(Subtyping.isSubtypeOrEqual(job, fieldType("supplierOfExtendsCharSequence"), empty));
  }

  /**
   * A top-level class that inherits a non-generic member class of a parameterized type determines
   * the type argument of the enclosing type.
   */
  @Test
  public void topLevelSubclassOfMemberClassSubstitutionTest() {
    ClassOrInterfaceType goal = ClassOrInterfaceType.forClass(Outer.StringInner.class);
    TypeVariable t = GenericClassType.forClass(Outer.class).getTypeParameters().get(0);
    Substitution substitution =
        ClassOrInterfaceType.forClass(StringInnerSubclass.class).getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    assertEquals(JavaTypes.INT_TYPE.toBoxedPrimitive(), substitution.get(t));
  }

  /** A reflected member class of a non-generic class equals the same type created directly. */
  @Test
  public void reflectedMemberOfNonGenericClassEqualityTest() {
    InstantiatedType reflected = (InstantiatedType) fieldType("plainInnerOfString");
    InstantiatedType instantiated =
        ((GenericClassType) ClassOrInterfaceType.forClass(Plain.Inner.class))
            .instantiate(JavaTypes.STRING_TYPE);
    assertTrue(reflected.isMemberClass());
    assertEquals(instantiated, reflected);
    assertEquals(instantiated.hashCode(), reflected.hashCode());
  }

  /**
   * A generic class whose type parameter has a bound, with a generic inner class.
   *
   * @param <T> the type parameter
   */
  static class BoundedOuter<T extends Number> {
    /**
     * A generic inner class.
     *
     * @param <U> the type parameter
     */
    class Inner<U> {}
  }

  /** Each type argument is checked against the bound of its own type parameter. */
  @Test
  public void instantiateMemberClassChecksBoundsTest() {
    GenericClassType boundedInner =
        (GenericClassType) ClassOrInterfaceType.forClass(BoundedOuter.Inner.class);
    // BoundedOuter<Integer>.Inner<String> is valid.
    boundedInner.instantiate(JavaTypes.INT_TYPE.toBoxedPrimitive(), JavaTypes.STRING_TYPE);
    boundedInner.instantiate(
        Arrays.asList(JavaTypes.INT_TYPE.toBoxedPrimitive(), JavaTypes.STRING_TYPE));
    // BoundedOuter<String>.Inner<String> is not:  String is not within the bound of T.
    assertThrows(
        IllegalArgumentException.class,
        () -> boundedInner.instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            boundedInner.instantiate(Arrays.asList(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE)));

    GenericClassType numberInner =
        (GenericClassType) ClassOrInterfaceType.forClass(Outer.NumberInner.class);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    // Outer<String>.NumberInner<Integer> is valid.
    numberInner.instantiate(JavaTypes.STRING_TYPE, integerType);
    numberInner.instantiate(Arrays.asList(JavaTypes.STRING_TYPE, integerType));
    // Outer<Integer>.NumberInner<String> is not.
    try {
      numberInner.instantiate(integerType, JavaTypes.STRING_TYPE);
      throw new AssertionError("expected IllegalArgumentException");
    } catch (IllegalArgumentException e) {
      // expected
    }
    try {
      numberInner.instantiate(Arrays.asList(integerType, JavaTypes.STRING_TYPE));
      throw new AssertionError("expected IllegalArgumentException");
    } catch (IllegalArgumentException e) {
      // expected
    }
  }

  /**
   * A generic class whose type parameter has a parameterized bound.
   *
   * @param <X> the type parameter
   */
  static class ComparableOuter<X extends Comparable<String>> {
    /**
     * A generic inner class.
     *
     * @param <Y> the type parameter
     */
    class Inner<Y> {}
  }

  /**
   * Declares type parameters to use as type arguments.
   *
   * @param <U> a type parameter that is within the bound of {@link ComparableOuter}
   * @param <W> a type parameter that is not within the bound of {@link ComparableOuter}
   */
  abstract static class ComparableVariables<
      U extends Comparable<String>, W extends Comparable<Integer>> {}

  /** A type variable is within a parameterized bound of an enclosing class if its bound is. */
  @Test
  public void instantiateMemberClassWithTypeVariableArgumentTest() {
    GenericClassType inner =
        (GenericClassType) ClassOrInterfaceType.forClass(ComparableOuter.Inner.class);
    List<TypeVariable> variables =
        GenericClassType.forClass(ComparableVariables.class).getTypeParameters();
    TypeVariable u = variables.get(0);
    TypeVariable w = variables.get(1);
    // ComparableOuter<U>.Inner<String> is valid.
    inner.instantiate(u, JavaTypes.STRING_TYPE);
    inner.instantiate(Arrays.asList(u, JavaTypes.STRING_TYPE));
    assertTrue(inner.areWithinBounds(Arrays.asList(u, JavaTypes.STRING_TYPE)));
    // ComparableOuter<W>.Inner<String> is not.
    assertThrows(IllegalArgumentException.class, () -> inner.instantiate(w, JavaTypes.STRING_TYPE));
    assertThrows(
        IllegalArgumentException.class,
        () -> inner.instantiate(Arrays.asList(w, JavaTypes.STRING_TYPE)));
    assertFalse(inner.areWithinBounds(Arrays.asList(w, JavaTypes.STRING_TYPE)));
  }

  /** The supertypes of a type with a wildcard argument are those of its capture conversion. */
  @Test
  public void captureBeforeSupertypeTest() {
    InstantiatedType listComparable = (InstantiatedType) fieldType("listComparableOfWildcard");
    Substitution empty = Substitution.EMPTY;
    assertFalse(
        Subtyping.isSubtypeOrEqual(listComparable, fieldType("comparableOfListOfWildcard"), empty));
    assertTrue(
        Subtyping.isSubtypeOrEqual(
            listComparable, fieldType("comparableOfExtendsListOfWildcard"), empty));
  }

  /**
   * The generic form of a class compares the same whether it is represented as a {@link
   * GenericClassType} or as an {@link InstantiatedType}: its type parameter stands for itself.
   */
  @Test
  public void genericClassTypeSupertypeTest() {
    GenericClassType listType = GenericClassType.forClass(List.class);
    InstantiatedType listOfE = listType.toInstantiatedType();
    InstantiatedType listOfString = listType.instantiate(JavaTypes.STRING_TYPE);
    Substitution empty = Substitution.EMPTY;
    assertFalse(Subtyping.isSubtypeOrEqual(listOfString, listOfE, empty));
    assertFalse(Subtyping.isSubtypeOrEqual(listOfString, listType, empty));
    assertTrue(Subtyping.isSubtypeOrEqual(listOfE, listType, empty));
    assertTrue(Subtyping.isSubtypeOrEqual(listType, listType, empty));
    // As a subtype, the generic form also compares the same in both representations.
    ClassOrInterfaceType listOfWildcard = fieldType("listOfWildcard");
    assertTrue(Subtyping.isSubtypeOrEqual(listOfE, listOfWildcard, empty));
    assertTrue(Subtyping.isSubtypeOrEqual(listType, listOfWildcard, empty));
    assertTrue(Subtyping.isSubtypeOrEqual(listType, listOfE, empty));
  }

  /**
   * A member class whose enclosing type is the generic form of its class, {@code Outer<T>.Inner},
   * is the same type whether the enclosing type is represented as a {@link GenericClassType} or as
   * an {@link InstantiatedType}.
   */
  @Test
  public void genericFormEnclosingTypeRepresentationsTest() {
    NonParameterizedType innerOfGenericClassType = new NonParameterizedType(Outer.Inner.class);
    assertTrue(innerOfGenericClassType.getEnclosingType() instanceof GenericClassType);
    NonParameterizedType innerOfInstantiatedType = new NonParameterizedType(Outer.Inner.class);
    innerOfInstantiatedType.enclosingType =
        GenericClassType.forClass(Outer.class).toInstantiatedType();
    GenericClassType listType = GenericClassType.forClass(List.class);
    assertTrue(
        Subtyping.isSubtypeOrEqual(
            listType.instantiate(innerOfGenericClassType),
            listType.instantiate(innerOfInstantiatedType),
            Substitution.EMPTY));
    assertTrue(
        Subtyping.isSubtypeOrEqual(
            listType.instantiate(innerOfInstantiatedType),
            listType.instantiate(innerOfGenericClassType),
            Substitution.EMPTY));
  }

  /** The type parameter in a declaration-form owner stands for itself. */
  @Test
  public void declarationFormOwnerSubtypeTest() throws NoSuchFieldException {
    ReferenceType declarationForm =
        ReferenceType.forType(
            Outer.class.getDeclaredField("declarationFormOwner").getGenericType());
    assertTrue(((ClassOrInterfaceType) declarationForm).isMemberClass());
    ClassOrInterfaceType stringInteger =
        genericInnerType(JavaTypes.STRING_TYPE, JavaTypes.INT_TYPE.toBoxedPrimitive());
    Substitution empty = Substitution.EMPTY;
    assertTrue(Subtyping.isSubtypeOrEqual(declarationForm, declarationForm, empty));
    assertFalse(Subtyping.isSubtypeOrEqual(stringInteger, declarationForm, empty));
    assertFalse(Subtyping.isSubtypeOrEqual(declarationForm, stringInteger, empty));
    // The owner type argument T is not the type parameter of the member class itself, so the
    // declaration form is not the generic form of the member class, and T stands for itself.
    assertFalse(stringInteger.isSubtypeOfOrEqualTo(declarationForm));
    assertTrue(declarationForm.isSubtypeOfOrEqualTo(declarationForm));
  }

  /**
   * A member class whose enclosing type is the generic form of its class, as in {@code
   * Outer<T>.GenericInner<String>}, instantiates the generic member class: the generic enclosing
   * type matches itself and binds no type variable.
   */
  @Test
  public void declarationFormOwnerInstantiatingSubstitutionTest() throws NoSuchFieldException {
    ClassOrInterfaceType declarationForm =
        ClassOrInterfaceType.forType(
            Outer.class.getDeclaredField("ownGenericInnerOfString").getGenericType());
    assertTrue(declarationForm.isMemberClass());
    GenericClassType goal =
        (GenericClassType) ClassOrInterfaceType.forClass(Outer.GenericInner.class);
    assertTrue(goal.isMemberClass());
    Substitution substitution = declarationForm.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    List<TypeVariable> goalParameters = goal.getTypeParameters();
    // The type parameter of Outer stands for itself, and that of GenericInner is String.  The
    // substitution maps the type parameter of Outer to itself, because the enclosing type of
    // declarationForm is the generic class Outer (see InstantiatedType.getTypeSubstitution).
    assertEquals(goalParameters.get(0), substitution.get(goalParameters.get(0)));
    assertTrue(substitution.mapsToItself(goalParameters.get(0)));
    assertEquals(
        JavaTypes.STRING_TYPE, substitution.get(goalParameters.get(goalParameters.size() - 1)));
  }

  /**
   * {@code Outer<T>.GenericInner<String>} does not instantiate {@code Outer<T>.GenericInner<T>}:
   * binding {@code T} to {@code String} would change the enclosing type of the goal.
   */
  @Test
  public void declarationFormOwnerFixesTypeVariableTest() throws NoSuchFieldException {
    ClassOrInterfaceType declarationForm =
        ClassOrInterfaceType.forType(
            Outer.class.getDeclaredField("ownGenericInnerOfString").getGenericType());
    ClassOrInterfaceType goal =
        ClassOrInterfaceType.forType(
            Outer.class.getDeclaredField("ownGenericInnerOfOwnParameter").getGenericType());
    assertTrue(goal.isMemberClass());
    assertTrue(goal.isGeneric());
    assertNull(declarationForm.getInstantiatingSubstitution(goal));
  }

  /**
   * A generic form that encloses the goal type through an intermediate enclosing type also fixes
   * its type variables: {@code Outer<T>.Middle.DeepGenericInner<String>} does not instantiate
   * {@code Outer<T>.Middle.DeepGenericInner<T>}, nor does {@code
   * Outer<T>.GenericMiddle<String>.DeepGenericInner<String>} instantiate {@code
   * Outer<T>.GenericMiddle<String>.DeepGenericInner<T>}.
   */
  @Test
  public void deepDeclarationFormOwnerFixesTypeVariableTest() throws NoSuchFieldException {
    ClassOrInterfaceType middleOfString =
        ClassOrInterfaceType.forType(
            Outer.class.getDeclaredField("middleDeepGenericInnerOfString").getGenericType());
    ClassOrInterfaceType middleGoal =
        ClassOrInterfaceType.forType(
            Outer.class.getDeclaredField("middleDeepGenericInnerOfOwnParameter").getGenericType());
    assertTrue(middleGoal.isGeneric());
    assertNotNull(middleOfString.getInstantiatingSubstitution(middleOfString));
    assertNull(middleOfString.getInstantiatingSubstitution(middleGoal));

    ClassOrInterfaceType genericMiddleOfString =
        ClassOrInterfaceType.forType(
            Outer.class.getDeclaredField("genericMiddleDeepGenericInnerOfString").getGenericType());
    ClassOrInterfaceType genericMiddleGoal =
        ClassOrInterfaceType.forType(
            Outer.class
                .getDeclaredField("genericMiddleDeepGenericInnerOfOwnParameter")
                .getGenericType());
    assertTrue(genericMiddleGoal.isGeneric());
    assertNotNull(genericMiddleOfString.getInstantiatingSubstitution(genericMiddleOfString));
    assertNull(genericMiddleOfString.getInstantiatingSubstitution(genericMiddleGoal));
  }

  /**
   * A class whose type parameter's bound mentions a member class of this class, with a wildcard
   * owner type.
   *
   * @param <T> the type parameter
   */
  static class WildcardOwnerBound<T extends Comparable<WildcardOwnerBound<?>.Inner>> {
    /** An inner class that declares no type parameters. */
    class Inner {}
  }

  /**
   * A class whose type parameter's bound mentions a generic member class of this class, with a
   * wildcard owner type.
   *
   * @param <T> the type parameter
   */
  static class WildcardOwnerGenericBound<
      T extends Comparable<WildcardOwnerGenericBound<?>.Inner<String>>> {
    /**
     * A generic inner class.
     *
     * @param <U> the type parameter
     */
    class Inner<U> {}
  }

  /** Methods whose return types the tests use. */
  @SuppressWarnings("unused")
  abstract static class WildcardHolder {
    abstract Outer<?> wildcardOuter();

    abstract Outer<String> stringOuter();

    abstract Outer<Integer>.Inner integerInner();

    abstract Outer<? extends Number>.Inner numberWildcardInner();

    abstract Outer<String>.Inner stringInner();

    abstract Outer<String>.GenericInner<String> genericInner();

    abstract Outer<? extends Number>.ArrayHolderInner wildcardArrayHolderInner();

    abstract Outer<? extends Number>.ListHolderInner wildcardListHolderInner();

    abstract HolderInterface<List<? extends Number>> holderOfWildcardList();

    abstract Collection<? extends CharSequence> collectionOfExtendsCharSequence();

    abstract Outer<Integer>.GenericInner<?> integerOuterWildcardGenericInner();

    abstract Outer<Long>.GenericInner<?> longOuterWildcardGenericInner();

    abstract HolderInterface<? extends Number[]> holderOfWildcardArray();

    abstract HolderInterface<? extends List<? extends Number>> wildcardHolderOfWildcardList();
  }

  /**
   * Returns the Randoop type for the return type of the given method of {@link WildcardHolder}.
   *
   * @param methodName a method name of {@link WildcardHolder}, such as {@code "wildcardOuter"}
   * @return the return type of the method
   * @throws NoSuchMethodException if {@link WildcardHolder} has no method named {@code methodName}
   */
  private static ClassOrInterfaceType wildcardHolderReturnType(String methodName)
      throws NoSuchMethodException {
    return (ClassOrInterfaceType)
        Type.forType(WildcardHolder.class.getDeclaredMethod(methodName).getGenericReturnType());
  }

  /** A subclass of {@code Outer<Integer>.StringInner}. */
  abstract static class StringInnerSubclass extends Outer<Integer>.StringInner {
    /**
     * Creates a StringInnerSubclass.
     *
     * @param outer the enclosing instance of the superclass
     */
    StringInnerSubclass(Outer<Integer> outer) {
      outer.super();
    }
  }

  /**
   * A generic subclass of a member class whose type argument is an array of the type parameter.
   *
   * @param <U> the type parameter
   */
  abstract static class ArrayChild<U> extends Outer<String>.GenericInner<U[]> {
    /**
     * Creates an ArrayChild.
     *
     * @param outer the enclosing instance of the superclass
     */
    ArrayChild(Outer<String> outer) {
      outer.super();
    }
  }

  /** Fields whose types are instantiations of {@link ArrayChild}. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  abstract static class ArrayChildFields {
    /** An {@link ArrayChild} with a wildcard argument. */
    ArrayChild<?> wildcardChild;

    /** An {@link ArrayChild} with argument {@code String}. */
    ArrayChild<String> stringChild;
  }

  /** A non-generic subclass of {@code Outer<String>.Inner}. */
  abstract static class StringOuterInnerSubclass extends Outer<String>.Inner {
    /**
     * Creates a StringOuterInnerSubclass.
     *
     * @param outer the enclosing instance of the superclass
     */
    StringOuterInnerSubclass(Outer<String> outer) {
      outer.super();
    }
  }

  /**
   * A generic subclass of {@code Outer<String>.Inner}.
   *
   * @param <V> the type parameter
   */
  abstract static class GenericStringOuterInnerSubclass<V> extends Outer<String>.Inner {
    /**
     * Creates a GenericStringOuterInnerSubclass.
     *
     * @param outer the enclosing instance of the superclass
     */
    GenericStringOuterInnerSubclass(Outer<String> outer) {
      outer.super();
    }
  }

  /**
   * A class whose type parameter's bound mentions the type parameter in its owner type.
   *
   * @param <T> the type parameter
   */
  static class OwnerBound<T extends Outer<T>.GenericInner<String>> {}

  /** A subclass of the raw type {@code Outer.GenericInner}. */
  @SuppressWarnings("rawtypes")
  abstract static class RawGenericInnerSubclass extends Outer.GenericInner {
    /**
     * Creates a RawGenericInnerSubclass.
     *
     * @param outer the enclosing instance of the superclass
     */
    RawGenericInnerSubclass(Outer<Integer> outer) {
      outer.super();
    }
  }

  /**
   * A generic subclass of {@code Outer<Integer>.GenericInner<String>}.
   *
   * @param <X> the type parameter
   */
  abstract static class GenericInnerGenericSubclass<X> extends Outer<Integer>.GenericInner<String> {
    /**
     * Creates a GenericInnerGenericSubclass.
     *
     * @param outer the enclosing instance of the superclass
     */
    GenericInnerGenericSubclass(Outer<Integer> outer) {
      outer.super();
    }
  }

  /** A class that is not generic, with generic inner classes. */
  static class NonGenericOuter {
    /**
     * A generic inner class.
     *
     * @param <B> the type parameter
     */
    class Base<B> {}

    /**
     * A generic inner class whose superclass is a generic inner class of the same class.
     *
     * @param <S> the type parameter
     */
    class Sub<S> extends Base<S> {}
  }

  /** Declares methods whose parameter types are member classes of parameterized types. */
  static class OwnerHolder {
    /**
     * A method whose parameter types are member classes of parameterized types.
     *
     * @param leaf an {@code Outer<String>.GenericMiddle<Integer>.Leaf}
     * @param child an {@code Outer<String>.Child}
     * @param inner an {@code Outer<String>.Inner}
     * @param extendsInner a list whose elements are subtypes of {@code Outer<String>.Inner}
     */
    static void m(
        Outer<String>.GenericMiddle<Integer>.Leaf leaf,
        Outer<String>.Child child,
        Outer<String>.Inner inner,
        List<? extends Outer<String>.Inner> extendsInner) {}
  }

  /**
   * Returns the parameter types of {@link OwnerHolder#m}.
   *
   * @return the parameter types of {@link OwnerHolder#m}
   */
  private static java.lang.reflect.Type[] ownerHolderParameterTypes() throws NoSuchMethodException {
    return OwnerHolder.class
        .getDeclaredMethod(
            "m", Outer.GenericMiddle.Leaf.class, Outer.Child.class, Outer.Inner.class, List.class)
        .getGenericParameterTypes();
  }

  /**
   * A non-generic member class of a generic member class keeps the outermost enclosing type, whose
   * type arguments instantiate its supertypes.
   */
  @Test
  public void memberOfGenericMemberClassSupertypesTest() throws NoSuchMethodException {
    ClassOrInterfaceType leaf = ClassOrInterfaceType.forType(ownerHolderParameterTypes()[0]);
    assertEquals(Outer.GenericMiddle.class, leaf.enclosingType.getRuntimeClass());
    assertEquals(Outer.class, leaf.enclosingType.enclosingType.getRuntimeClass());
    assertEquals(
        java.util.Collections.singletonList(
            GenericClassType.forClass(Supplier.class).instantiate(JavaTypes.STRING_TYPE)),
        leaf.getInterfaces());
  }

  /**
   * The substitution that instantiates a member class from a subclass uses the enclosing type of
   * the superclass, not that of the subclass.
   */
  @Test
  public void inheritedMemberClassSubstitutionTest() throws NoSuchMethodException {
    ClassOrInterfaceType child = ClassOrInterfaceType.forType(ownerHolderParameterTypes()[1]);
    ClassOrInterfaceType parent = ClassOrInterfaceType.forClass(Outer.Parent.class);
    TypeVariable t = GenericClassType.forClass(Outer.class).getTypeParameters().get(0);
    Substitution substitution = child.getInstantiatingSubstitution(parent);
    assertNotNull(substitution);
    assertEquals(ClassOrInterfaceType.forClass(Integer.class), substitution.get(t));
  }

  /** A parameterized type is not a subtype of a member class of a parameterized type. */
  @Test
  public void parameterizedTypeNotSubtypeOfMemberClassTest() throws NoSuchMethodException {
    ClassOrInterfaceType inner = ClassOrInterfaceType.forType(ownerHolderParameterTypes()[2]);
    InstantiatedType listOfString = JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE);
    assertFalse(listOfString.isSubtypeOfOrEqualTo(inner));
  }

  /** A wildcard bounded by a member class of a parameterized type contains that member class. */
  @Test
  public void wildcardBoundedByMemberClassTest() throws NoSuchMethodException {
    java.lang.reflect.Type[] parameterTypes = ownerHolderParameterTypes();
    ClassOrInterfaceType inner = ClassOrInterfaceType.forType(parameterTypes[2]);
    InstantiatedType extendsInner =
        (InstantiatedType) ClassOrInterfaceType.forType(parameterTypes[3]);
    TypeArgument wildcard = extendsInner.getTypeArguments().get(0);
    assertTrue(wildcard.contains(TypeArgument.forType(inner)));
    assertFalse(wildcard.contains(TypeArgument.forType(JavaTypes.STRING_TYPE)));
    assertTrue(JDKTypes.LIST_TYPE.instantiate(inner).isSubtypeOfOrEqualTo(extendsInner));
  }

  /** Declares methods whose parameter types the supertype tests use. */
  static class SupertypeHolder {
    /**
     * A method whose parameter types are non-generic member classes of parameterized types.
     *
     * @param list an {@code Outer<String>.ListOfT}
     * @param deep an {@code Outer<String>.Middle.DeepList}
     * @param child an {@code Outer<String>.Child}
     */
    static void m(
        Outer<String>.ListOfT list,
        Outer<String>.Middle.DeepList deep,
        Outer<String>.Child child) {}

    /**
     * A method whose parameter types are member classes of parameterized types.
     *
     * @param child an {@code Outer<String>.GenericChild<Integer>}
     * @param inner an {@code Outer<String>.Inner}
     */
    static void generic(Outer<String>.GenericChild<Integer> child, Outer<String>.Inner inner) {}
  }

  /**
   * The supertypes of a generic member class of a parameterized type are instantiated by the type
   * arguments of the enclosing type, as well as by those of the member class.
   */
  @Test
  public void genericMemberSubclassSupertypesTest() throws NoSuchMethodException {
    java.lang.reflect.Type[] parameterTypes =
        SupertypeHolder.class
            .getDeclaredMethod("generic", Outer.GenericChild.class, Outer.Inner.class)
            .getGenericParameterTypes();
    ClassOrInterfaceType child = ClassOrInterfaceType.forType(parameterTypes[0]);
    ClassOrInterfaceType innerOfString = ClassOrInterfaceType.forType(parameterTypes[1]);
    assertTrue(child instanceof InstantiatedType);

    assertTrue(Subtyping.isIdentical(innerOfString, child.getSuperclass()));
    assertTrue(child.isSubtypeOfOrEqualTo(innerOfString));

    InstantiatedType mapOfStringInteger =
        JDKTypes.MAP_TYPE.instantiate(JavaTypes.STRING_TYPE, JavaTypes.INT_TYPE.toBoxedPrimitive());
    assertEquals(Collections.singletonList(mapOfStringInteger), child.getInterfaces());
    assertTrue(child.isSubtypeOfOrEqualTo(mapOfStringInteger));
  }

  /**
   * The type arguments of the enclosing type instantiate the supertypes of a non-generic member
   * class of a parameterized type.
   */
  @Test
  public void nonGenericMemberClassSupertypesTest() throws NoSuchMethodException {
    java.lang.reflect.Type[] parameterTypes =
        SupertypeHolder.class
            .getDeclaredMethod(
                "m", Outer.ListOfT.class, Outer.Middle.DeepList.class, Outer.Child.class)
            .getGenericParameterTypes();
    ClassOrInterfaceType listOfString = ClassOrInterfaceType.forType(parameterTypes[0]);
    InstantiatedType arrayListOfString =
        JDKTypes.ARRAY_LIST_TYPE.instantiate(JavaTypes.STRING_TYPE);
    assertEquals(arrayListOfString, listOfString.getSuperclass());
    assertEquals(
        java.util.Collections.singletonList(
            GenericClassType.forClass(Supplier.class).instantiate(JavaTypes.STRING_TYPE)),
        listOfString.getInterfaces());

    ClassOrInterfaceType deep = ClassOrInterfaceType.forType(parameterTypes[1]);
    assertEquals(arrayListOfString, deep.getSuperclass());

    // The generic form keeps the declared type variable.
    ClassOrInterfaceType genericForm = ClassOrInterfaceType.forClass(Outer.ListOfT.class);
    assertTrue(genericForm.getSuperclass().isGeneric());
  }

  /**
   * {@code getSuperclass} and {@code getInterfaces} return the erasures (JLS section 4.8) of the
   * declared supertypes of a raw member class, such as raw {@code Outer.ListOfT}, although the
   * member class has no type parameters of its own.
   */
  @Test
  public void rawMemberClassSupertypesTest() throws NoSuchMethodException {
    java.lang.reflect.Type[] parameterTypes =
        SupertypeHolder.class
            .getDeclaredMethod(
                "m", Outer.ListOfT.class, Outer.Middle.DeepList.class, Outer.Child.class)
            .getGenericParameterTypes();
    NonParameterizedType rawArrayList = NonParameterizedType.forClass(ArrayList.class);

    NonParameterizedType rawListOfT = ClassOrInterfaceType.forType(parameterTypes[0]).getRawtype();
    assertEquals(rawArrayList, rawListOfT.getSuperclass());
    assertEquals(
        Collections.singletonList(NonParameterizedType.forClass(Supplier.class)),
        rawListOfT.getInterfaces());

    // The enclosing type Middle of raw Outer.Middle.DeepList is not generic, but its own enclosing
    // type is raw.
    NonParameterizedType rawDeep = ClassOrInterfaceType.forType(parameterTypes[1]).getRawtype();
    assertEquals(rawArrayList, rawDeep.getSuperclass());

    // The superclass of raw Outer.Child, whose declared superclass is Outer<Integer>.Parent, is raw
    // Outer.Parent, not the generic form Outer<T>.Parent.
    NonParameterizedType rawChild = ClassOrInterfaceType.forType(parameterTypes[2]).getRawtype();
    ClassOrInterfaceType rawParent = rawChild.getSuperclass();
    assertEquals(ClassOrInterfaceType.forClass(Outer.Parent.class).getRawtype(), rawParent);
    assertFalse(rawParent.isGeneric());
  }

  /** A non-generic class with a generic nested class. */
  static class NonGenericHolder {
    /**
     * A generic class whose enclosing class is not generic.
     *
     * @param <E> a type parameter
     */
    static class Base<E> {}
  }

  /**
   * A generic class with a member class whose superclass is a generic class nested in a non-generic
   * class.
   *
   * @param <T> a type parameter
   */
  static class BaseOuter<T> {
    /** A member class whose superclass is {@code NonGenericHolder.Base<T>}. */
    class BaseChild extends NonGenericHolder.Base<T> {}
  }

  /**
   * {@code getMatchingSupertype} returns null for raw {@code BaseOuter.BaseChild}, whose superclass
   * is raw {@code NonGenericHolder.Base}, because a raw type supplies no type arguments.
   */
  @Test
  public void rawSuperclassMatchingSupertypeTest() {
    NonParameterizedType rawChild =
        ClassOrInterfaceType.forClass(BaseOuter.BaseChild.class).getRawtype();
    assertNull(
        rawChild.getMatchingSupertype(GenericClassType.forClass(NonGenericHolder.Base.class)));
  }

  /**
   * A generic class whose instance method declares a local class.
   *
   * @param <T> a type parameter
   */
  static class LocalClassHolder<T> {
    /**
     * Returns a local class whose enclosing class is generic.
     *
     * @return a local class whose superclass is {@code ArrayList<String>}
     */
    Class<?> localClass() {
      @SuppressWarnings("serial")
      class Local extends ArrayList<String> {}
      return Local.class;
    }
  }

  /**
   * {@code getSuperclass} does not erase the superclass of a local class, which is not a member
   * class (JLS section 4.8), even if the enclosing class of the local class is raw.
   */
  @Test
  public void localClassOfRawTypeSupertypesTest() {
    ClassOrInterfaceType local =
        ClassOrInterfaceType.forClass(new LocalClassHolder<String>().localClass());
    assertEquals(
        JDKTypes.ARRAY_LIST_TYPE.instantiate(JavaTypes.STRING_TYPE),
        local.getRawtype().getSuperclass());
  }

  /**
   * The supertypes of a member class whose enclosing type has as its type argument a copy of the
   * type parameter with other bounds, as {@code Outer<Tcopy>.ListOfT} with {@code Tcopy extends
   * String}, mention the copy, not the declared type parameter.
   */
  @Test
  public void testSupertypesOfMemberClassOfNarrowedTypeParameter() {
    TypeVariable t = TypeVariable.forType(Outer.class.getTypeParameters()[0]);
    TypeVariable tCopy =
        t.createCopyWithBounds(
            t.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.STRING_TYPE));
    ClassOrInterfaceType genericForm = ClassOrInterfaceType.forClass(Outer.ListOfT.class);
    ClassOrInterfaceType narrowed = genericForm.substitute(new Substitution(t, tCopy));

    ReferenceType narrowedArgument =
        ((InstantiatedType) narrowed.getInterfaces().get(0)).getReferenceArguments().get(0);
    assertTrue(TypeVariable.areIdentical(tCopy, narrowedArgument));
    assertFalse(TypeVariable.areIdentical(t, narrowedArgument));

    // The generic form keeps the declared type parameter.
    ReferenceType genericArgument =
        ((InstantiatedType) genericForm.getInterfaces().get(0)).getReferenceArguments().get(0);
    assertTrue(TypeVariable.areIdentical(t, genericArgument));
  }

  /** Declares methods whose parameter types are member classes of {@link Outer}. */
  static class MemberTypeHolder {
    /**
     * A method whose parameter type is generic only through an enclosing type of its enclosing
     * type.
     *
     * @param <U> the type argument of the outermost enclosing type
     * @param inner an inner object
     */
    static <U> void middleInner(Outer<U>.Middle.Inner inner) {}

    /**
     * A method whose parameter type has an enclosing type with a fixed type argument.
     *
     * @param <U> the type argument of the outermost enclosing type
     * @param inner an inner object
     */
    static <U> void genericMiddleInner(Outer<U>.GenericMiddle<String>.Inner inner) {}

    /**
     * A method whose parameter type has an enclosing type that is not generic.
     *
     * @param <U> the type argument of the parameter type
     * @param inner an inner object
     */
    static <U> void fixedOwner(Outer<String>.GenericInner<U> inner) {}

    /**
     * A method whose parameter type has an enclosing type with a parameterized type argument.
     *
     * @param <U> the type argument of the type argument of the enclosing type
     * @param <V> the type argument of the parameter type
     * @param inner an inner object
     */
    static <U, V> void setOwner(Outer<Set<U>>.GenericInner<V> inner) {}

    /**
     * A method whose parameter type has distinct type variables as the type arguments of its
     * enclosing type and of itself.
     *
     * @param <X> the type argument of the enclosing type
     * @param <Y> the type argument of the parameter type
     * @param inner an inner object
     */
    static <X, Y> void distinctVariables(Outer<X>.GenericInner<Y> inner) {}

    /**
     * A method whose parameter type has an enclosing type with a wildcard argument.
     *
     * @param <U> the type argument of the parameter type
     * @param inner an inner object
     */
    static <U> void wildcardOwner(Outer<? extends CharSequence>.GenericInner<U> inner) {}

    /**
     * A method whose parameter type uses the same type variable in the enclosing type and as the
     * type argument.
     *
     * @param <E> the type argument of both the enclosing type and the parameter type
     * @param inner an inner object
     */
    static <E> void sameVariable(Outer<E>.GenericInner<E> inner) {}

    /**
     * A method whose parameter type is a member class that is generic only through its enclosing
     * type.
     *
     * @param <E> the type argument of the enclosing type
     * @param inner an inner object
     */
    static <E> void outerInner(Outer<E>.Inner inner) {}
  }

  /**
   * Returns the type of the parameter of the given method of {@link MemberTypeHolder}.
   *
   * @param name a method name of {@link MemberTypeHolder}, such as {@code "fixedOwner"}
   * @param parameterClass the class of the method's parameter
   * @return the type of the parameter
   */
  private static ClassOrInterfaceType memberParameterType(String name, Class<?> parameterClass)
      throws NoSuchMethodException {
    return ClassOrInterfaceType.forType(
        MemberTypeHolder.class.getDeclaredMethod(name, parameterClass)
            .getGenericParameterTypes()[0]);
  }

  /**
   * Returns {@code Outer<outerArgument>.GenericInner<innerArgument>}.
   *
   * @param outerArgument a type argument for {@link Outer}
   * @param innerArgument a type argument for {@link Outer.GenericInner}
   * @return the type {@code Outer<outerArgument>.GenericInner<innerArgument>}
   */
  private static ClassOrInterfaceType genericInnerType(
      ReferenceType outerArgument, ReferenceType innerArgument) {
    ClassOrInterfaceType genericForm = ClassOrInterfaceType.forClass(Outer.GenericInner.class);
    // The type parameters are those of Outer, then that of Outer.GenericInner.
    return genericForm.substitute(
        new Substitution(
            genericForm.getTypeParameters(), Arrays.asList(outerArgument, innerArgument)));
  }

  @Test
  public void nestedMemberClassForTypeTest() throws NoSuchMethodException {
    String outerName = Outer.class.getCanonicalName();

    // Outer<U>.Middle.Inner, where U is the method's type parameter.
    ClassOrInterfaceType middleInner = memberParameterType("middleInner", Outer.Middle.Inner.class);
    assertFalse(middleInner.isGenericForm());
    List<TypeVariable> middleInnerParameters = middleInner.getTypeParameters();
    assertEquals(1, middleInnerParameters.size());
    assertEquals(
        outerName + "<java.lang.Integer>.Middle.Inner",
        middleInner
            .substitute(
                new Substitution(middleInnerParameters, JavaTypes.INT_TYPE.toBoxedPrimitive()))
            .getFqName());

    // Outer<U>.GenericMiddle<String>.Inner, where U is the method's type parameter.
    ClassOrInterfaceType genericMiddleInner =
        memberParameterType("genericMiddleInner", Outer.GenericMiddle.Inner.class);
    assertFalse(genericMiddleInner.isGenericForm());
    List<TypeVariable> genericMiddleInnerParameters = genericMiddleInner.getTypeParameters();
    assertEquals(1, genericMiddleInnerParameters.size());
    assertEquals(
        outerName + "<java.lang.Integer>.GenericMiddle<java.lang.String>.Inner",
        genericMiddleInner
            .substitute(
                new Substitution(
                    genericMiddleInnerParameters, JavaTypes.INT_TYPE.toBoxedPrimitive()))
            .getFqName());
  }

  @Test
  public void memberClassEnclosingTypeSubstitutionTest() throws NoSuchMethodException {
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();

    // Outer<Integer>.GenericInner<String> does not instantiate Outer<String>.GenericInner<U>.
    ClassOrInterfaceType fixedOwner = memberParameterType("fixedOwner", Outer.GenericInner.class);
    assertNull(
        genericInnerType(integerType, JavaTypes.STRING_TYPE)
            .getInstantiatingSubstitution(fixedOwner));
    assertNotNull(
        genericInnerType(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE)
            .getInstantiatingSubstitution(fixedOwner));

    // Outer<List<String>>.GenericInner<String> does not instantiate Outer<Set<U>>.GenericInner<V>,
    // even though the type argument of GenericInner instantiates V.
    ClassOrInterfaceType setOwner = memberParameterType("setOwner", Outer.GenericInner.class);
    assertNull(
        genericInnerType(
                JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE), JavaTypes.STRING_TYPE)
            .getInstantiatingSubstitution(setOwner));
    Substitution substitution =
        genericInnerType(JDKTypes.SET_TYPE.instantiate(integerType), JavaTypes.STRING_TYPE)
            .getInstantiatingSubstitution(setOwner);
    assertNotNull(substitution);
    List<TypeVariable> setOwnerParameters = setOwner.getTypeParameters();
    assertEquals(integerType, substitution.get(setOwnerParameters.get(0)));
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(setOwnerParameters.get(1)));

    // Outer<String>.GenericInner<Integer> is a subtype of, but not an instantiation of,
    // Outer<? extends CharSequence>.GenericInner<U>.  getInstantiatingSubstitution agrees with
    // isInstantiationOf.
    ClassOrInterfaceType wildcardOwner =
        memberParameterType("wildcardOwner", Outer.GenericInner.class);
    ClassOrInterfaceType stringInteger = genericInnerType(JavaTypes.STRING_TYPE, integerType);
    assertFalse(stringInteger.isInstantiationOf(wildcardOwner));
    assertNull(stringInteger.getInstantiatingSubstitution(wildcardOwner));
  }

  /** A non-generic class whose superinterfaces include {@code Collection<String>}. */
  @SuppressWarnings("serial")
  static class StringList extends ArrayList<String> {}

  /** A non-generic class whose superinterfaces include {@code Collection<Integer>}. */
  @SuppressWarnings("serial")
  static class IntegerList extends ArrayList<Integer> {}

  /**
   * A generic class that is the superclass of a member class.
   *
   * @param <P> the type parameter
   */
  static class Parent<P> {}

  /**
   * A member class of a parameterized type matches a goal type that is a superclass of it, but not
   * within an invariant type argument: {@code List<Outer<String>.GenericSub<Integer>>} does not
   * instantiate {@code List<Outer<String>.GenericInner<U>>}.
   */
  @Test
  public void memberClassSubclassInTypeArgumentTest() throws NoSuchMethodException {
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    ClassOrInterfaceType fixedOwner = memberParameterType("fixedOwner", Outer.GenericInner.class);
    TypeVariable u = fixedOwner.getTypeParameters().get(0);
    ClassOrInterfaceType stringIntegerSub =
        outerMemberType(Outer.GenericSub.class, JavaTypes.STRING_TYPE, integerType);

    // Outer<String>.GenericSub<Integer> matches its superclass Outer<String>.GenericInner<U>.
    Substitution substitution = stringIntegerSub.getInstantiatingSubstitution(fixedOwner);
    assertNotNull(substitution);
    assertEquals(integerType, substitution.get(u));

    InstantiatedType listOfFixedOwner = JDKTypes.LIST_TYPE.instantiate(fixedOwner);
    assertNull(
        JDKTypes.LIST_TYPE
            .instantiate(stringIntegerSub)
            .getInstantiatingSubstitution(listOfFixedOwner));
    substitution =
        JDKTypes.LIST_TYPE
            .instantiate(genericInnerType(JavaTypes.STRING_TYPE, integerType))
            .getInstantiatingSubstitution(listOfFixedOwner);
    assertNotNull(substitution);
    assertEquals(integerType, substitution.get(u));
  }

  /**
   * A class whose superclass is raw, such as {@code RawGenericInnerSubclass extends
   * Outer.GenericInner}, does not instantiate {@code Outer<X>.GenericInner<Y>}: its raw superclass
   * supplies no type argument for {@code X} or {@code Y}. A class whose superclass is
   * parameterized, such as {@code StringInnerSubclass}, whose supertype is {@code
   * Outer<Integer>.GenericInner<String>}, does instantiate it.
   */
  @Test
  public void rawMemberSuperclassInstantiationTest() throws NoSuchMethodException {
    ClassOrInterfaceType distinctVariables =
        memberParameterType("distinctVariables", Outer.GenericInner.class);
    assertNull(
        ClassOrInterfaceType.forClass(RawGenericInnerSubclass.class)
            .getInstantiatingSubstitution(distinctVariables));

    Substitution substitution =
        ClassOrInterfaceType.forClass(StringInnerSubclass.class)
            .getInstantiatingSubstitution(distinctVariables);
    assertNotNull(substitution);
    List<TypeVariable> parameters = distinctVariables.getTypeParameters();
    assertEquals(JavaTypes.INT_TYPE.toBoxedPrimitive(), substitution.get(parameters.get(0)));
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(parameters.get(1)));
  }

  /**
   * A generic class.
   *
   * @param <V> the type parameter
   */
  static class HolderClass<V> {}

  /**
   * A generic class with two type parameters.
   *
   * @param <A> the first type parameter
   * @param <B> the second type parameter
   */
  static class Pair<A, B> {}

  /**
   * A generic interface with two type parameters.
   *
   * @param <A> the first type parameter
   * @param <B> the second type parameter
   */
  interface PairInterface<A, B> {}

  /** A field of type {@code Outer<String>.PairInner<Integer>}. */
  public Outer<String>.PairInner<Integer> pairInnerOfInteger;

  /** A field of type {@code Outer<String>.NumberInner<Integer>}. */
  public Outer<String>.NumberInner<Integer> stringNumberInnerOfInteger;

  /** A field of type {@code Outer<String>.NumberInner<? extends Number>}. */
  public Outer<String>.NumberInner<? extends Number> stringNumberInnerOfExtendsNumber;

  /** A field of type {@code Outer<Number>.NumberInner<? extends Number>}. */
  public Outer<Number>.NumberInner<? extends Number> numberNumberInnerOfExtendsNumber;

  /** A field of type {@code Outer<String>.GenericInner<Integer>}. */
  public Outer<String>.GenericInner<Integer> genericInnerOfInteger;

  /** A field of type {@code Outer<String>.NumberInner<?>}. */
  public Outer<String>.NumberInner<?> numberInnerOfWildcard;

  /** A field of type {@code Outer<String>.EnclosingSupertypeInner<Integer>}. */
  public Outer<String>.EnclosingSupertypeInner<Integer> enclosingSupertypeInnerOfInteger;

  /** A field of type {@code Outer<String>.ComparableInner<?>}. */
  public Outer<String>.ComparableInner<?> comparableInnerOfWildcard;

  /** A field of type {@code Outer<?>.GenericInner<Integer>}. */
  public Outer<?>.GenericInner<Integer> genericInnerOfWildcardOuter;

  /** A field of type {@code Outer<String>.NonGenericSupertypeInner}. */
  public Outer<String>.NonGenericSupertypeInner nonGenericSupertypeInner;

  /** A field of type {@code Outer<?>.NonGenericSupertypeInner}. */
  public Outer<?>.NonGenericSupertypeInner nonGenericSupertypeInnerOfWildcardOuter;

  /** A field of type {@code Outer<? extends Number>.ArraySupertypeInner}. */
  public Outer<? extends Number>.ArraySupertypeInner arraySupertypeInnerOfWildcardOuter;

  /** A field of type {@code HolderClass<? extends Number[]>}. */
  public HolderClass<? extends Number[]> holderClassOfWildcardNumberArray;

  /** A field of type {@code Comparable<? extends Number[]>}. */
  public Comparable<? extends Number[]> comparableOfWildcardNumberArray;

  /** A field of type {@code Outer<String>.Inner}. */
  public Outer<String>.Inner innerOfString;

  /** A field of type {@code Outer<?>.Inner}. */
  public Outer<?>.Inner innerOfWildcard;

  /** A field of type {@code Outer<Long>.Inner}. */
  public Outer<Long>.Inner innerOfLong;

  /** A field of type {@code Outer<? extends Number>.Inner}. */
  public Outer<? extends Number>.Inner innerOfNumberWildcard;

  /** A field of type {@code Outer<Integer>.Inner}. */
  public Outer<Integer>.Inner innerOfInteger;

  /** A field of type {@code NonGenericOuter.Base<String>}. */
  public NonGenericOuter.Base<String> baseOfString;

  /** A field of type {@code Outer<String>.OtherOuterSubInner}. */
  public Outer<String>.OtherOuterSubInner otherOuterSubInner;

  /** A field of type {@code Outer<String>.OtherOuterNonGenericSubInner}. */
  public Outer<String>.OtherOuterNonGenericSubInner otherOuterNonGenericSubInner;

  /**
   * Returns the type of the given parameter of {@link TypeVariableHolder#n}.
   *
   * @param i the index of the parameter
   * @return the type of the parameter
   */
  private static Type nParameterType(int i) throws NoSuchMethodException {
    return Type.forType(
        TypeVariableHolder.class.getDeclaredMethod(
                "n", List.class, Collection.class, List.class, Collection.class)
            .getGenericParameterTypes()[i]);
  }

  /**
   * Returns the type argument of the capture conversion of the given type.
   *
   * @param type a parameterized type with one wildcard argument
   * @return the capture variable that is the argument of the capture conversion of {@code type}
   */
  private static CaptureTypeVariable captureVariable(Type type) {
    InstantiatedType captured = ((InstantiatedType) type).applyCaptureConversion();
    return (CaptureTypeVariable)
        ((ReferenceArgument) captured.getTypeArguments().get(0)).getReferenceType();
  }

  @Test
  public void rawtypeIsNotSubtypeOfParameterizedTypeTest() throws NoSuchMethodException {
    GenericClassType listType = (GenericClassType) ClassOrInterfaceType.forClass(List.class);
    NonParameterizedType rawList = listType.getRawtype();
    assertTrue(rawList.isSubtypeOfOrEqualTo(listType));
    InstantiatedType listOfE =
        listType.instantiate(new ArrayList<ReferenceType>(listType.getTypeParameters()));
    assertTrue(listOfE.isGenericForm());
    assertTrue(rawList.isSubtypeOfOrEqualTo(listOfE));
    // The generic class and the instantiated type are two representations of the same type.
    assertTrue(listType.isSubtypeOfOrEqualTo(listOfE));

    // A raw type is assignable to a parameterized type only by unchecked conversion, and it is not
    // a subtype of it, even if the parameterized type mentions a type variable.
    Type listOfT =
        Type.forType(
            TypeVariableHolder.class.getDeclaredMethod("m", List.class)
                .getGenericParameterTypes()[0]);
    assertTrue(listOfT instanceof InstantiatedType);
    assertFalse(((InstantiatedType) listOfT).isGenericForm());
    assertFalse(rawList.isSubtypeOfOrEqualTo(listOfT));

    // A parameterized type is a subtype of the generic form of its class, but not of another
    // parameterized type that mentions a type variable.
    Type listOfString = nParameterType(0);
    assertTrue(listOfString.isSubtypeOfOrEqualTo(listType));
    assertTrue(listOfString.isSubtypeOfOrEqualTo(listOfE));
    assertFalse(listOfString.isSubtypeOfOrEqualTo(listOfT));

    // `? extends List<T>` does not contain `? extends List<String>`.
    WildcardArgument extendsListOfT =
        new WildcardArgument(
            new WildcardType(new EagerReferenceBound((ReferenceType) listOfT), true));
    WildcardArgument extendsListOfString =
        new WildcardArgument(
            new WildcardType(new EagerReferenceBound((ReferenceType) listOfString), true));
    assertFalse(extendsListOfT.contains(extendsListOfString));
  }

  @Test
  public void lowerBoundedWildcardContainmentTest() {
    WildcardType superString =
        new WildcardType(new EagerReferenceBound(JavaTypes.STRING_TYPE), false);
    WildcardType superObject =
        new WildcardType(new EagerReferenceBound(JavaTypes.OBJECT_TYPE), false);
    WildcardType unbounded = new WildcardType(new EagerReferenceBound(JavaTypes.OBJECT_TYPE), true);
    WildcardArgument superStringArgument = new WildcardArgument(superString);
    WildcardArgument superObjectArgument = new WildcardArgument(superObject);
    WildcardArgument unboundedArgument = new WildcardArgument(unbounded);
    // JLS 4.5.1: `? super T` contains `? super S` if T is a subtype of S.
    assertTrue(superStringArgument.contains(superObjectArgument));
    assertFalse(superObjectArgument.contains(superStringArgument));
    // `? super T` does not contain `?`, which is `? extends Object`.
    assertFalse(superStringArgument.contains(unboundedArgument));
    // `List<?>` is not a subtype of `List<? super String>`.
    GenericClassType listType = (GenericClassType) ClassOrInterfaceType.forClass(List.class);
    InstantiatedType listOfUnbounded =
        new InstantiatedType(listType, Collections.singletonList((TypeArgument) unboundedArgument));
    InstantiatedType listOfSuperString =
        new InstantiatedType(
            listType, Collections.singletonList((TypeArgument) superStringArgument));
    assertFalse(listOfUnbounded.isSubtypeOfOrEqualTo(listOfSuperString));
    assertTrue(listOfSuperString.isSubtypeOfOrEqualTo(listOfUnbounded));
  }

  @Test
  public void subtypeOfCaptureVariableTest() throws NoSuchMethodException {
    ClassOrInterfaceType stringType = ClassOrInterfaceType.forClass(String.class);
    NonParameterizedType rawComparable =
        ClassOrInterfaceType.forClass(Comparable.class).getRawtype();

    // CAP#1 of `? super String` has lower bound String.
    CaptureTypeVariable superString = captureVariable(nParameterType(2));
    assertTrue(stringType.isSubtypeOfOrEqualTo(superString));
    assertFalse(rawComparable.isSubtypeOfOrEqualTo(superString));

    // CAP#1 of `? extends Iterable<Comparable<String>>` has no lower bound.
    Type iterables = nParameterType(3);
    CaptureTypeVariable extendsIterable = captureVariable(iterables);
    assertFalse(stringType.isSubtypeOfOrEqualTo(extendsIterable));
    assertFalse(rawComparable.isSubtypeOfOrEqualTo(extendsIterable));
    Type comparables = nParameterType(1);
    assertFalse(
        comparables.isSubtypeOfOrEqualTo(((InstantiatedType) iterables).applyCaptureConversion()));

    // An explicit type variable has no lower bound.
    TypeVariable listParameter =
        ((GenericClassType) ClassOrInterfaceType.forClass(List.class)).getTypeParameters().get(0);
    assertFalse(stringType.isSubtypeOfOrEqualTo(listParameter));
    assertFalse(rawComparable.isSubtypeOfOrEqualTo(listParameter));
    assertFalse(comparables.isSubtypeOfOrEqualTo(listParameter));
  }

  @Test
  public void memberOfGenericClassSubtypeTest() {
    GenericClassType outerType = (GenericClassType) ClassOrInterfaceType.forClass(Outer.class);
    ClassOrInterfaceType innerGenericForm = ClassOrInterfaceType.forClass(Outer.Inner.class);
    assertTrue(innerGenericForm.isGenericForm());
    ClassOrInterfaceType innerOfString =
        innerGenericForm.substitute(
            new Substitution(
                outerType.getTypeParameters(), ClassOrInterfaceType.forClass(String.class)));
    assertFalse(innerOfString.isGenericForm());
    NonParameterizedType rawInner = innerGenericForm.getRawtype();
    assertFalse(rawInner.isGenericForm());

    assertTrue(innerOfString.isSubtypeOfOrEqualTo(innerGenericForm));
    assertTrue(rawInner.isSubtypeOfOrEqualTo(innerGenericForm));
    assertFalse(rawInner.isSubtypeOfOrEqualTo(innerOfString));
  }

  @Test
  public void memberOfGenericClassSupertypesTest() {
    GenericClassType outerType = (GenericClassType) ClassOrInterfaceType.forClass(Outer.class);
    ClassOrInterfaceType stringType = ClassOrInterfaceType.forClass(String.class);
    ClassOrInterfaceType innerOfString =
        ClassOrInterfaceType.forClass(Outer.InnerWithSupertypes.class)
            .substitute(new Substitution(outerType.getTypeParameters(), stringType));

    GenericClassType parentType = (GenericClassType) ClassOrInterfaceType.forClass(Parent.class);
    InstantiatedType parentOfString = parentType.instantiate(stringType);
    assertEquals(parentOfString, innerOfString.getSuperclass());
    assertTrue(innerOfString.isSubtypeOfOrEqualTo(parentOfString));

    InstantiatedType comparableOfString = JavaTypes.COMPARABLE_TYPE.instantiate(stringType);
    assertEquals(Collections.singletonList(comparableOfString), innerOfString.getInterfaces());
    assertTrue(innerOfString.isSubtypeOfOrEqualTo(comparableOfString));
  }

  /** Declares a method whose parameter types have wildcards. */
  static class WildcardParameterHolder {
    /**
     * A method whose parameter types have wildcards.
     *
     * @param unboundedList a list of unknown elements
     * @param superStrings a collection whose elements are supertypes of String
     * @param strings a list of strings
     * @param unboundedCollection a collection of unknown elements
     * @param superStringList a list whose elements are supertypes of String
     */
    static void m(
        List<?> unboundedList,
        Collection<? super String> superStrings,
        List<String> strings,
        Collection<?> unboundedCollection,
        List<? super String> superStringList) {}
  }

  /**
   * Returns the type of the given parameter of {@link WildcardParameterHolder#m}.
   *
   * @param i the index of the parameter
   * @return the type of the parameter
   */
  private static Type wildcardParameterType(int i) throws NoSuchMethodException {
    return Type.forType(
        WildcardParameterHolder.class.getDeclaredMethod(
                "m", List.class, Collection.class, List.class, Collection.class, List.class)
            .getGenericParameterTypes()[i]);
  }

  /** `? super String` does not contain `?`, though `?` contains `? super String` (JLS 4.5.1). */
  @Test
  public void inheritedWildcardSubtypeTest() throws NoSuchMethodException {
    Type unboundedList = wildcardParameterType(0);
    Type superStrings = wildcardParameterType(1);
    Type strings = wildcardParameterType(2);
    Type unboundedCollection = wildcardParameterType(3);
    Type superStringList = wildcardParameterType(4);

    assertFalse(unboundedList.isSubtypeOfOrEqualTo(superStrings));
    assertTrue(strings.isSubtypeOfOrEqualTo(superStrings));
    assertTrue(unboundedList.isSubtypeOfOrEqualTo(unboundedCollection));
    assertTrue(superStringList.isSubtypeOfOrEqualTo(superStrings));
    assertTrue(superStringList.isSubtypeOfOrEqualTo(unboundedCollection));
    assertFalse(unboundedCollection.isSubtypeOfOrEqualTo(superStrings));
  }

  /**
   * A member class of a non-generic member class of a parameterized type keeps the type arguments
   * of the outermost owner type.
   */
  @Test
  public void twoLevelMemberOfParameterizedTypeTest() throws NoSuchMethodException {
    java.lang.reflect.Type[] parameterTypes =
        TypeVariableHolder.class
            .getDeclaredMethod("deep", Outer.Middle.Deepest.class, Outer.Middle.Deepest.class)
            .getGenericParameterTypes();
    ClassOrInterfaceType ofString = ClassOrInterfaceType.forType(parameterTypes[0]);
    assertFalse(ofString.isGeneric());
    assertTrue(ofString.getTypeParameters().isEmpty());
    assertEquals(Outer.Middle.class, ofString.enclosingType.getRuntimeClass());
    ClassOrInterfaceType outerOfString = ofString.enclosingType.enclosingType;
    assertEquals(Outer.class, outerOfString.getRuntimeClass());
    assertEquals(
        java.util.Collections.singletonList(TypeArgument.forType(JavaTypes.STRING_TYPE)),
        outerOfString.getTypeArguments());

    ClassOrInterfaceType ofU = ClassOrInterfaceType.forType(parameterTypes[1]);
    assertTrue(ofU.isGeneric());
    assertFalse(ofU.isGenericForm());
    assertEquals(1, ofU.getTypeParameters().size());
    assertEquals("U", ofU.getTypeParameters().get(0).getSimpleName());
  }

  @Test
  public void genericMemberOfGenericClassTest() {
    // The generic form of a member class of a generic class has the type parameters of the
    // enclosing class as well as its own, such as [T, U] for Outer<T>.GenericInner<U>.  A type
    // argument, such as Integer in Outer<String>.GenericInner<Integer>, corresponds to a type
    // parameter that the member class declares, such as U.
    ReferenceType integerType = ReferenceType.forClass(Integer.class);

    InstantiatedType genericInnerOfInteger = (InstantiatedType) fieldType("genericInnerOfInteger");
    assertEquals(
        ((GenericClassType) ClassOrInterfaceType.forClass(HolderClass.class))
            .instantiate(integerType),
        genericInnerOfInteger.getSuperclass());
    assertEquals(
        Collections.singletonList(JavaTypes.COMPARABLE_TYPE.instantiate(integerType)),
        genericInnerOfInteger.getInterfaces());

    // The capture variable has the bound of the type parameter of NumberInner, not of Outer.
    InstantiatedType captured =
        ((InstantiatedType) fieldType("numberInnerOfWildcard")).applyCaptureConversion();
    ReferenceType capture =
        ((ReferenceArgument) captured.getTypeArguments().get(0)).getReferenceType();
    assertTrue(capture.isCaptureVariable());
    ParameterBound upperBound = ((CaptureTypeVariable) capture).getUpperTypeBound();
    Substitution substitution = Substitution.EMPTY;
    assertTrue(upperBound.isUpperBound(integerType, substitution));
    assertFalse(upperBound.isUpperBound(JavaTypes.STRING_TYPE, substitution));
  }

  /**
   * The supertypes of a member class whose enclosing type is parameterized are instantiated by the
   * type arguments of the enclosing type. {@link #supertypesOfMemberOfParameterizedType} tests a
   * member class that declares no type parameters.
   */
  @Test
  public void supertypesOfMemberClassUseEnclosingTypeArguments() {
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    InstantiatedType pairInner =
        ((GenericClassType) ClassOrInterfaceType.forClass(Outer.HolderPairInner.class))
            .instantiate(JavaTypes.STRING_TYPE, integerType);
    assertEquals(
        GenericClassType.forClass(HolderClass.class).instantiate(JavaTypes.STRING_TYPE),
        pairInner.getSuperclass());
    assertEquals(
        Collections.singletonList(
            GenericClassType.forClass(BiConsumer.class)
                .instantiate(JavaTypes.STRING_TYPE, integerType)),
        pairInner.getInterfaces());
  }

  /**
   * A generic class whose member classes are used to test that the enclosing types of member
   * classes are compared.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("ClassCanBeStatic")
  static class OwnerChain<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    class Inner<U> {}

    /** A member class that declares no type parameters, and has a generic member class. */
    class PlainMiddle {
      /**
       * A generic member class of a member class that declares no type parameters.
       *
       * @param <U> the type parameter
       */
      class Inner<U> {}
    }

    /**
     * A generic member class that has a generic member class.
     *
     * @param <M> the type parameter
     */
    class GenericMiddle<M> {
      /**
       * A generic member class of a generic member class.
       *
       * @param <U> the type parameter
       */
      class Inner<U> {}
    }
  }

  /**
   * A class whose superclass is a member class of a parameterized type.
   *
   * @param <X> the type parameter
   */
  static class InnerChild<X> extends OwnerChain<String>.Inner<X> {
    /**
     * Creates an InnerChild.
     *
     * @param outer the enclosing instance of the superclass
     */
    InnerChild(OwnerChain<String> outer) {
      outer.super();
    }
  }

  /** A field of type {@code OwnerChain<String>.Inner<Integer>}. */
  public OwnerChain<String>.Inner<Integer> stringInner;

  /** A field of type {@code OwnerChain<Number>.Inner<Integer>}. */
  public OwnerChain<Number>.Inner<Integer> numberInner;

  /** A field of type {@code InnerChild<Integer>}. */
  public InnerChild<Integer> innerChild;

  /** A field of type {@code OwnerChain<String>.PlainMiddle.Inner<Integer>}. */
  public OwnerChain<String>.PlainMiddle.Inner<Integer> stringPlainMiddleInner;

  /** Another field of type {@code OwnerChain<String>.PlainMiddle.Inner<Integer>}. */
  public OwnerChain<String>.PlainMiddle.Inner<Integer> otherStringPlainMiddleInner;

  /** A field of type {@code OwnerChain<Number>.PlainMiddle.Inner<Integer>}. */
  public OwnerChain<Number>.PlainMiddle.Inner<Integer> numberPlainMiddleInner;

  /** A field of type {@code OwnerChain<String>.GenericMiddle<Integer>.Inner<Long>}. */
  public OwnerChain<String>.GenericMiddle<Integer>.Inner<Long> stringGenericMiddleInner;

  /** A field of type {@code OwnerChain<Number>.GenericMiddle<Integer>.Inner<Long>}. */
  public OwnerChain<Number>.GenericMiddle<Integer>.Inner<Long> numberGenericMiddleInner;

  @Test
  public void subtypeComparesOwnerTypeBeyondNonGenericMiddle() {
    InstantiatedType stringType = (InstantiatedType) fieldType("stringPlainMiddleInner");
    assertTrue(stringType.isSubtypeOfOrEqualTo(fieldType("otherStringPlainMiddleInner")));
    assertFalse(stringType.isSubtypeOfOrEqualTo(fieldType("numberPlainMiddleInner")));
  }

  @Test
  public void superclassComparesOwnerType() {
    InstantiatedType childType = (InstantiatedType) fieldType("innerChild");
    assertTrue(childType.isSubtypeOfOrEqualTo(fieldType("stringInner")));
    assertFalse(childType.isSubtypeOfOrEqualTo(fieldType("numberInner")));
  }

  @Test
  public void instantiatingSubstitutionComparesOwnerOfFixedEnclosingType() {
    InstantiatedType stringLong = (InstantiatedType) fieldType("stringGenericMiddleInner");
    InstantiatedType numberLong = (InstantiatedType) fieldType("numberGenericMiddleInner");
    TypeVariable x = GenericClassType.forClass(HolderClass.class).getTypeParameters().get(0);
    List<TypeArgument> xArgument = Collections.singletonList(TypeArgument.forType(x));
    // OwnerChain<String>.GenericMiddle<Integer>.Inner<X>
    InstantiatedType stringX = new InstantiatedType(stringLong.getGenericClassType(), xArgument);
    stringX.setEnclosingType(stringLong.enclosingType);
    // OwnerChain<Number>.GenericMiddle<Integer>.Inner<X>
    InstantiatedType numberX = new InstantiatedType(numberLong.getGenericClassType(), xArgument);
    numberX.setEnclosingType(numberLong.enclosingType);

    Substitution substitution = stringLong.getInstantiatingSubstitution(stringX);
    assertNotNull(substitution);
    assertEquals(ReferenceType.forClass(Long.class), substitution.get(x));
    // No substitution for X unifies OwnerChain<String> with OwnerChain<Number>.
    assertNull(stringLong.getInstantiatingSubstitution(numberX));
  }

  @Test
  public void instantiatedBoundComparesOwnerType() {
    InstantiatedType stringType = (InstantiatedType) fieldType("stringInner");
    InstantiatedType numberType = (InstantiatedType) fieldType("numberInner");
    ParameterBound bound = new EagerReferenceBound(stringType);
    assertTrue(bound.isUpperBound(stringType, Substitution.EMPTY));
    assertFalse(bound.isUpperBound(numberType, Substitution.EMPTY));
    assertTrue(bound.isLowerBound(stringType, Substitution.EMPTY));
    assertFalse(bound.isLowerBound(numberType, Substitution.EMPTY));
  }

  @Test
  public void supertypeOfGenericMemberMentionsEnclosingParameterTest() {
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    InstantiatedType pairInnerOfInteger = (InstantiatedType) fieldType("pairInnerOfInteger");

    // Outer<String>.PairInner<Integer> extends Pair<String, Integer>.
    InstantiatedType pairOfStringInteger =
        ((GenericClassType) ClassOrInterfaceType.forClass(Pair.class))
            .instantiate(JavaTypes.STRING_TYPE, integerType);
    assertEquals(pairOfStringInteger, pairInnerOfInteger.getSuperclass());
    assertTrue(pairInnerOfInteger.isSubtypeOfOrEqualTo(pairOfStringInteger));

    // Outer<String>.PairInner<Integer> implements PairInterface<String, Integer>.
    InstantiatedType pairInterfaceOfStringInteger =
        ((GenericClassType) ClassOrInterfaceType.forClass(PairInterface.class))
            .instantiate(JavaTypes.STRING_TYPE, integerType);
    assertEquals(
        Collections.singletonList(pairInterfaceOfStringInteger),
        pairInnerOfInteger.getInterfaces());
    assertTrue(pairInnerOfInteger.isSubtypeOfOrEqualTo(pairInterfaceOfStringInteger));
  }

  @Test
  public void containmentRequiresSubtypeEnclosingTypeTest() {
    InstantiatedType stringNumberInnerOfInteger =
        (InstantiatedType) fieldType("stringNumberInnerOfInteger");
    InstantiatedType stringNumberInnerOfExtendsNumber =
        (InstantiatedType) fieldType("stringNumberInnerOfExtendsNumber");
    InstantiatedType numberNumberInnerOfExtendsNumber =
        (InstantiatedType) fieldType("numberNumberInnerOfExtendsNumber");

    // Identical enclosing types:  containment of the type arguments suffices.
    assertTrue(stringNumberInnerOfInteger.isSubtypeOfOrEqualTo(stringNumberInnerOfExtendsNumber));

    // Different enclosing types:  Outer<String> is not a subtype of Outer<Number>.
    assertFalse(stringNumberInnerOfInteger.isSubtypeOfOrEqualTo(numberNumberInnerOfExtendsNumber));
    assertFalse(
        stringNumberInnerOfExtendsNumber.isSubtypeOfOrEqualTo(numberNumberInnerOfExtendsNumber));
    assertFalse(
        numberNumberInnerOfExtendsNumber.isSubtypeOfOrEqualTo(stringNumberInnerOfExtendsNumber));
  }

  @Test
  public void genericMemberOfGenericClassEnclosingTypeArgumentTest() {
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    ReferenceType stringType = JavaTypes.STRING_TYPE;
    GenericClassType holderType =
        (GenericClassType) ClassOrInterfaceType.forClass(HolderClass.class);

    // The substitution maps the type parameter of the enclosing class, as well as the type
    // parameter that the member class declares.
    GenericClassType genericInnerType =
        (GenericClassType) ClassOrInterfaceType.forClass(Outer.GenericInner.class);
    List<TypeVariable> genericInnerParameters = genericInnerType.getTypeParameters();
    assertEquals(2, genericInnerParameters.size());
    Substitution typeSubstitution =
        ((InstantiatedType) fieldType("genericInnerOfInteger")).getTypeSubstitution();
    assertNotNull(typeSubstitution);
    assertEquals(stringType, typeSubstitution.get(genericInnerParameters.get(0)));
    assertEquals(integerType, typeSubstitution.get(genericInnerParameters.get(1)));

    // There is no substitution for a wildcard type argument of the enclosing type.
    assertNull(((InstantiatedType) fieldType("genericInnerOfWildcardOuter")).getTypeSubstitution());

    // The supertypes substitute the type argument of the enclosing type.
    ClassOrInterfaceType enclosingSupertypeInner = fieldType("enclosingSupertypeInnerOfInteger");
    assertEquals(holderType.instantiate(stringType), enclosingSupertypeInner.getSuperclass());
    assertEquals(
        Collections.singletonList(JavaTypes.COMPARABLE_TYPE.instantiate(integerType)),
        enclosingSupertypeInner.getInterfaces());
    assertTrue(enclosingSupertypeInner.isSubtypeOfOrEqualTo(holderType.instantiate(stringType)));
    assertFalse(enclosingSupertypeInner.isSubtypeOfOrEqualTo(holderType.instantiate(integerType)));

    // The bound of the capture variable substitutes the type argument of the enclosing type:  it
    // is Comparable<String>, not Comparable<T>.
    InstantiatedType captured =
        ((InstantiatedType) fieldType("comparableInnerOfWildcard")).applyCaptureConversion();
    ReferenceType capture =
        ((ReferenceArgument) captured.getTypeArguments().get(0)).getReferenceType();
    assertTrue(capture.isCaptureVariable());
    ParameterBound upperBound = ((CaptureTypeVariable) capture).getUpperTypeBound();
    Substitution substitution = Substitution.EMPTY;
    assertTrue(upperBound.isUpperBound(stringType, substitution));
    assertFalse(upperBound.isUpperBound(integerType, substitution));
  }

  @Test
  public void memberSubclassOfOtherInstantiationTest() throws NoSuchFieldException {
    // Outer<String>.OtherOuterSubInner extends Outer<Integer>.GenericInner<String>, so it
    // instantiates the generic form of GenericInner with Integer for T, not String.
    ClassOrInterfaceType subInner =
        ClassOrInterfaceType.forType(
            ClassOrInterfaceTypeTest.class.getField("otherOuterSubInner").getGenericType());
    GenericClassType genericInnerType =
        (GenericClassType) ClassOrInterfaceType.forClass(Outer.GenericInner.class);
    Substitution substitution = subInner.getInstantiatingSubstitution(genericInnerType);
    assertNotNull(substitution);
    List<TypeVariable> genericInnerParameters = genericInnerType.getTypeParameters();
    assertEquals(
        JavaTypes.INT_TYPE.toBoxedPrimitive(), substitution.get(genericInnerParameters.get(0)));
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(genericInnerParameters.get(1)));
  }

  @Test
  public void nonGenericMemberSubclassOfOtherInstantiationTest()
      throws NoSuchFieldException, NoSuchMethodException {
    // Outer<String>.OtherOuterNonGenericSubInner extends Outer<Integer>.Inner, so matching it
    // against Outer<U>.Inner binds U to Integer, not String.
    ClassOrInterfaceType subInner =
        ClassOrInterfaceType.forType(
            ClassOrInterfaceTypeTest.class
                .getField("otherOuterNonGenericSubInner")
                .getGenericType());
    ClassOrInterfaceType outerInner = memberParameterType("outerInner", Outer.Inner.class);
    Substitution substitution = subInner.getInstantiatingSubstitution(outerInner);
    assertNotNull(substitution);
    List<TypeVariable> parameters = outerInner.getTypeParameters();
    assertEquals(1, parameters.size());
    assertEquals(JavaTypes.INT_TYPE.toBoxedPrimitive(), substitution.get(parameters.get(0)));
  }

  @Test
  public void nonGenericMemberSupertypesTest() throws NoSuchFieldException {
    // The supertypes of Outer<String>.NonGenericSupertypeInner substitute String for T.
    ClassOrInterfaceType inner =
        ClassOrInterfaceType.forType(
            ClassOrInterfaceTypeTest.class.getField("nonGenericSupertypeInner").getGenericType());
    assertTrue(inner instanceof NonParameterizedType);
    GenericClassType holderType =
        (GenericClassType) ClassOrInterfaceType.forClass(HolderClass.class);
    assertEquals(holderType.instantiate(JavaTypes.STRING_TYPE), inner.getSuperclass());
    assertEquals(
        Collections.singletonList(JavaTypes.COMPARABLE_TYPE.instantiate(JavaTypes.STRING_TYPE)),
        inner.getInterfaces());
  }

  /**
   * The supertype of {@code StringInnerSubclass} that matches {@code Outer.GenericInner} is {@code
   * Outer<Integer>.GenericInner<String>}, not its superclass {@code Outer<Integer>.StringInner},
   * whose enclosing type instantiates that of {@code Outer.GenericInner}.
   */
  @Test
  public void memberClassMatchingSupertypeTest() {
    GenericClassType genericInner =
        (GenericClassType) ClassOrInterfaceType.forClass(Outer.GenericInner.class);
    InstantiatedType supertype =
        ClassOrInterfaceType.forClass(StringInnerSubclass.class).getMatchingSupertype(genericInner);
    assertNotNull(supertype);
    assertTrue(supertype.runtimeClassIs(Outer.GenericInner.class));
    assertEquals(
        Collections.singletonList(TypeArgument.forType(JavaTypes.STRING_TYPE)),
        supertype.getTypeArguments());
    // The enclosing type of the supertype is Outer<Integer>, so T maps to Integer.
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    assertEquals(genericInnerType(integerType, JavaTypes.STRING_TYPE), supertype);
    Substitution substitution =
        ClassOrInterfaceType.forClass(StringInnerSubclass.class)
            .getInstantiatingSubstitution(genericInner);
    assertNotNull(substitution);
    List<TypeVariable> genericInnerParameters = genericInner.getTypeParameters();
    assertEquals(integerType, substitution.get(genericInnerParameters.get(0)));
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(genericInnerParameters.get(1)));
  }

  /**
   * The supertype of the generic form {@code GenericInnerGenericSubclass<X>} that matches {@code
   * Outer.GenericInner} is {@code Outer<Integer>.GenericInner<String>}, with its type arguments.
   * Likewise for an interface of a generic form.
   */
  @Test
  public void genericFormMatchingSupertypeTest() {
    GenericClassType genericInner =
        (GenericClassType) ClassOrInterfaceType.forClass(Outer.GenericInner.class);
    ClassOrInterfaceType genericSubclass =
        ClassOrInterfaceType.forClass(GenericInnerGenericSubclass.class);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    assertEquals(
        genericInnerType(integerType, JavaTypes.STRING_TYPE),
        genericSubclass.getMatchingSupertype(genericInner));

    Substitution substitution = genericSubclass.getInstantiatingSubstitution(genericInner);
    assertNotNull(substitution);
    assertEquals(integerType, substitution.get(genericInner.getTypeParameters().get(0)));
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(genericInner.getTypeParameters().get(1)));

    // The supertype of the generic form Outer<T>.GenericSub<S> that matches HolderInterface is
    // HolderInterface<T>.
    GenericClassType holder =
        (GenericClassType) ClassOrInterfaceType.forClass(HolderInterface.class);
    ClassOrInterfaceType genericSub = ClassOrInterfaceType.forClass(Outer.GenericSub.class);
    InstantiatedType holderSupertype = genericSub.getMatchingSupertype(holder);
    assertNotNull(holderSupertype);
    assertEquals(
        Collections.singletonList(
            TypeArgument.forType(
                ClassOrInterfaceType.forClass(Outer.class).getTypeParameters().get(0))),
        holderSupertype.getTypeArguments());
  }

  /**
   * The supertype of {@code NonGenericOuter.Sub<String>} that matches {@code NonGenericOuter.Base}
   * is {@code Base<String>}, not {@code Sub<String>} itself, whose enclosing type instantiates that
   * of {@code NonGenericOuter.Base}.
   */
  @Test
  public void genericMemberClassMatchingSupertypeTest() {
    GenericClassType genericBase =
        (GenericClassType) ClassOrInterfaceType.forClass(NonGenericOuter.Base.class);
    ClassOrInterfaceType genericSub = ClassOrInterfaceType.forClass(NonGenericOuter.Sub.class);
    ClassOrInterfaceType stringSub =
        genericSub.substitute(
            new Substitution(genericSub.getTypeParameters(), JavaTypes.STRING_TYPE));
    InstantiatedType supertype = stringSub.getMatchingSupertype(genericBase);
    assertNotNull(supertype);
    assertTrue(supertype.runtimeClassIs(NonGenericOuter.Base.class));
    assertEquals(
        Collections.singletonList(TypeArgument.forType(JavaTypes.STRING_TYPE)),
        supertype.getTypeArguments());
  }

  /**
   * {@code Outer<String>.GenericInner<Integer>} is a subtype of itself, but not of {@code
   * Outer<Long>.GenericInner<Integer>}, whose enclosing type is unrelated.
   */
  @Test
  public void memberClassEnclosingTypeSubtypeTest() {
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    ReferenceType longType = JavaTypes.LONG_TYPE.toBoxedPrimitive();
    ClassOrInterfaceType stringInteger = genericInnerType(JavaTypes.STRING_TYPE, integerType);
    assertTrue(
        stringInteger.isSubtypeOfOrEqualTo(genericInnerType(JavaTypes.STRING_TYPE, integerType)));
    assertFalse(stringInteger.isSubtypeOfOrEqualTo(genericInnerType(longType, integerType)));
  }

  /** A non-generic class that implements a parameterized interface. */
  static class StringSupplier implements Supplier<String> {
    @Override
    public String get() {
      return "";
    }
  }

  /**
   * A generic interface.
   *
   * @param <T> a type parameter
   */
  @SuppressWarnings("UnusedTypeParameter") // only the type is of interest
  interface Wrapper<T> {}

  /**
   * A generic class whose supertype mentions the class itself in a lower-bounded wildcard.
   *
   * @param <T> a type parameter
   */
  static class SelfSuper<T> implements Wrapper<Wrapper<? super SelfSuper<T>>> {}

  /** Declares a method whose parameter types are used in subtype tests. */
  static class SubtypeHolder {
    /**
     * A method whose parameter types are used in subtype tests.
     *
     * @param suppliers a list of suppliers
     * @param inner an {@code Outer<String>.Inner}
     * @param wildcardInner an {@code Outer<?>.Inner}
     * @param integerInner an {@code Outer<Integer>.Inner}
     * @param wrappers a list of {@code Wrapper<? super SelfSuper<String>>}
     * @param supers a list of supertypes of {@code SelfSuper<String>}
     */
    static void m(
        List<? extends Supplier<?>> suppliers,
        Outer<String>.Inner inner,
        Outer<?>.Inner wildcardInner,
        Outer<Integer>.Inner integerInner,
        List<Wrapper<? super SelfSuper<String>>> wrappers,
        List<? super SelfSuper<String>> supers) {}
  }

  /**
   * Returns the parameter types of {@link SubtypeHolder#m}.
   *
   * @return the parameter types of {@link SubtypeHolder#m}
   */
  private static ClassOrInterfaceType[] subtypeHolderParameterTypes() throws NoSuchMethodException {
    java.lang.reflect.Type[] types =
        SubtypeHolder.class
            .getDeclaredMethod(
                "m",
                List.class,
                Outer.Inner.class,
                Outer.Inner.class,
                Outer.Inner.class,
                List.class,
                List.class)
            .getGenericParameterTypes();
    ClassOrInterfaceType[] result = new ClassOrInterfaceType[types.length];
    for (int i = 0; i < types.length; i++) {
      result[i] = ClassOrInterfaceType.forType(types[i]);
    }
    return result;
  }

  /**
   * A non-generic class is a subtype of a parameterized type whose type arguments contain those of
   * its matching supertype: {@code StringSupplier} is a subtype of {@code Supplier<?>}.
   */
  @Test
  public void nonGenericImplementationOfWildcardTypeTest() throws NoSuchMethodException {
    InstantiatedType suppliers = (InstantiatedType) subtypeHolderParameterTypes()[0];
    TypeArgument wildcard = suppliers.getTypeArguments().get(0);
    ReferenceType supplierOfWildcard =
        ReferenceBound.asReferenceType(((WildcardArgument) wildcard).getTypeBound());
    ClassOrInterfaceType stringSupplier = ClassOrInterfaceType.forClass(StringSupplier.class);
    assertTrue(stringSupplier.isSubtypeOfOrEqualTo(supplierOfWildcard));
    assertTrue(wildcard.contains(TypeArgument.forType(stringSupplier)));
    assertTrue(JDKTypes.LIST_TYPE.instantiate(stringSupplier).isSubtypeOfOrEqualTo(suppliers));
    // A class that does not implement Supplier.
    ClassOrInterfaceType unrelated = ClassOrInterfaceType.forClass(I.class);
    assertFalse(unrelated.isSubtypeOfOrEqualTo(supplierOfWildcard));
    assertFalse(wildcard.contains(TypeArgument.forType(unrelated)));
    assertFalse(JDKTypes.LIST_TYPE.instantiate(unrelated).isSubtypeOfOrEqualTo(suppliers));
    // The supertype Supplier<String> is not a subtype of Supplier<Integer>.
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    InstantiatedType supplierOfInteger =
        GenericClassType.forClass(Supplier.class).instantiate(integerType);
    assertFalse(stringSupplier.isSubtypeOfOrEqualTo(supplierOfInteger));
  }

  /**
   * A member class of a raw type, such as {@code Outer.ListOfT} for raw {@code Outer}, is raw, so
   * its supertypes are erased: it is not a subtype of {@code Supplier<?>}, as raw {@code ArrayList}
   * is not a subtype of {@code List<?>}. {@code Outer<String>.ListOfT} is.
   */
  @Test
  public void memberOfRawTypeIsNotSubtypeOfWildcardTypeTest() throws NoSuchMethodException {
    InstantiatedType suppliers = (InstantiatedType) subtypeHolderParameterTypes()[0];
    TypeArgument wildcard = suppliers.getTypeArguments().get(0);
    ReferenceType supplierOfWildcard =
        ReferenceBound.asReferenceType(((WildcardArgument) wildcard).getTypeBound());
    ClassOrInterfaceType genericForm = ClassOrInterfaceType.forClass(Outer.ListOfT.class);
    ClassOrInterfaceType memberOfRaw = genericForm.getRawtype();
    assertTrue(memberOfRaw.isRawtype());
    assertFalse(memberOfRaw.isSubtypeOfOrEqualTo(supplierOfWildcard));
    TypeVariable t = TypeVariable.forType(Outer.class.getTypeParameters()[0]);
    ClassOrInterfaceType memberOfString =
        genericForm.substitute(new Substitution(t, JavaTypes.STRING_TYPE));
    assertTrue(memberOfString.isSubtypeOfOrEqualTo(supplierOfWildcard));
  }

  /** A class whose superclass is {@code Outer.ListOfT}, a member class of the raw type Outer. */
  @SuppressWarnings({"rawtypes", "serial"})
  abstract static class RawListOfTChild extends Outer.ListOfT {
    /**
     * Creates a RawListOfTChild.
     *
     * @param outer an enclosing instance for the superclass
     */
    RawListOfTChild(Outer outer) {
      outer.super();
    }
  }

  /** A class whose superclass is {@code Outer<String>.ListOfT}. */
  @SuppressWarnings("serial")
  abstract static class StringListOfTChild extends Outer<String>.ListOfT {
    /**
     * Creates a StringListOfTChild.
     *
     * @param outer an enclosing instance for the superclass
     */
    StringListOfTChild(Outer<String> outer) {
      outer.super();
    }
  }

  /**
   * A class whose superclass is a member class of a raw type, {@code Outer.ListOfT}, inherits only
   * erased supertypes, so it is not a subtype of {@code Supplier<?>}. A class whose superclass is
   * {@code Outer<String>.ListOfT} is.
   */
  @Test
  public void subclassOfMemberOfRawTypeIsNotSubtypeOfWildcardTypeTest()
      throws NoSuchMethodException {
    InstantiatedType suppliers = (InstantiatedType) subtypeHolderParameterTypes()[0];
    TypeArgument wildcard = suppliers.getTypeArguments().get(0);
    ReferenceType supplierOfWildcard =
        ReferenceBound.asReferenceType(((WildcardArgument) wildcard).getTypeBound());
    ClassOrInterfaceType rawChild = ClassOrInterfaceType.forClass(RawListOfTChild.class);
    assertFalse(rawChild.isRawtype());
    assertFalse(rawChild.isSubtypeOfOrEqualTo(supplierOfWildcard));
    ClassOrInterfaceType stringChild = ClassOrInterfaceType.forClass(StringListOfTChild.class);
    assertTrue(stringChild.isSubtypeOfOrEqualTo(supplierOfWildcard));
  }

  /**
   * A non-generic member class of a parameterized type is a subtype of the same member class of a
   * parameterized type whose type arguments contain those of its enclosing type.
   */
  @Test
  public void memberClassEnclosingSubtypeTest() throws NoSuchMethodException {
    ClassOrInterfaceType[] types = subtypeHolderParameterTypes();
    ClassOrInterfaceType inner = types[1];
    ClassOrInterfaceType wildcardInner = types[2];
    ClassOrInterfaceType integerInner = types[3];
    assertTrue(inner.isSubtypeOfOrEqualTo(wildcardInner));
    assertTrue(integerInner.isSubtypeOfOrEqualTo(wildcardInner));
    assertFalse(inner.isSubtypeOfOrEqualTo(integerInner));
    assertFalse(integerInner.isSubtypeOfOrEqualTo(inner));
    assertFalse(wildcardInner.isSubtypeOfOrEqualTo(inner));
  }

  /**
   * A containment check that depends on itself terminates and fails, as javac rejects the subtype
   * relationship. Checking that {@code ? super SelfSuper<String>} contains {@code Wrapper<? super
   * SelfSuper<String>>} checks that {@code SelfSuper<String>} is a subtype of {@code Wrapper<?
   * super SelfSuper<String>>}, which repeats the containment check, because {@code
   * SelfSuper<String>} implements {@code Wrapper<Wrapper<? super SelfSuper<String>>>}.
   */
  @Test
  public void recursiveContainmentTest() throws NoSuchMethodException {
    ClassOrInterfaceType[] types = subtypeHolderParameterTypes();
    ClassOrInterfaceType wrappers = types[4];
    ClassOrInterfaceType supers = types[5];
    assertFalse(wrappers.isSubtypeOfOrEqualTo(supers));
    // A check that does not depend on itself fails too, after the recursive check.
    assertFalse(JDKTypes.LIST_TYPE.instantiate(JavaTypes.STRING_TYPE).isSubtypeOfOrEqualTo(supers));
  }

  /**
   * Returns the given member class of {@link Outer}, instantiated by the given type arguments.
   *
   * @param memberClass a member class of {@link Outer}
   * @param typeArguments the type arguments of {@link Outer} and then of {@code memberClass}
   * @return {@code memberClass} instantiated by {@code typeArguments}
   */
  private static ClassOrInterfaceType outerMemberType(
      Class<?> memberClass, ReferenceType... typeArguments) {
    ClassOrInterfaceType genericForm = ClassOrInterfaceType.forClass(memberClass);
    return genericForm.substitute(
        new Substitution(genericForm.getTypeParameters(), Arrays.asList(typeArguments)));
  }

  /**
   * {@code Integer} instantiates the supertypes of a member class of {@code Outer<Integer>}
   * wherever they use the type parameter of {@link Outer}, including in their enclosing types.
   */
  @Test
  public void memberClassOfIntegerOuterSupertypesTest() {
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    ReferenceType longType = JavaTypes.LONG_TYPE.toBoxedPrimitive();
    ClassOrInterfaceType integerStringInner = genericInnerType(integerType, JavaTypes.STRING_TYPE);
    InstantiatedType holderOfInteger =
        GenericClassType.forClass(HolderInterface.class).instantiate(integerType);

    // Outer<Integer>.GenericSub<String>, an InstantiatedType
    ClassOrInterfaceType genericSub =
        outerMemberType(Outer.GenericSub.class, integerType, JavaTypes.STRING_TYPE);
    assertEquals(integerStringInner, genericSub.getSuperclass());
    assertEquals(Collections.singletonList(holderOfInteger), genericSub.getInterfaces());
    assertTrue(genericSub.isSubtypeOfOrEqualTo(integerStringInner));
    assertFalse(genericSub.isSubtypeOfOrEqualTo(genericInnerType(longType, JavaTypes.STRING_TYPE)));
    assertTrue(genericSub.isSubtypeOfOrEqualTo(holderOfInteger));

    // Outer<Integer>.StringInner, a NonParameterizedType
    ClassOrInterfaceType stringInner = outerMemberType(Outer.StringInner.class, integerType);
    assertEquals(integerStringInner, stringInner.getSuperclass());
    assertTrue(stringInner.isSubtypeOfOrEqualTo(integerStringInner));
    assertFalse(
        stringInner.isSubtypeOfOrEqualTo(genericInnerType(longType, JavaTypes.STRING_TYPE)));

    // Outer<Integer>.HolderInner, a NonParameterizedType
    ClassOrInterfaceType holderInner = outerMemberType(Outer.HolderInner.class, integerType);
    assertEquals(Collections.singletonList(holderOfInteger), holderInner.getInterfaces());
    assertTrue(holderInner.isSubtypeOfOrEqualTo(holderOfInteger));
  }

  /**
   * The supertypes of a member class whose enclosing type has a wildcard argument, such as {@code
   * Outer<? extends Number>.ListHolderInner}, are upward projections of the declared supertypes. A
   * type argument that mentions the type parameter of the enclosing class becomes a wildcard: the
   * superclass of {@code Outer<? extends Number>.ArraySupertypeInner} is {@code HolderClass<?
   * extends Number[]>}.
   */
  @Test
  public void memberOfWildcardTypeSupertypesTest()
      throws NoSuchFieldException, NoSuchMethodException {
    // Outer<? extends Number>.ArraySupertypeInner, whose class extends HolderClass<T[]> and
    // implements Comparable<T[]>
    ClassOrInterfaceType inner =
        ClassOrInterfaceType.forType(
            ClassOrInterfaceTypeTest.class
                .getField("arraySupertypeInnerOfWildcardOuter")
                .getGenericType());
    ClassOrInterfaceType superclass = inner.getSuperclass();
    assertEquals(fieldType("holderClassOfWildcardNumberArray"), superclass);
    assertTrue(inner.isSubtypeOfOrEqualTo(superclass));
    List<ClassOrInterfaceType> interfaces = inner.getInterfaces();
    assertEquals(
        Collections.singletonList(fieldType("comparableOfWildcardNumberArray")), interfaces);
    assertTrue(inner.isSubtypeOfOrEqualTo(interfaces.get(0)));

    // Substituting the wildcard for T in HolderInterface<T[]> would yield an array of a wildcard,
    // which is
    // not a type.
    ClassOrInterfaceType arrayHolderInner = wildcardHolderReturnType("wildcardArrayHolderInner");
    ClassOrInterfaceType holderOfWildcardArray = wildcardHolderReturnType("holderOfWildcardArray");
    assertEquals(
        Collections.singletonList(holderOfWildcardArray), arrayHolderInner.getInterfaces());
    assertTrue(arrayHolderInner.isSubtypeOfOrEqualTo(holderOfWildcardArray));
    assertTrue(arrayHolderInner.getSupertypesInclusive().contains(arrayHolderInner));

    // Substituting the wildcard for T in HolderInterface<List<T>> would yield
    // HolderInterface<List<? extends
    // Number>>, which is not a supertype.
    ClassOrInterfaceType listHolderInner = wildcardHolderReturnType("wildcardListHolderInner");
    ClassOrInterfaceType wildcardHolderOfWildcardList =
        wildcardHolderReturnType("wildcardHolderOfWildcardList");
    assertEquals(
        Collections.singletonList(wildcardHolderOfWildcardList), listHolderInner.getInterfaces());
    assertTrue(listHolderInner.isSubtypeOfOrEqualTo(wildcardHolderOfWildcardList));
    assertFalse(
        listHolderInner.isSubtypeOfOrEqualTo(wildcardHolderReturnType("holderOfWildcardList")));
  }

  /**
   * {@code ClassOrInterfaceType.forType} and substitution into the generic form of a member class
   * both yield {@code Outer<T>.GenericInner<String>}, and the results are equal.
   */
  @Test
  public void genericFormOwnerEqualityTest() throws NoSuchFieldException {
    ClassOrInterfaceType fromField =
        ClassOrInterfaceType.forType(
            Outer.class.getField("ownGenericInnerOfString").getGenericType());
    ClassOrInterfaceType genericForm = ClassOrInterfaceType.forClass(Outer.GenericInner.class);
    List<TypeVariable> parameters = genericForm.getTypeParameters();
    // The type parameters are those of Outer, then that of Outer.GenericInner.
    ClassOrInterfaceType substituted =
        genericForm.substitute(
            new Substitution(parameters, Arrays.asList(parameters.get(0), JavaTypes.STRING_TYPE)));
    assertEquals(fromField, substituted);
    assertEquals(substituted, fromField);
    assertEquals(fromField.hashCode(), substituted.hashCode());
    assertFalse(fromField.equals(genericInnerType(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE)));
    // The two representations are identical too, so substitutions that map a type variable to
    // them are consistent.
    assertTrue(TypeVariable.areIdentical(fromField, substituted));
    assertTrue(TypeVariable.areIdentical(substituted, fromField));
    TypeVariable key = TypeVariable.forType(List.class.getTypeParameters()[0]);
    assertTrue(
        new Substitution(key, fromField).isConsistentWith(new Substitution(key, substituted)));
    // A copy of T with other bounds is not identical to T.
    TypeVariable t = parameters.get(0);
    TypeVariable copy =
        t.createCopyWithBounds(
            t.getLowerTypeBound(), new EagerReferenceBound(JavaTypes.STRING_TYPE));
    ClassOrInterfaceType substitutedCopy =
        genericForm.substitute(
            new Substitution(parameters, Arrays.asList(copy, JavaTypes.STRING_TYPE)));
    assertEquals(fromField, substitutedCopy);
    assertFalse(TypeVariable.areIdentical(fromField, substitutedCopy));
  }

  /**
   * {@code Outer<T>.GenericInner<String>}, whose owner type is the generic form of {@code Outer},
   * instantiates {@code Outer<X>.GenericInner<String>}, where {@code X} is a type parameter of a
   * method, by the substitution that maps {@code X} to {@code T}. The type substitution of {@code
   * Outer<T>.GenericInner<String>} maps {@code T} to itself.
   */
  @Test
  public void genericFormOwnerInstantiatesVariableOwnerTest()
      throws NoSuchFieldException, NoSuchMethodException {
    InstantiatedType fromField =
        (InstantiatedType)
            ClassOrInterfaceType.forType(
                Outer.class.getField("ownGenericInnerOfString").getGenericType());
    assertTrue(fromField.enclosingType instanceof GenericClassType);
    java.lang.reflect.Method method =
        GenericMemberHolder.class.getDeclaredMethod("ownerVariable", Outer.GenericInner.class);
    ClassOrInterfaceType goal = ClassOrInterfaceType.forType(method.getGenericParameterTypes()[0]);
    TypeVariable x = TypeVariable.forType(method.getTypeParameters()[0]);
    TypeVariable t = TypeVariable.forType(Outer.class.getTypeParameters()[0]);

    assertTrue(fromField.isInstantiationOf(goal));
    Substitution substitution = fromField.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    assertEquals(t, substitution.get(x));
    assertEquals(fromField, goal.substitute(substitution));

    Substitution typeSubstitution = fromField.getTypeSubstitution();
    assertNotNull(typeSubstitution);
    assertEquals(t, typeSubstitution.get(t));
    TypeVariable u = TypeVariable.forType(Outer.GenericInner.class.getTypeParameters()[0]);
    assertEquals(JavaTypes.STRING_TYPE, typeSubstitution.get(u));
  }

  /**
   * A generic class whose type parameter has a recursive bound, with a generic member class.
   *
   * @param <T> a type that is comparable to itself
   */
  @SuppressWarnings("unused")
  static class SelfBoundedOuter<T extends Comparable<T>> {
    /**
     * A generic member class.
     *
     * @param <U> a type
     */
    class GenericInner<U> {}

    /** A field whose owner type is the generic form of {@code SelfBoundedOuter}. */
    public GenericInner<String> ownGenericInnerOfString;

    /**
     * A method whose parameter type has an owner type with a type variable that has a recursive
     * bound.
     *
     * @param inner an inner object
     * @param <X> the type argument of the owner type
     */
    static <X extends Comparable<X>> void ownerVariable(
        SelfBoundedOuter<X>.GenericInner<String> inner) {}
  }

  /**
   * As in {@link #genericFormOwnerInstantiatesVariableOwnerTest}, but the type parameter of the
   * owner type has a recursive bound: {@code SelfBoundedOuter<T>.GenericInner<String>} instantiates
   * {@code SelfBoundedOuter<X>.GenericInner<String>}, where {@code X extends Comparable<X>}, by the
   * substitution that maps {@code X} to {@code T}.
   */
  @Test
  public void selfBoundedGenericFormOwnerInstantiatesVariableOwnerTest()
      throws NoSuchFieldException, NoSuchMethodException {
    ClassOrInterfaceType fromField =
        ClassOrInterfaceType.forType(
            SelfBoundedOuter.class.getField("ownGenericInnerOfString").getGenericType());
    java.lang.reflect.Method method =
        SelfBoundedOuter.class.getDeclaredMethod(
            "ownerVariable", SelfBoundedOuter.GenericInner.class);
    ClassOrInterfaceType goal = ClassOrInterfaceType.forType(method.getGenericParameterTypes()[0]);
    TypeVariable x = TypeVariable.forType(method.getTypeParameters()[0]);
    TypeVariable t = TypeVariable.forType(SelfBoundedOuter.class.getTypeParameters()[0]);

    assertTrue(fromField.isInstantiationOf(goal));
    Substitution substitution = fromField.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    assertEquals(t, substitution.get(x));
    assertEquals(fromField, goal.substitute(substitution));
  }

  /**
   * {@code Outer<T>.GenericInner<String>} converted from reflection and {@code
   * GenericInner<String>} constructed without an enclosing type are the same type: the constructor
   * gives the second one the enclosing type {@code Outer<T>}. So the two are equal, behave the
   * same, and compare as equal. Different concrete enclosing types still compare as different.
   */
  @Test
  public void genericFormOwnerOrderingTest() throws NoSuchFieldException {
    ClassOrInterfaceType fromField =
        ClassOrInterfaceType.forType(
            Outer.class.getField("ownGenericInnerOfString").getGenericType());
    InstantiatedType noOwner =
        new InstantiatedType(
            new GenericClassType(Outer.GenericInner.class),
            Collections.singletonList(TypeArgument.forType(JavaTypes.STRING_TYPE)));
    assertTrue(noOwner.isMemberClass());
    assertEquals(fromField, noOwner);
    assertEquals(fromField.hashCode(), noOwner.hashCode());
    assertEquals(fromField.toString(), noOwner.toString());
    assertEquals(fromField.isGeneric(), noOwner.isGeneric());
    TypeVariable outerParameter = fromField.getTypeParameters().get(0);
    Substitution integerForOuterParameter =
        new Substitution(outerParameter, JavaTypes.INT_TYPE.toBoxedPrimitive());
    assertEquals(
        fromField.substitute(integerForOuterParameter),
        noOwner.substitute(integerForOuterParameter));
    assertEquals(0, fromField.compareTo(noOwner));
    assertEquals(0, noOwner.compareTo(fromField));
    // The same holds within a type argument.
    InstantiatedType listOfFromField = JDKTypes.LIST_TYPE.instantiate(fromField);
    InstantiatedType listOfNoOwner = JDKTypes.LIST_TYPE.instantiate(noOwner);
    assertEquals(listOfFromField, listOfNoOwner);
    assertEquals(0, listOfFromField.compareTo(listOfNoOwner));

    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    ClassOrInterfaceType stringOwner =
        genericInnerType(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE);
    ClassOrInterfaceType integerOwner = genericInnerType(integerType, JavaTypes.STRING_TYPE);
    assertTrue(stringOwner.compareTo(integerOwner) != 0);
    assertTrue(stringOwner.compareTo(noOwner) != 0);
  }

  /**
   * The rawtype of {@code Outer<String>.Inner}, whose enclosing type is the raw type {@code Outer},
   * differs from {@code Outer<T>.Inner}, whose enclosing type is the generic form of {@code Outer},
   * so the two compare as different.
   */
  @Test
  public void rawOwnerOrderingTest() {
    ClassOrInterfaceType innerOfString = fieldType("innerOfString");
    ClassOrInterfaceType rawOwner = innerOfString.getRawtype();
    ClassOrInterfaceType noOwner = ClassOrInterfaceType.forClass(Outer.Inner.class);
    assertFalse(rawOwner.equals(noOwner));
    assertTrue(rawOwner.compareTo(noOwner) != 0);
    assertTrue(noOwner.compareTo(rawOwner) != 0);
  }

  /**
   * {@code GenericInner<Integer>} constructed without an enclosing type equals {@code
   * Outer<T>.GenericInner<Integer>}, so the two have the same supertypes and subtypes. The type
   * parameter {@code T} stands for itself, so neither is a subtype of {@code
   * Outer<String>.GenericInner<Integer>}, and {@code Outer<String>.GenericInner<Integer>} is a
   * subtype of neither. It is a subtype of the generic form {@code Outer<T>.GenericInner<E>}.
   */
  @Test
  public void genericFormOwnerSubtypingTest() {
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    InstantiatedType noOwner =
        new InstantiatedType(
            new GenericClassType(Outer.GenericInner.class),
            Collections.singletonList(TypeArgument.forType(integerType)));
    ClassOrInterfaceType genericForm = ClassOrInterfaceType.forClass(Outer.GenericInner.class);
    List<TypeVariable> parameters = genericForm.getTypeParameters();
    // The type parameters are those of Outer, then that of Outer.GenericInner.
    ClassOrInterfaceType genericFormOwner =
        genericForm.substitute(
            new Substitution(parameters, Arrays.asList(parameters.get(0), integerType)));
    assertEquals(genericFormOwner, noOwner);
    ClassOrInterfaceType stringOwner = genericInnerType(JavaTypes.STRING_TYPE, integerType);
    assertFalse(genericFormOwner.isSubtypeOfOrEqualTo(stringOwner));
    assertFalse(noOwner.isSubtypeOfOrEqualTo(stringOwner));
    assertFalse(stringOwner.isSubtypeOfOrEqualTo(noOwner));
    assertFalse(stringOwner.isSubtypeOfOrEqualTo(genericFormOwner));
    assertTrue(stringOwner.isSubtypeOfOrEqualTo(genericForm));
  }

  /**
   * A member class that declares no type parameters but has a parameterized enclosing type is
   * parameterized, but is not an {@link InstantiatedType}. Comparing an unrelated parameterized
   * type with it returns false.
   */
  @Test
  public void subtypeOfNonGenericMemberOfParameterizedTypeTest() throws NoSuchFieldException {
    ClassOrInterfaceType inner =
        ClassOrInterfaceType.forType(
            ClassOrInterfaceTypeTest.class.getField("nonGenericSupertypeInner").getGenericType());
    assertTrue(inner instanceof NonParameterizedType);
    assertTrue(inner.isParameterized());
    InstantiatedType listOfString =
        GenericClassType.forClass(List.class).instantiate(JavaTypes.STRING_TYPE);
    assertFalse(listOfString.isSubtypeOfOrEqualTo(inner));
    // Outer<String>.NonGenericSupertypeInner extends HolderClass<String>, not the reverse.
    InstantiatedType holderOfString =
        GenericClassType.forClass(HolderClass.class).instantiate(JavaTypes.STRING_TYPE);
    assertFalse(holderOfString.isSubtypeOfOrEqualTo(inner));
    assertTrue(inner.isSubtypeOfOrEqualTo(holderOfString));
  }

  /**
   * If the enclosing type and the type argument of a member class map the same type variable to
   * different types, then there is no instantiating substitution: {@code
   * Outer<String>.GenericInner<Integer>} does not instantiate {@code Outer<X>.GenericInner<X>}.
   */
  @Test
  public void conflictingEnclosingTypeSubstitutionTest() throws NoSuchMethodException {
    ClassOrInterfaceType goal = memberParameterType("sameVariable", Outer.GenericInner.class);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    assertNull(
        genericInnerType(JavaTypes.STRING_TYPE, integerType).getInstantiatingSubstitution(goal));
    Substitution substitution =
        genericInnerType(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE)
            .getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(goal.getTypeParameters().get(0)));
    assertNotNull(genericInnerType(integerType, integerType).getInstantiatingSubstitution(goal));
  }

  /**
   * Computing the type parameters of a class whose bound mentions a member class of the class with
   * a wildcard owner type, such as {@code WildcardOwnerBound<?>.Inner}, terminates.
   */
  @Test
  public void wildcardOwnerInOwnBoundTest() {
    for (Class<?> c : Arrays.asList(WildcardOwnerBound.class, WildcardOwnerGenericBound.class)) {
      List<TypeVariable> parameters = GenericClassType.forClass(c).getTypeParameters();
      assertEquals(1, parameters.size());
      assertTrue(
          parameters.get(0).getUpperTypeBound().toString().contains(Comparable.class.getName()));
    }
  }

  /**
   * A subclass of {@code Outer<String>.Inner} instantiates {@code Outer<E>.Inner} with {@code E}
   * mapped to {@code String}, though {@code Outer<E>.Inner} is generic only through its enclosing
   * type.
   */
  @Test
  public void subclassInstantiatesMemberGoalTest() throws NoSuchMethodException {
    ClassOrInterfaceType goal = memberParameterType("outerInner", Outer.Inner.class);
    TypeVariable e = goal.getTypeParameters().get(0);
    List<ClassOrInterfaceType> subclasses =
        Arrays.asList(
            ClassOrInterfaceType.forClass(StringOuterInnerSubclass.class),
            ((GenericClassType)
                    ClassOrInterfaceType.forClass(GenericStringOuterInnerSubclass.class))
                .instantiate(JavaTypes.INT_TYPE.toBoxedPrimitive()));
    for (ClassOrInterfaceType subclass : subclasses) {
      Substitution substitution = subclass.getInstantiatingSubstitution(goal);
      assertNotNull(subclass.toString(), substitution);
      assertEquals(JavaTypes.STRING_TYPE, substitution.get(e));
    }
  }

  /**
   * Capture conversion of a type whose enclosing type has a wildcard argument does not change a
   * capture variable that is already a type argument of the type.
   */
  @Test
  public void captureConversionKeepsExistingCaptureTest() throws NoSuchMethodException {
    ClassOrInterfaceType wildcardOuter = wildcardHolderReturnType("wildcardOuter");
    CaptureTypeVariable existingCapture = captureVariable(wildcardOuter);
    ParameterBound existingBound = existingCapture.getUpperTypeBound();
    ClassOrInterfaceType genericForm = ClassOrInterfaceType.forClass(Outer.GenericInner.class);
    InstantiatedType type =
        (InstantiatedType)
            genericForm.substitute(
                new Substitution(genericForm.getTypeParameters().get(1), existingCapture));
    type.setEnclosingType(wildcardOuter);
    InstantiatedType converted = type.applyCaptureConversion();
    assertTrue(converted.enclosingType.hasCaptureVariable());
    // assertSame, not assertEquals, which accepts a copy of the capture variable with other bounds.
    assertSame(
        existingCapture,
        ((ReferenceArgument) converted.getTypeArguments().get(0)).getReferenceType());
    assertSame(existingBound, existingCapture.getUpperTypeBound());
  }

  /**
   * A lazy bound whose owner type is the generic form {@code Outer<T>} retains it, so that a later
   * substitution for {@code T} applies to the owner type.
   */
  @Test
  public void lazyBoundRetainsGenericFormOwnerTest() throws NoSuchFieldException {
    LazyParameterBound lazyBound =
        new LazyParameterBound(Outer.class.getField("ownGenericInnerArray").getGenericType());
    ReferenceBound bound = lazyBound.toReferenceBound();
    assertNotNull(bound);
    TypeVariable t = GenericClassType.forClass(Outer.class).getTypeParameters().get(0);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    ReferenceBound substituted = bound.substitute(new Substitution(t, integerType));
    assertEquals(
        ArrayType.ofComponentType(genericInnerType(integerType, JavaTypes.STRING_TYPE)),
        substituted.getBoundType());
  }

  /**
   * Tests that a generic class is a subtype of a member class with a wildcard only if the enclosing
   * types match. {@code GenericInnerGenericSubclass<X>} extends {@code
   * Outer<Integer>.GenericInner<String>}, so it is a subtype of {@code
   * Outer<Integer>.GenericInner<?>} but not of {@code Outer<Long>.GenericInner<?>}.
   */
  @Test
  public void genericSubclassOfMemberClassWithWildcardTest() throws NoSuchMethodException {
    ClassOrInterfaceType sub = ClassOrInterfaceType.forClass(GenericInnerGenericSubclass.class);
    assertTrue(
        sub.isSubtypeOfOrEqualTo(wildcardHolderReturnType("integerOuterWildcardGenericInner")));
    assertFalse(
        sub.isSubtypeOfOrEqualTo(wildcardHolderReturnType("longOuterWildcardGenericInner")));
  }

  /**
   * Returns the type of the field of this class named {@code name}.
   *
   * @param name a field name
   * @return the type of the field of this class named {@code name}
   */
  private static ClassOrInterfaceType fieldType(String name) {
    try {
      return ClassOrInterfaceType.forType(
          ClassOrInterfaceTypeTest.class.getField(name).getGenericType());
    } catch (NoSuchFieldException e) {
      throw new Error(e);
    }
  }

  /**
   * {@code Outer<String>.Inner} is a subtype of {@code Outer<?>.Inner}, but not of {@code
   * Outer<Long>.Inner}.
   */
  @Test
  public void nonGenericMemberEnclosingTypeSubtypeTest() {
    ClassOrInterfaceType innerOfString = fieldType("innerOfString");
    ClassOrInterfaceType innerOfWildcard = fieldType("innerOfWildcard");
    ClassOrInterfaceType innerOfLong = fieldType("innerOfLong");
    assertTrue(innerOfString.isSubtypeOfOrEqualTo(innerOfString));
    assertTrue(innerOfString.isSubtypeOfOrEqualTo(innerOfWildcard));
    assertFalse(innerOfString.isSubtypeOfOrEqualTo(innerOfLong));
    assertFalse(innerOfWildcard.isSubtypeOfOrEqualTo(innerOfString));
  }

  /**
   * The generic form {@code Outer<T>.Inner} is not a subtype of {@code Outer<? extends
   * Number>.Inner}, because the type parameter {@code T} of {@code Outer} is not bounded by {@code
   * Number}. {@code Outer<Integer>.Inner} is a subtype of it.
   */
  @Test
  public void genericFormMemberWildcardEnclosingTypeSubtypeTest() {
    ClassOrInterfaceType innerGenericForm = ClassOrInterfaceType.forClass(Outer.Inner.class);
    assertTrue(innerGenericForm.isGenericForm());
    ClassOrInterfaceType innerOfNumberWildcard = fieldType("innerOfNumberWildcard");
    ClassOrInterfaceType innerOfInteger = fieldType("innerOfInteger");
    assertFalse(innerGenericForm.isSubtypeOfOrEqualTo(innerOfNumberWildcard));
    assertTrue(innerOfInteger.isSubtypeOfOrEqualTo(innerOfNumberWildcard));
    assertFalse(fieldType("innerOfString").isSubtypeOfOrEqualTo(innerOfNumberWildcard));
  }

  /**
   * The generic form {@code Outer<T>.Inner}, which is also the conversion of {@code Outer<T>.Inner}
   * written with the declared type parameter {@code T}, is a subtype of {@code Outer<?>.Inner}, but
   * not of {@code Outer<String>.Inner}.
   */
  @Test
  public void genericFormMemberUnboundedWildcardEnclosingTypeSubtypeTest() {
    ClassOrInterfaceType innerGenericForm = ClassOrInterfaceType.forClass(Outer.Inner.class);
    ClassOrInterfaceType innerOfWildcard = fieldType("innerOfWildcard");
    ClassOrInterfaceType innerOfString = fieldType("innerOfString");
    assertTrue(innerGenericForm.isSubtypeOfOrEqualTo(innerOfWildcard));
    assertFalse(innerGenericForm.isSubtypeOfOrEqualTo(innerOfString));
    assertFalse(innerOfWildcard.isSubtypeOfOrEqualTo(innerOfString));
  }

  /**
   * The generic form {@code Outer<T>.GenericMiddle<M>.Inner} is a subtype of its rawtype, whose
   * enclosing type is the raw {@code GenericMiddle}.
   */
  @Test
  public void genericFormMemberOfGenericMemberSubtypeOfRawtypeTest() {
    ClassOrInterfaceType inner = ClassOrInterfaceType.forClass(Outer.GenericMiddle.Inner.class);
    assertTrue(inner.isGenericForm());
    NonParameterizedType rawInner = inner.getRawtype();
    assertTrue(inner.isSubtypeOfOrEqualTo(rawInner));
  }

  /** A top-level class whose superclass is {@code Outer<String>.Inner}. */
  static class StringInnerChild extends Outer<String>.Inner {
    /**
     * Creates a StringInnerChild.
     *
     * @param enclosing the enclosing instance of the superclass
     */
    StringInnerChild(Outer<String> enclosing) {
      enclosing.super();
    }
  }

  /**
   * A class that extends {@code Outer<String>.Inner} is a subtype of {@code Outer<?>.Inner}, but
   * not of {@code Outer<Long>.Inner}.
   */
  @Test
  public void inheritedNonGenericMemberSubtypeTest() {
    ClassOrInterfaceType child = ClassOrInterfaceType.forClass(StringInnerChild.class);
    assertTrue(child.isSubtypeOfOrEqualTo(fieldType("innerOfString")));
    assertTrue(child.isSubtypeOfOrEqualTo(fieldType("innerOfWildcard")));
    assertFalse(child.isSubtypeOfOrEqualTo(fieldType("innerOfLong")));
  }

  /**
   * A subclass of {@code Outer<V>.Inner}.
   *
   * @param <V> the type parameter
   */
  static class InnerSubclass<V> extends Outer<V>.Inner {
    /**
     * Creates an InnerSubclass.
     *
     * @param outer an enclosing instance for the superclass
     */
    InnerSubclass(Outer<V> outer) {
      outer.super();
    }
  }

  /** A subclass of {@code Outer<String>.Inner}. */
  static class StringInnerSubclassOfInner extends Outer<String>.Inner {
    /**
     * Creates a StringInnerSubclassOfInner.
     *
     * @param outer an enclosing instance for the superclass
     */
    StringInnerSubclassOfInner(Outer<String> outer) {
      outer.super();
    }
  }

  /** A field of type {@code InnerSubclass<String>}. */
  public InnerSubclass<String> innerSubclassOfString;

  /**
   * A subclass of {@code Outer<String>.Inner} is a subtype of {@code Outer<?>.Inner}, but not of
   * {@code Outer<Long>.Inner}.
   */
  @Test
  public void subclassOfNonGenericMemberSubtypeTest() {
    ClassOrInterfaceType innerOfString = fieldType("innerOfString");
    ClassOrInterfaceType innerOfWildcard = fieldType("innerOfWildcard");
    ClassOrInterfaceType innerOfLong = fieldType("innerOfLong");
    ClassOrInterfaceType genericSubclass = fieldType("innerSubclassOfString");
    ClassOrInterfaceType nonGenericSubclass =
        ClassOrInterfaceType.forClass(StringInnerSubclassOfInner.class);
    for (ClassOrInterfaceType subclass : Arrays.asList(genericSubclass, nonGenericSubclass)) {
      assertTrue(subclass.toString(), subclass.isSubtypeOfOrEqualTo(innerOfString));
      assertTrue(subclass.toString(), subclass.isSubtypeOfOrEqualTo(innerOfWildcard));
      assertFalse(subclass.toString(), subclass.isSubtypeOfOrEqualTo(innerOfLong));
    }
  }

  /**
   * The empty substitution unifies the superclass {@code Outer<String>.Inner} of {@code
   * StringInnerChild} with that superclass, but no substitution unifies it with {@code
   * Outer<Long>.Inner}.
   */
  @Test
  public void inheritedNonGenericMemberInstantiatingSubstitutionTest() {
    ClassOrInterfaceType child = ClassOrInterfaceType.forClass(StringInnerChild.class);
    assertEquals(
        Substitution.EMPTY, child.getInstantiatingSubstitution(fieldType("innerOfString")));
    assertNull(child.getInstantiatingSubstitution(fieldType("innerOfLong")));
  }

  /**
   * The empty substitution unifies the superclass {@code Outer<String>.Inner} of the generic class
   * {@code GenericStringOuterInnerSubclass} with that superclass, but no substitution unifies it
   * with {@code Outer<Long>.Inner}.
   */
  @Test
  public void genericInheritedNonGenericMemberInstantiatingSubstitutionTest() {
    ClassOrInterfaceType child =
        ClassOrInterfaceType.forClass(GenericStringOuterInnerSubclass.class);
    assertTrue(child instanceof GenericClassType);
    assertEquals(
        Substitution.EMPTY, child.getInstantiatingSubstitution(fieldType("innerOfString")));
    assertNull(child.getInstantiatingSubstitution(fieldType("innerOfLong")));
  }

  /**
   * The supertypes of {@code Outer<?>.NonGenericSupertypeInner} and of {@code Outer<? extends
   * Number>.ArraySupertypeInner} are the same each time they are computed, so each type is a
   * subtype of a superclass or interface computed earlier.
   */
  @Test
  public void wildcardOwnerSupertypesStableTest() {
    checkSupertypesStable(fieldType("nonGenericSupertypeInnerOfWildcardOuter"));
    // The supertypes HolderClass<? extends Number[]> and Comparable<? extends Number[]> have
    // wildcard type arguments with array bounds.
    checkSupertypesStable(fieldType("arraySupertypeInnerOfWildcardOuter"));
  }

  /**
   * Fails the test, with an {@link AssertionError}, unless the supertypes of {@code inner} are the
   * same each time they are computed and {@code inner} is a subtype of each of them.
   *
   * @param inner a member class of {@link Outer} whose superclass is a {@link HolderClass}
   */
  private static void checkSupertypesStable(ClassOrInterfaceType inner) {
    ClassOrInterfaceType superclass = inner.getSuperclass();
    assertNotNull(superclass);
    assertTrue(superclass.runtimeClassIs(HolderClass.class));
    assertEquals(superclass, inner.getSuperclass());
    assertEquals(inner.getInterfaces(), inner.getInterfaces());
    assertTrue(inner.isSubtypeOfOrEqualTo(superclass));
    for (ClassOrInterfaceType iface : inner.getInterfaces()) {
      assertTrue(inner.isSubtypeOfOrEqualTo(iface));
    }
  }

  /**
   * A parameterized type is not a subtype of an unrelated member class that is parameterized only
   * through its enclosing type, and the check does not throw.
   */
  @Test
  public void subtypeOfNonGenericMemberTest() {
    ClassOrInterfaceType nonGenericSupertypeInner = fieldType("nonGenericSupertypeInner");
    assertTrue(nonGenericSupertypeInner.isParameterized());
    assertFalse(fieldType("genericInnerOfInteger").isSubtypeOfOrEqualTo(nonGenericSupertypeInner));
    assertFalse(
        JDKTypes.LIST_TYPE
            .instantiate(JavaTypes.STRING_TYPE)
            .isSubtypeOfOrEqualTo(nonGenericSupertypeInner));
  }

  /**
   * The type of a field declared as {@code NonGenericOuter.Base<String>} equals the instantiation
   * of the generic class {@code NonGenericOuter.Base}.
   */
  @Test
  public void memberOfNonGenericClassForTypeTest() {
    GenericClassType genericBase =
        (GenericClassType) ClassOrInterfaceType.forClass(NonGenericOuter.Base.class);
    InstantiatedType instantiated = genericBase.instantiate(JavaTypes.STRING_TYPE);
    ClassOrInterfaceType baseOfString = fieldType("baseOfString");
    assertTrue(baseOfString.isMemberClass());
    assertEquals(instantiated, baseOfString);
    assertEquals(instantiated.hashCode(), baseOfString.hashCode());
  }

  /**
   * A generic member class whose owner type is in declaration form, as in {@code
   * Outer<T>.GenericInner<String>}, is a member class whose enclosing type is that owner type.
   */
  @Test
  public void genericMemberClassDeclarationFormOwnerTest() {
    ClassOrInterfaceType type =
        ClassOrInterfaceType.forType(Outer.StringInner.class.getGenericSuperclass());
    assertTrue(type.runtimeClassIs(Outer.GenericInner.class));
    assertTrue(type.isMemberClass());
    assertTrue(type.enclosingType.runtimeClassIs(Outer.class));
    assertTrue(type.enclosingType.isGenericForm());
  }

  /**
   * The type arguments of both a generic member class of a parameterized type and its enclosing
   * type instantiate the supertypes of the member class, as in {@code
   * Outer<String>.GenericListOfT<Integer>}.
   */
  @Test
  public void genericMemberClassSupertypesTest() throws NoSuchMethodException {
    // The conversion is the first lookup of GenericListOfT in this test; ParameterizedType.forType
    // itself creates the generic class, with its enclosing type.
    ClassOrInterfaceType type =
        ClassOrInterfaceType.forType(
            GenericMemberHolder.class.getDeclaredMethod("m", Outer.GenericListOfT.class)
                .getGenericParameterTypes()[0]);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    InstantiatedType supplierOfInteger =
        GenericClassType.forClass(Supplier.class).instantiate(integerType);
    assertEquals(
        GenericClassType.forClass(ArrayList.class).instantiate(JavaTypes.STRING_TYPE),
        type.getSuperclass());
    assertEquals(Collections.singletonList(supplierOfInteger), type.getInterfaces());
  }

  /** A field whose type is {@code Comparable<? super Integer>}. */
  public Comparable<? super Integer> comparableOfSuperInteger;

  /** A field whose type is {@code Comparable<? super Number>}. */
  public Comparable<? super Number> comparableOfSuperNumber;

  /** A field whose type is {@code Comparable<?>}. */
  public Comparable<?> comparableOfWildcard;

  /** A field whose type is {@code Enum<? extends Enum<?>>}. */
  public Enum<? extends Enum<?>> enumOfExtendsEnumOfWildcard;

  /** A field whose type is {@code List<? extends Comparable<? super Integer>>}. */
  public List<? extends Comparable<? super Integer>> listOfExtendsComparableOfSuperInteger;

  /** A field whose type is {@code List<Integer>}. */
  public List<Integer> listOfInteger;

  /**
   * A non-generic class is a subtype of a parameterized supertype whose type arguments contain
   * those of the supertype that the class declares, as {@code Integer} is a subtype of {@code
   * Comparable<? super Integer>}.
   */
  @Test
  public void nonGenericClassSubtypeOfWildcardParameterizationTest() {
    ClassOrInterfaceType integerType = ClassOrInterfaceType.forClass(Integer.class);
    assertTrue(integerType instanceof NonParameterizedType);
    assertTrue(integerType.isSubtypeOfOrEqualTo(fieldType("comparableOfSuperInteger")));
    assertTrue(integerType.isSubtypeOfOrEqualTo(fieldType("comparableOfWildcard")));
    assertFalse(integerType.isSubtypeOfOrEqualTo(fieldType("comparableOfSuperNumber")));
    assertFalse(
        integerType.isSubtypeOfOrEqualTo(
            GenericClassType.forClass(Comparable.class).instantiate(JavaTypes.STRING_TYPE)));

    ClassOrInterfaceType timeUnitType = ClassOrInterfaceType.forClass(TimeUnit.class);
    assertTrue(timeUnitType.isSubtypeOfOrEqualTo(fieldType("enumOfExtendsEnumOfWildcard")));
    assertTrue(timeUnitType.isSubtypeOfOrEqualTo(fieldType("comparableOfWildcard")));
    assertFalse(timeUnitType.isSubtypeOfOrEqualTo(fieldType("comparableOfSuperInteger")));

    assertTrue(
        fieldType("listOfInteger")
            .isSubtypeOfOrEqualTo(fieldType("listOfExtendsComparableOfSuperInteger")));
  }

  /**
   * A rawtype is not a subtype of a parameterization of another class, even one whose type
   * arguments are all unbounded wildcards. A rawtype is assignable to such a type only by unchecked
   * conversion.
   */
  @Test
  public void rawtypeIsNotSubtypeOfWildcardParameterizationTest() {
    NonParameterizedType rawArrayList =
        ((GenericClassType) ClassOrInterfaceType.forClass(ArrayList.class)).getRawtype();
    NonParameterizedType rawList =
        ((GenericClassType) ClassOrInterfaceType.forClass(List.class)).getRawtype();
    assertTrue(rawArrayList.isSubtypeOfOrEqualTo(rawList));
    assertFalse(rawArrayList.isSubtypeOfOrEqualTo(fieldType("listOfWildcard")));
  }

  /**
   * A generic class whose member classes implement parameterized interfaces.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings({
    "UnusedTypeParameter", // the type parameter makes this class generic, so it has a rawtype
    "ClassCanBeStatic" // the member classes are inner classes, to test their enclosing types
  })
  static class RawOwner<T> {
    /** A member class that implements a parameterized interface. */
    class Supplying implements Supplier<String> {
      @Override
      public String get() {
        return "";
      }
    }

    /** A member class that is comparable to strings. */
    @SuppressWarnings({
      "ComparableType", // comparable to another type, to test subtyping
      "PMD.OverrideBothEqualsAndHashCodeOnComparable" // tests subtyping, not equality or ordering
    })
    class Comparing implements Comparable<String> {
      @Override
      public int compareTo(String other) {
        return 0;
      }
    }

    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    class GenericMember<U> {}

    /**
     * Returns a local class that implements a parameterized interface. The local class is not a
     * member class, so it is not a member of the raw type {@code RawOwner}.
     *
     * @return a local class
     */
    static Class<?> localSupplyingClass() {
      // A local class that implements a parameterized interface.
      class LocalSupplying implements Supplier<String> {
        @Override
        public String get() {
          return "";
        }
      }
      return LocalSupplying.class;
    }
  }

  /**
   * A generic class that extends a member class of a parameterized type.
   *
   * @param <X> the type parameter
   */
  @SuppressWarnings("UnusedTypeParameter") // the type parameter makes this class generic
  static class RawComparingChild<X> extends RawOwner<String>.Comparing {
    /**
     * Creates a RawComparingChild.
     *
     * @param owner the enclosing instance of the superclass
     */
    RawComparingChild(RawOwner<String> owner) {
      owner.super();
    }
  }

  /** A non-generic class that implements a parameterized interface. */
  static class SupplyingBase implements Supplier<String> {
    @Override
    public String get() {
      return "";
    }
  }

  /**
   * A generic class whose superclass is not generic.
   *
   * @param <X> the type parameter
   */
  @SuppressWarnings("UnusedTypeParameter") // the type parameter makes this class generic
  static class GenericSupplyingChild<X> extends SupplyingBase {}

  /** A field whose type is {@code Supplier<?>}. */
  public Supplier<?> supplierOfWildcard;

  /** A field whose type is {@code Comparable<? super String>}. */
  public Comparable<? super String> comparableOfSuperString;

  /**
   * A field whose type is a member class of a parameterized type that implements {@code
   * Supplier<String>}.
   */
  public RawOwner<Integer>.Supplying integerSupplying;

  /**
   * A field whose type is a member class of a raw type that implements {@code Supplier<String>}.
   */
  @SuppressWarnings("rawtypes") // tests a member class of a raw type
  public RawOwner.Supplying rawSupplyingField;

  /** A field whose type is the raw type of a generic member class of a raw type. */
  @SuppressWarnings("rawtypes") // tests a member class of a raw type
  public RawOwner.GenericMember rawGenericMemberField;

  /** A field whose type is a generic member class of a parameterized type. */
  public RawOwner<String>.GenericMember<Integer> stringIntegerMemberField;

  /**
   * The raw type of a generic member class of a generic class, such as {@code
   * RawOwner<T>.GenericMember<U>}, is a member of the raw type {@code RawOwner}, whether it comes
   * from the generic class or from reflection. A parameterized type of the member class is a
   * subtype of it.
   */
  @Test
  public void rawGenericMemberClassTest() throws NoSuchFieldException {
    NonParameterizedType fromGenericClass =
        ((GenericClassType) ClassOrInterfaceType.forClass(RawOwner.GenericMember.class))
            .getRawtype();
    ClassOrInterfaceType fromReflection =
        ClassOrInterfaceType.forType(
            ClassOrInterfaceTypeTest.class.getField("rawGenericMemberField").getGenericType());
    assertEquals(fromReflection, fromGenericClass);
    assertEquals(fromGenericClass, fromReflection);
    ClassOrInterfaceType stringIntegerMember =
        ClassOrInterfaceType.forType(
            ClassOrInterfaceTypeTest.class.getField("stringIntegerMemberField").getGenericType());
    assertTrue(stringIntegerMember.isSubtypeOfOrEqualTo(fromReflection));
  }

  /**
   * A local class in a generic class is not a member class, so it is not raw, and its supertypes
   * are not erased.
   */
  @Test
  public void localClassOfGenericClassIsNotRawTest() {
    ClassOrInterfaceType local = ClassOrInterfaceType.forType(RawOwner.localSupplyingClass());
    assertFalse(local.isRawtype());
    assertTrue(local.isSubtypeOfOrEqualTo(fieldType("supplierOfWildcard")));
  }

  /**
   * The supertypes of a rawtype are erased (JLS section 4.8), but only along the edges from a
   * rawtype. A supertype of a non-generic supertype of a rawtype is not erased: raw {@code
   * GenericSupplyingChild} extends {@code SupplyingBase}, which implements {@code
   * Supplier<String>}, so raw {@code GenericSupplyingChild} is a subtype of {@code Supplier<?>}. By
   * contrast, raw {@code ArrayList} is not a subtype of {@code List<?>}; see {@link
   * #rawtypeIsNotSubtypeOfWildcardParameterizationTest}.
   *
   * <p>A member class of a raw type is raw, so its supertypes are erased too. That includes the
   * superclass of a rawtype that is a member class of a parameterized type: the superclass of raw
   * {@code RawComparingChild} is {@code Comparing}, a member of raw {@code RawOwner}, not {@code
   * RawOwner<String>.Comparing}.
   */
  @Test
  public void rawtypeSupertypesAreErasedTest() throws NoSuchFieldException {
    NonParameterizedType rawSupplyingChild =
        ((GenericClassType) ClassOrInterfaceType.forClass(GenericSupplyingChild.class))
            .getRawtype();
    assertTrue(rawSupplyingChild.isSubtypeOfOrEqualTo(fieldType("supplierOfWildcard")));

    NonParameterizedType rawComparingChild =
        ((GenericClassType) ClassOrInterfaceType.forClass(RawComparingChild.class)).getRawtype();
    ClassOrInterfaceType comparing = rawComparingChild.getSuperclass();
    assertNotNull(comparing);
    assertTrue(comparing.isRawtype());
    assertFalse(rawComparingChild.isSubtypeOfOrEqualTo(fieldType("comparableOfSuperString")));

    NonParameterizedType rawSupplying =
        ClassOrInterfaceType.forClass(RawOwner.Supplying.class).getRawtype();
    assertTrue(rawSupplying.isRawtype());
    assertFalse(rawSupplying.isSubtypeOfOrEqualTo(fieldType("supplierOfWildcard")));
    // Reflection represents the type of a field declared as RawOwner.Supplying by a Class object.
    ClassOrInterfaceType rawSupplyingField =
        ClassOrInterfaceType.forType(
            ClassOrInterfaceTypeTest.class.getField("rawSupplyingField").getGenericType());
    assertTrue(rawSupplyingField.isRawtype());
    assertFalse(rawSupplyingField.isSubtypeOfOrEqualTo(fieldType("supplierOfWildcard")));
    ClassOrInterfaceType integerSupplying =
        ClassOrInterfaceType.forType(
            ClassOrInterfaceTypeTest.class.getField("integerSupplying").getGenericType());
    assertFalse(integerSupplying.isRawtype());
    assertTrue(integerSupplying.isSubtypeOfOrEqualTo(fieldType("supplierOfWildcard")));
  }

  /**
   * The supertypes of a member class whose enclosing type has a copy of its type parameter with
   * other bounds, as in {@code Outer<T extends Integer>.ListOfT}, have that copy, although the
   * enclosing type is equal to the generic form {@code Outer<T>}.
   */
  @Test
  public void memberClassSupertypesKeepRefinedBoundTest() {
    ClassOrInterfaceType genericForm = ClassOrInterfaceType.forClass(Outer.ListOfT.class);
    TypeVariable t = genericForm.getTypeParameters().get(0);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    TypeVariable tCopy =
        t.createCopyWithBounds(t.getLowerTypeBound(), new EagerReferenceBound(integerType));
    ClassOrInterfaceType refined = genericForm.substitute(new Substitution(t, tCopy));
    assertTrue(refined.enclosingType.isGenericForm());

    List<ClassOrInterfaceType> interfaces = refined.getInterfaces();
    assertEquals(1, interfaces.size());
    ReferenceType supplierArgument =
        ((ReferenceArgument) interfaces.get(0).getTypeArguments().get(0)).getReferenceType();
    assertTrue(TypeVariable.areIdentical(tCopy, supplierArgument));

    ClassOrInterfaceType superclass = refined.getSuperclass();
    assertNotNull(superclass);
    ReferenceType listArgument =
        ((ReferenceArgument) superclass.getTypeArguments().get(0)).getReferenceType();
    assertTrue(TypeVariable.areIdentical(tCopy, listArgument));
  }

  /**
   * Matching {@code Outer<Tcopy>.ListOfT}, where {@code Tcopy} is a copy of {@code T} with a
   * narrower bound, with {@code Outer<T>.ListOfT} binds {@code T} to {@code Tcopy}, though the two
   * types are equal. So does matching a type that contains it, such as {@code
   * List<Outer<Tcopy>.ListOfT>}, with the corresponding type that contains {@code
   * Outer<T>.ListOfT}.
   */
  @Test
  public void refinedOwnerInstantiatingSubstitutionTest() {
    ClassOrInterfaceType genericForm = ClassOrInterfaceType.forClass(Outer.ListOfT.class);
    TypeVariable t = genericForm.getTypeParameters().get(0);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    TypeVariable tCopy =
        t.createCopyWithBounds(t.getLowerTypeBound(), new EagerReferenceBound(integerType));
    ClassOrInterfaceType refined = genericForm.substitute(new Substitution(t, tCopy));
    assertEquals(genericForm, refined);

    Substitution substitution = refined.getInstantiatingSubstitution(genericForm);
    assertNotNull(substitution);
    ReferenceType binding = substitution.get(t);
    assertNotNull(binding);
    assertTrue(TypeVariable.areIdentical(tCopy, binding));

    GenericClassType listType = GenericClassType.forClass(List.class);
    InstantiatedType listOfRefined = listType.instantiate(refined);
    InstantiatedType listOfGenericForm = listType.instantiate(genericForm);
    assertEquals(listOfGenericForm, listOfRefined);
    Substitution nestedSubstitution = listOfRefined.getInstantiatingSubstitution(listOfGenericForm);
    assertNotNull(nestedSubstitution);
    ReferenceType nestedBinding = nestedSubstitution.get(t);
    assertNotNull(nestedBinding);
    assertTrue(TypeVariable.areIdentical(tCopy, nestedBinding));
  }

  /**
   * {@code Outer<String>.GenericInner<Integer>} is not an instantiation of {@code
   * Outer<X>.GenericInner<X>}, because the bindings of {@code X} conflict.
   */
  @Test
  public void conflictingInstantiationTest() throws NoSuchMethodException {
    ClassOrInterfaceType sameVariable =
        memberParameterType("sameVariable", Outer.GenericInner.class);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    assertFalse(
        genericInnerType(JavaTypes.STRING_TYPE, integerType).isInstantiationOf(sameVariable));
    assertTrue(genericInnerType(integerType, integerType).isInstantiationOf(sameVariable));
  }

  /**
   * A subclass of {@code Outer<String>.Inner} is a subtype of {@code Outer<?>.Inner}, whether or
   * not the subclass is generic.
   */
  @Test
  public void subclassOfMemberWithWildcardOwnerTest() {
    ClassOrInterfaceType innerOfWildcard = fieldType("innerOfWildcard");
    ClassOrInterfaceType innerOfLong = fieldType("innerOfLong");
    ClassOrInterfaceType nonGeneric = ClassOrInterfaceType.forClass(StringOuterInnerSubclass.class);
    assertTrue(nonGeneric.isSubtypeOfOrEqualTo(innerOfWildcard));
    assertFalse(nonGeneric.isSubtypeOfOrEqualTo(innerOfLong));
    InstantiatedType generic =
        ((GenericClassType) ClassOrInterfaceType.forClass(GenericStringOuterInnerSubclass.class))
            .instantiate(JavaTypes.STRING_TYPE);
    assertTrue(generic.isSubtypeOfOrEqualTo(innerOfWildcard));
    assertFalse(generic.isSubtypeOfOrEqualTo(innerOfLong));
  }

  /**
   * A type parameter bound whose owner type mentions the type parameter is converted without
   * infinite recursion.
   */
  @Test
  public void ownerBoundTest() {
    GenericClassType ownerBound =
        (GenericClassType) ClassOrInterfaceType.forClass(OwnerBound.class);
    assertEquals(1, ownerBound.getTypeParameters().size());
    assertTrue(ownerBound.getTypeParameters().get(0).getUpperTypeBound().isGeneric());
  }

  /**
   * Bounds that are member classes parameterized only through their enclosing type are checked
   * without throwing.
   */
  @Test
  public void memberClassBoundTest() {
    ClassOrInterfaceType innerOfString = fieldType("innerOfString");
    ClassOrInterfaceType innerOfWildcard = fieldType("innerOfWildcard");
    ClassOrInterfaceType innerOfLong = fieldType("innerOfLong");
    Substitution empty = Substitution.EMPTY;
    ReferenceType numberType = ReferenceType.forClass(Number.class);

    // Unrelated candidates are rejected.
    assertFalse(ParameterBound.forType(numberType).isLowerBound(innerOfString, empty));
    assertFalse(ParameterBound.forType(innerOfString).isLowerBound(numberType, empty));
    assertFalse(ParameterBound.forType(innerOfWildcard).isUpperBound(numberType, empty));
    assertFalse(ParameterBound.forType(numberType).isUpperBound(innerOfString, empty));

    // Matching member classes are accepted.
    assertTrue(ParameterBound.forType(innerOfString).isLowerBound(innerOfWildcard, empty));
    assertFalse(ParameterBound.forType(innerOfLong).isLowerBound(innerOfString, empty));
    assertTrue(ParameterBound.forType(innerOfWildcard).isUpperBound(innerOfString, empty));
    assertFalse(ParameterBound.forType(innerOfString).isUpperBound(innerOfLong, empty));
  }

  /**
   * Instantiating a member class checks each type argument, including that of the enclosing type,
   * against the bound of the corresponding type parameter.
   */
  @Test
  public void instantiateMemberClassBoundsTest() {
    // The type arguments of Outer<T>.NumberInner<U extends Number> are for T, then for U.
    // instantiate checks the bound of U against the type argument for U, not the one for T.
    GenericClassType numberInner =
        (GenericClassType) ClassOrInterfaceType.forClass(Outer.NumberInner.class);
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    // Outer<String>.NumberInner<Integer> is valid; Outer<Integer>.NumberInner<String> is not,
    // because of the bound of NumberInner's type parameter.
    ClassOrInterfaceType expected = fieldType("stringNumberInnerOfInteger");
    assertEquals(expected, numberInner.instantiate(JavaTypes.STRING_TYPE, integerType));
    assertEquals(
        expected, numberInner.instantiate(Arrays.asList(JavaTypes.STRING_TYPE, integerType)));
    List<TypeArgument> expectedArguments =
        Collections.singletonList(TypeArgument.forType(integerType));
    assertEquals(
        expectedArguments,
        numberInner.instantiate(JavaTypes.STRING_TYPE, integerType).getTypeArguments());
    assertEquals(
        expectedArguments,
        numberInner
            .instantiate(Arrays.asList(JavaTypes.STRING_TYPE, integerType))
            .getTypeArguments());
    assertThrows(
        IllegalArgumentException.class,
        () -> numberInner.instantiate(integerType, JavaTypes.STRING_TYPE));
    assertThrows(
        IllegalArgumentException.class,
        () -> numberInner.instantiate(Arrays.asList(integerType, JavaTypes.STRING_TYPE)));

    // NumberOuter<T extends Number>.Inner<U>:  U is unbounded, so NumberOuter<String>.Inner<String>
    // is rejected only because of the bound of the enclosing class's type parameter.
    GenericClassType inner =
        (GenericClassType) ClassOrInterfaceType.forClass(NumberOuter.Inner.class);
    inner.instantiate(integerType, JavaTypes.STRING_TYPE);
    inner.instantiate(Arrays.asList(integerType, JavaTypes.STRING_TYPE));
    assertThrows(
        IllegalArgumentException.class,
        () -> inner.instantiate(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE));
    assertThrows(
        IllegalArgumentException.class,
        () -> inner.instantiate(Arrays.asList(JavaTypes.STRING_TYPE, JavaTypes.STRING_TYPE)));
  }

  /** Tests that a member class has a wildcard if its enclosing type does. */
  @Test
  public void memberOfWildcardTypeHasWildcardTest() throws NoSuchMethodException {
    ClassOrInterfaceType wildcardOuter = wildcardHolderReturnType("wildcardOuter");
    ClassOrInterfaceType stringOuter = wildcardHolderReturnType("stringOuter");
    assertTrue(wildcardOuter.hasWildcard());
    assertFalse(stringOuter.hasWildcard());

    // Set the enclosing types directly, to test hasWildcard independently of Type.forType and of
    // the owner type that it preserves for a reflected member type.

    // Outer<?>.Inner and Outer<String>.Inner
    NonParameterizedType wildcardInner = new NonParameterizedType(Outer.Inner.class);
    wildcardInner.setEnclosingType(wildcardOuter);
    assertTrue(wildcardInner.hasWildcard());
    NonParameterizedType stringInner = new NonParameterizedType(Outer.Inner.class);
    stringInner.setEnclosingType(stringOuter);
    assertFalse(stringInner.hasWildcard());

    // Outer<?>.GenericInner<String> and Outer<String>.GenericInner<String>
    InstantiatedType wildcardGenericInner =
        (InstantiatedType) wildcardHolderReturnType("genericInner");
    wildcardGenericInner.setEnclosingType(wildcardOuter);
    assertTrue(wildcardGenericInner.hasWildcard());
    InstantiatedType stringGenericInner =
        (InstantiatedType) wildcardHolderReturnType("genericInner");
    stringGenericInner.setEnclosingType(stringOuter);
    assertFalse(stringGenericInner.hasWildcard());

    // A type that contains Outer<?>.Inner:  List<Outer<?>.Inner> and Outer<?>.Inner[]
    GenericClassType listType = (GenericClassType) ClassOrInterfaceType.forClass(List.class);
    assertTrue(listType.instantiate(wildcardInner).hasWildcard());
    assertFalse(listType.instantiate(stringInner).hasWildcard());
    assertTrue(ArrayType.ofComponentType(wildcardInner).hasWildcard());
    assertFalse(ArrayType.ofComponentType(stringInner).hasWildcard());
  }

  /** A class or interface type does not instantiate a generic array type. */
  @Test
  public void testNoInstantiatingSubstitutionForArrayGoal() {
    TypeVariable t = GenericClassType.forClass(List.class).getTypeParameters().get(0);
    ArrayType arrayOfT = ArrayType.ofComponentType(t);
    assertNull(JavaTypes.STRING_TYPE.getInstantiatingSubstitution(arrayOfT));
    GenericClassType listType = GenericClassType.forClass(List.class);
    TypeArgument stringArgument =
        listType.instantiate(JavaTypes.STRING_TYPE).getTypeArguments().get(0);
    TypeArgument arrayArgument = listType.instantiate(arrayOfT).getTypeArguments().get(0);
    assertNull(stringArgument.getInstantiatingSubstitution(arrayArgument));
  }

  /**
   * A parameterized subclass of a member class instantiates the member class through its
   * superclass: {@code ArrayChild<String>}, whose superclass is {@code
   * Outer<String>.GenericInner<String[]>}, binds {@code X} to {@code String} and {@code Y} to
   * {@code String[]} in {@code Outer<X>.GenericInner<Y>}. For {@code ArrayChild<?>}, the superclass
   * is that of its capture conversion, so the wildcard is not substituted into {@code U[]}.
   */
  @Test
  public void parameterizedSubclassOfMemberInstantiationTest()
      throws NoSuchMethodException, NoSuchFieldException {
    ClassOrInterfaceType distinctVariables =
        memberParameterType("distinctVariables", Outer.GenericInner.class);
    List<TypeVariable> parameters = distinctVariables.getTypeParameters();
    ClassOrInterfaceType stringChild =
        ClassOrInterfaceType.forType(
            ArrayChildFields.class.getDeclaredField("stringChild").getGenericType());
    Substitution substitution = stringChild.getInstantiatingSubstitution(distinctVariables);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(parameters.get(0)));
    assertEquals(
        ArrayType.ofComponentType(JavaTypes.STRING_TYPE), substitution.get(parameters.get(1)));

    ClassOrInterfaceType wildcardChild =
        ClassOrInterfaceType.forType(
            ArrayChildFields.class.getDeclaredField("wildcardChild").getGenericType());
    Substitution wildcardSubstitution =
        wildcardChild.getInstantiatingSubstitution(distinctVariables);
    assertNotNull(wildcardSubstitution);
    assertEquals(JavaTypes.STRING_TYPE, wildcardSubstitution.get(parameters.get(0)));
    ReferenceType wildcardY = wildcardSubstitution.get(parameters.get(1));
    assertTrue(wildcardY instanceof ArrayType);
    assertTrue(((ArrayType) wildcardY).getComponentType() instanceof CaptureTypeVariable);
  }

  /**
   * A generic subclass of a member class whose type argument is the type parameter.
   *
   * @param <S> the type parameter
   */
  abstract static class PlainChild<S> extends Outer<String>.GenericInner<S> {
    /**
     * Creates a PlainChild.
     *
     * @param outer the enclosing instance of the superclass
     */
    PlainChild(Outer<String> outer) {
      outer.super();
    }
  }

  /** Types for {@link #wildcardSubclassOfMemberMatchesWildcardGoalTest}. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class PlainChildFields {
    /** A {@link PlainChild} with a lower-bounded wildcard argument. */
    PlainChild<? super Integer> superChild;

    /**
     * A method whose parameter type has an owner type variable and a wildcard argument.
     *
     * @param <X> the type argument of the owner type
     * @param inner an inner object
     */
    static <X> void superInteger(Outer<X>.GenericInner<? super Integer> inner) {}
  }

  /**
   * A subclass of a member class whose wildcard argument is the argument of its superclass
   * instantiates a goal type with the same wildcard: {@code PlainChild<? super Integer>}, whose
   * superclass is {@code Outer<String>.GenericInner<? super Integer>}, binds {@code X} to {@code
   * String} in {@code Outer<X>.GenericInner<? super Integer>}.
   */
  @Test
  public void wildcardSubclassOfMemberMatchesWildcardGoalTest()
      throws NoSuchMethodException, NoSuchFieldException {
    ClassOrInterfaceType goal =
        ClassOrInterfaceType.forType(
            PlainChildFields.class.getDeclaredMethod("superInteger", Outer.GenericInner.class)
                .getGenericParameterTypes()[0]);
    ClassOrInterfaceType superChild =
        ClassOrInterfaceType.forType(
            PlainChildFields.class.getDeclaredField("superChild").getGenericType());
    Substitution substitution = superChild.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(goal.getTypeParameters().get(0)));
  }

  /**
   * A generic class, to be the superclass of {@link StringParentChild}.
   *
   * @param <P> the type parameter
   */
  static class WildcardParent<P> {}

  /**
   * A generic class whose superclass is {@code WildcardParent<String>}.
   *
   * @param <X> the type parameter
   */
  static class StringParentChild<X> extends WildcardParent<String> {}

  /** Types for {@link #genericClassSubtypeOfWildcardSuperclassTest}. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class WildcardParentFields {
    /** A {@link WildcardParent} of a number. */
    WildcardParent<? extends Number> numberParent;

    /** A {@link WildcardParent} of a character sequence. */
    WildcardParent<? extends CharSequence> charSequenceParent;
  }

  /**
   * The generic class {@code StringParentChild<X>}, whose superclass is {@code
   * WildcardParent<String>}, is a subtype of {@code WildcardParent<? extends CharSequence>} but not
   * of {@code WildcardParent<? extends Number>}.
   */
  @Test
  public void genericClassSubtypeOfWildcardSuperclassTest() throws NoSuchFieldException {
    GenericClassType child = GenericClassType.forClass(StringParentChild.class);
    ClassOrInterfaceType numberParent =
        ClassOrInterfaceType.forType(
            WildcardParentFields.class.getDeclaredField("numberParent").getGenericType());
    ClassOrInterfaceType charSequenceParent =
        ClassOrInterfaceType.forType(
            WildcardParentFields.class.getDeclaredField("charSequenceParent").getGenericType());
    assertFalse(child.isSubtypeOfOrEqualTo(numberParent));
    assertTrue(child.isSubtypeOfOrEqualTo(charSequenceParent));
  }

  /**
   * A generic class whose subclasses supply its type argument.
   *
   * @param <P> a type parameter
   */
  static class DeclaredParent<P> {}

  /**
   * A generic class whose superclass is {@code DeclaredParent<String>}.
   *
   * @param <X> a type parameter that the superclass does not mention
   */
  static class StringChildOfDeclaredParent<X> extends DeclaredParent<String> {}

  /**
   * A generic class whose superclass is {@code DeclaredParent<X>}.
   *
   * @param <X> a type parameter that is the type argument of the superclass
   */
  static class SameChildOfDeclaredParent<X> extends DeclaredParent<X> {}

  /**
   * The generic form of a class matches the generic form of its superclass through the superclass
   * that the class declares: {@code Child<X>}, which extends {@code DeclaredParent<String>}, binds
   * the type parameter of {@code DeclaredParent} to {@code String}.
   */
  @Test
  public void genericClassInstantiatesGenericSuperclassTest() {
    GenericClassType parent = GenericClassType.forClass(DeclaredParent.class);
    TypeVariable p = parent.getTypeParameters().get(0);
    Substitution stringSubstitution =
        GenericClassType.forClass(StringChildOfDeclaredParent.class)
            .getInstantiatingSubstitution(parent);
    assertNotNull(stringSubstitution);
    assertEquals(JavaTypes.STRING_TYPE, stringSubstitution.get(p));

    GenericClassType sameChild = GenericClassType.forClass(SameChildOfDeclaredParent.class);
    Substitution sameSubstitution = sameChild.getInstantiatingSubstitution(parent);
    assertNotNull(sameSubstitution);
    assertEquals(sameChild.getTypeParameters().get(0), sameSubstitution.get(p));
  }

  /**
   * A generic class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("unused")
  private static class MatchBox<T> {}

  /** A class whose superclass is the raw type {@link MatchBox}. */
  @SuppressWarnings({"rawtypes", "unused"})
  private static class RawMatchBox extends MatchBox {}

  /** A class whose superclass is a parameterized type of {@link MatchBox}. */
  @SuppressWarnings("unused")
  private static class StringMatchBox extends MatchBox<String> {}

  /**
   * A raw supertype does not instantiate the generic class; a parameterized one does. The raw
   * supertype and the generic class have the same enclosing type, so the raw supertype is an
   * instantiation of the generic class by {@link ClassOrInterfaceType#isInstantiationOf}, but it is
   * not an {@link InstantiatedType}.
   */
  @Test
  public void testMatchingSupertypeOfRawSubclass() {
    GenericClassType box = (GenericClassType) ClassOrInterfaceType.forClass(MatchBox.class);
    assertNull(ClassOrInterfaceType.forClass(RawMatchBox.class).getMatchingSupertype(box));
    InstantiatedType stringBox =
        ClassOrInterfaceType.forClass(StringMatchBox.class).getMatchingSupertype(box);
    assertEquals(box.instantiate(JavaTypes.STRING_TYPE), stringBox);
  }

  /**
   * A generic class with generic member classes, one of which extends the other.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings({"unused", "ClassCanBeStatic"})
  private static class MemberOwner<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    class MemberBase<U> {}

    /**
     * A generic member class that extends another.
     *
     * @param <V> the type parameter
     */
    class MemberChild<V> extends MemberBase<V> {}

    /** A member class that passes the enclosing type's type parameter to its superclass. */
    class OwnerParameterChild extends MemberBase<T> {}
  }

  /** Methods whose return types are used in the tests. */
  @SuppressWarnings("unused")
  private abstract static class MemberOwnerHolder {
    abstract MemberOwner<? extends Number>.MemberChild<String> wildcardOwnerChild();

    abstract MemberOwner<Integer>.MemberChild<String> integerOwnerChild();

    abstract MemberOwner<? extends Number>.OwnerParameterChild wildcardOwnerParameterChild();

    abstract MemberOwner<Integer>.OwnerParameterChild integerOwnerParameterChild();
  }

  /**
   * Returns the return type of the given method of {@link MemberOwnerHolder}.
   *
   * @param methodName the name of a method of {@link MemberOwnerHolder}
   * @return the return type of the method
   * @throws NoSuchMethodException if there is no such method
   */
  private static ReferenceType memberOwnerHolderReturnType(String methodName)
      throws NoSuchMethodException {
    return ReferenceType.forType(
        MemberOwnerHolder.class.getDeclaredMethod(methodName).getGenericReturnType());
  }

  /**
   * The substitution that instantiates an inherited generic member class takes the bindings of the
   * enclosing type's type parameters and of the member class's own type parameters from the same
   * supertype, so a wildcard in the enclosing type is captured once.
   */
  @Test
  public void testInstantiatingSubstitutionForInheritedMemberClass() throws NoSuchMethodException {
    GenericClassType base =
        (GenericClassType) ClassOrInterfaceType.forClass(MemberOwner.MemberBase.class);
    TypeVariable t = TypeVariable.forType(MemberOwner.class.getTypeParameters()[0]);
    TypeVariable u = TypeVariable.forType(MemberOwner.MemberBase.class.getTypeParameters()[0]);

    Substitution wildcardOwner =
        memberOwnerHolderReturnType("wildcardOwnerChild").getInstantiatingSubstitution(base);
    assertNotNull(wildcardOwner);
    assertTrue(wildcardOwner.get(t) instanceof CaptureTypeVariable);
    assertEquals(JavaTypes.STRING_TYPE, wildcardOwner.get(u));

    Substitution integerOwner =
        memberOwnerHolderReturnType("integerOwnerChild").getInstantiatingSubstitution(base);
    assertNotNull(integerOwner);
    assertEquals(ReferenceType.forClass(Integer.class), integerOwner.get(t));
    assertEquals(JavaTypes.STRING_TYPE, integerOwner.get(u));

    // The superclass MemberBase<T> binds both T and U to the capture of the enclosing type's
    // wildcard.
    Substitution wildcardOwnerParameter =
        memberOwnerHolderReturnType("wildcardOwnerParameterChild")
            .getInstantiatingSubstitution(base);
    assertNotNull(wildcardOwnerParameter);
    assertTrue(wildcardOwnerParameter.get(t) instanceof CaptureTypeVariable);
    assertSame(wildcardOwnerParameter.get(t), wildcardOwnerParameter.get(u));

    Substitution integerOwnerParameter =
        memberOwnerHolderReturnType("integerOwnerParameterChild")
            .getInstantiatingSubstitution(base);
    assertNotNull(integerOwnerParameter);
    assertEquals(ReferenceType.forClass(Integer.class), integerOwnerParameter.get(t));
    assertEquals(ReferenceType.forClass(Integer.class), integerOwnerParameter.get(u));
  }

  /**
   * A generic class with two type parameters and a non-generic member class.
   *
   * @param <A> the first type parameter
   * @param <B> the second type parameter
   */
  @SuppressWarnings("ClassCanBeStatic")
  static class TwoParameterOuter<A, B> {
    /** A member class whose superclass mentions only the first type parameter. */
    @SuppressWarnings("serial")
    class ListInner extends ArrayList<A> {}
  }

  /** A field whose type is {@code TwoParameterOuter<String, ?>.ListInner}. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  TwoParameterOuter<String, ?>.ListInner wildcardOwnerField;

  /**
   * A wildcard type argument of the enclosing type does not prevent the other type arguments from
   * being substituted into the superclass.
   */
  @Test
  public void superclassOfMemberClassWithWildcardInOwner() throws NoSuchFieldException {
    ClassOrInterfaceType type =
        ClassOrInterfaceType.forType(
            ClassOrInterfaceTypeTest.class.getDeclaredField("wildcardOwnerField").getGenericType());
    assertEquals(
        GenericClassType.forClass(ArrayList.class).instantiate(JavaTypes.STRING_TYPE),
        type.getSuperclass());
  }

  /** The enclosing types of member classes must match for instantiation and for subtyping. */
  @Test
  public void memberClassWithOtherEnclosingTypeIsNotInstantiationOrSubtype() {
    GenericClassType innerType =
        (GenericClassType) ClassOrInterfaceType.forClass(GenericOuter.GenericInner.class);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    ReferenceType longType = JavaTypes.LONG_TYPE.toBoxedPrimitive();
    // GenericOuter<String>.GenericInner<Integer>
    InstantiatedType stringInteger = innerType.instantiate(JavaTypes.STRING_TYPE, integerType);
    InstantiatedType otherStringInteger = innerType.instantiate(JavaTypes.STRING_TYPE, integerType);
    // GenericOuter<Long>.GenericInner<Integer>
    InstantiatedType longInteger = innerType.instantiate(longType, integerType);
    assertTrue(stringInteger.isInstantiationOf(otherStringInteger));
    assertFalse(longInteger.isInstantiationOf(stringInteger));
    assertTrue(stringInteger.isSubtypeOfOrEqualTo(otherStringInteger));
    assertFalse(longInteger.isSubtypeOfOrEqualTo(stringInteger));
    assertFalse(stringInteger.isSubtypeOfOrEqualTo(longInteger));
  }

  /**
   * A generic class with a generic member class that has a generic member class.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("ClassCanBeStatic")
  static class ThreeLevelOuter<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    class Middle<U> {
      /**
       * A generic member class of a generic member class.
       *
       * @param <V> the type parameter
       */
      class Inner<V> {}

      /**
       * Another generic member class of a generic member class.
       *
       * @param <V> the type parameter
       */
      class Leaf<V> {}
    }
  }

  @Test
  public void instantiatingSubstitutionChecksOwnerOfGenericEnclosingType() {
    GenericClassType innerType =
        (GenericClassType) ClassOrInterfaceType.forClass(ThreeLevelOuter.Middle.Inner.class);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    ReferenceType longType = JavaTypes.LONG_TYPE.toBoxedPrimitive();
    ReferenceType booleanType = JavaTypes.BOOLEAN_TYPE.toBoxedPrimitive();
    TypeVariable x = GenericClassType.forClass(List.class).getTypeParameters().get(0);
    // ThreeLevelOuter<String>.Middle<Integer>.Inner<Long>
    InstantiatedType stringIntegerLong =
        innerType.instantiate(JavaTypes.STRING_TYPE, integerType, longType);
    // ThreeLevelOuter<Boolean>.Middle<Integer>.Inner<X>.  The enclosing types differ only in the
    // type argument of the outermost type.
    InstantiatedType booleanIntegerX = innerType.instantiate(booleanType, integerType, x);
    assertNull(stringIntegerLong.getInstantiatingSubstitution(booleanIntegerX));
    // ThreeLevelOuter<String>.Middle<Integer>.Inner<X>
    InstantiatedType stringIntegerX = innerType.instantiate(JavaTypes.STRING_TYPE, integerType, x);
    Substitution substitution = stringIntegerLong.getInstantiatingSubstitution(stringIntegerX);
    assertNotNull(substitution);
    assertEquals(longType, substitution.get(x));
  }

  /** A class with a member class whose superclass is a member class of a parameterized type. */
  static class OtherOuter {
    /** A member class whose superclass is {@code GenericOuter<String>.GenericInner<Integer>}. */
    @SuppressWarnings("ClassCanBeStatic")
    class Derived extends GenericOuter<String>.GenericInner<Integer> {
      /**
       * Creates a Derived.
       *
       * @param outer the enclosing instance of the superclass
       */
      Derived(GenericOuter<String> outer) {
        outer.super();
      }
    }
  }

  @Test
  public void instantiatingSubstitutionOfMemberSubclass() {
    ClassOrInterfaceType derived = ClassOrInterfaceType.forClass(OtherOuter.Derived.class);
    GenericClassType innerType =
        (GenericClassType) ClassOrInterfaceType.forClass(GenericOuter.GenericInner.class);
    TypeVariable x = GenericClassType.forClass(List.class).getTypeParameters().get(0);
    // GenericOuter<String>.GenericInner<X>.  The enclosing type of Derived, OtherOuter, is not
    // compared with GenericOuter<String>.
    InstantiatedType stringX = innerType.instantiate(JavaTypes.STRING_TYPE, x);
    Substitution substitution = derived.getInstantiatingSubstitution(stringX);
    assertNotNull(substitution);
    assertEquals(JavaTypes.INT_TYPE.toBoxedPrimitive(), substitution.get(x));
  }

  @Test
  public void supertypesOfMemberOfParameterizedType() {
    GenericClassType outerType = (GenericClassType) ClassOrInterfaceType.forClass(Outer.class);
    ClassOrInterfaceType listInnerOfString =
        ClassOrInterfaceType.forClass(Outer.ListInner.class)
            .substitute(new Substitution(outerType.getTypeParameters(), JavaTypes.STRING_TYPE));
    // The supertypes of Outer<String>.ListInner are ArrayList<String> and Supplier<String>.
    assertEquals(
        GenericClassType.forClass(ArrayList.class).instantiate(JavaTypes.STRING_TYPE),
        listInnerOfString.getSuperclass());
    assertEquals(
        Collections.singletonList(
            GenericClassType.forClass(Supplier.class).instantiate(JavaTypes.STRING_TYPE)),
        listInnerOfString.getInterfaces());
  }

  /** Fields whose types are member classes of member classes of parameterized types. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class NestedMemberFields {
    /** A member class of a member class of {@code Outer<String>}. */
    Outer<String>.Middle.Innermost stringInnermost;

    /** A member class of a member class of {@code Outer<Integer>}. */
    Outer<Integer>.Middle.Innermost integerInnermost;
  }

  @Test
  public void testTwoNonGenericMemberLevels() throws NoSuchFieldException {
    ClassOrInterfaceType stringInnermost =
        ClassOrInterfaceType.forType(
            NestedMemberFields.class.getDeclaredField("stringInnermost").getGenericType());
    ClassOrInterfaceType integerInnermost =
        ClassOrInterfaceType.forType(
            NestedMemberFields.class.getDeclaredField("integerInnermost").getGenericType());
    // The type argument String of the outermost type is preserved.
    assertFalse(stringInnermost.isGenericForm());
    assertFalse(stringInnermost.isGeneric());
    assertTrue(stringInnermost.isParameterized());
    assertEquals(
        JavaTypes.STRING_TYPE,
        ((ReferenceArgument) stringInnermost.enclosingType.enclosingType.getTypeArguments().get(0))
            .getReferenceType());
    assertFalse(stringInnermost.equals(integerInnermost));
    // The generic form is still the generic form.
    ClassOrInterfaceType genericInnermost =
        ClassOrInterfaceType.forClass(Outer.Middle.Innermost.class);
    assertTrue(genericInnermost.isGenericForm());
  }

  /**
   * A generic class.
   *
   * @param <V> the type parameter
   */
  static class Holder<V> {}

  /** Fields whose types are member classes of parameterized types with wildcard arguments. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class WildcardOwnerFields {
    /** A member class of {@code Outer<? extends Integer>}. */
    Outer<? extends Integer>.Inner integerInner;

    /** A member class of {@code Outer<? extends Number>}. */
    Outer<? extends Number>.Inner numberInner;
  }

  @Test
  public void subtypeOfMemberOfWildcardOwner() throws NoSuchFieldException {
    ClassOrInterfaceType integerInner =
        ClassOrInterfaceType.forType(
            WildcardOwnerFields.class.getDeclaredField("integerInner").getGenericType());
    ClassOrInterfaceType numberInner =
        ClassOrInterfaceType.forType(
            WildcardOwnerFields.class.getDeclaredField("numberInner").getGenericType());
    assertTrue(Subtyping.isSubtypeOrEqual(integerInner, numberInner));
    assertFalse(Subtyping.isSubtypeOrEqual(numberInner, integerInner));
  }

  /**
   * A generic class with a generic member class whose supertypes mention the type parameters of
   * both classes.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("ClassCanBeStatic")
  static class SupertypeOuter<T> {
    /**
     * A generic member class whose supertypes mention {@code T}.
     *
     * @param <U> the type parameter
     */
    @SuppressWarnings("serial")
    abstract class Middle<U> extends HashMap<T, U> implements Comparable<Map<U, T>> {}
  }

  /** A field whose type is a generic member class of a parameterized type. */
  @SuppressWarnings("UnusedVariable") // the field is read reflectively
  SupertypeOuter<String>.Middle<Integer> supertypeMiddleField;

  /** The supertypes of a generic member class of a parameterized type use the owner's arguments. */
  @Test
  public void supertypesOfGenericMemberOfParameterizedType() throws NoSuchFieldException {
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    ClassOrInterfaceType middle =
        ClassOrInterfaceType.forType(
            ClassOrInterfaceTypeTest.class
                .getDeclaredField("supertypeMiddleField")
                .getGenericType());
    assertEquals(
        GenericClassType.forClass(HashMap.class).instantiate(JavaTypes.STRING_TYPE, integerType),
        middle.getSuperclass());
    InstantiatedType mapOfIntegerString =
        GenericClassType.forClass(Map.class).instantiate(integerType, JavaTypes.STRING_TYPE);
    assertEquals(
        Collections.singletonList(
            GenericClassType.forClass(Comparable.class).instantiate(mapOfIntegerString)),
        middle.getInterfaces());

    // The same type, built by substitution rather than by reflection.
    TypeVariable t = TypeVariable.forType(SupertypeOuter.class.getTypeParameters()[0]);
    TypeVariable u = TypeVariable.forType(SupertypeOuter.Middle.class.getTypeParameters()[0]);
    ClassOrInterfaceType substituted =
        ClassOrInterfaceType.forClass(SupertypeOuter.Middle.class)
            .substitute(
                new Substitution(
                    Arrays.asList(t, u),
                    Arrays.<ReferenceType>asList(JavaTypes.STRING_TYPE, integerType)));
    assertEquals(middle.getSuperclass(), substituted.getSuperclass());
    assertEquals(middle.getInterfaces(), substituted.getInterfaces());
  }

  @Test
  public void instantiatingSubstitutionComparesWholeEnclosingChain() {
    ClassOrInterfaceType leaf = ClassOrInterfaceType.forClass(ThreeLevelOuter.Middle.Leaf.class);
    // The type parameters of the enclosing classes, outermost first, followed by that of Leaf.
    // The type parameters of the cached GenericClassType for Middle would not do:  they include
    // those of ThreeLevelOuter, if another test has set the enclosing type of that cached object.
    List<TypeVariable> parameters = leaf.getTypeParameters();
    TypeVariable t = parameters.get(0);
    TypeVariable u = parameters.get(1);
    TypeVariable v = parameters.get(2);
    ReferenceType integerType = JavaTypes.INT_TYPE.toBoxedPrimitive();
    ReferenceType longType = JavaTypes.LONG_TYPE.toBoxedPrimitive();
    ReferenceType numberType = ClassOrInterfaceType.forClass(Number.class);
    // ThreeLevelOuter<String>.Middle<Integer>.Leaf<Long>
    ClassOrInterfaceType stringLeaf =
        leaf.substitute(
            new Substitution(
                Arrays.asList(t, u, v),
                Arrays.<ReferenceType>asList(JavaTypes.STRING_TYPE, integerType, longType)));
    // ThreeLevelOuter<Number>.Middle<Integer>.Leaf<V>
    ClassOrInterfaceType numberGoal =
        leaf.substitute(
            new Substitution(
                Arrays.asList(t, u), Arrays.<ReferenceType>asList(numberType, integerType)));
    assertNull(stringLeaf.getInstantiatingSubstitution(numberGoal));
    // ThreeLevelOuter<String>.Middle<Integer>.Leaf<V>
    ClassOrInterfaceType stringGoal =
        leaf.substitute(
            new Substitution(
                Arrays.asList(t, u),
                Arrays.<ReferenceType>asList(JavaTypes.STRING_TYPE, integerType)));
    Substitution substitution = stringLeaf.getInstantiatingSubstitution(stringGoal);
    assertNotNull(substitution);
    assertEquals(longType, substitution.get(v));
  }

  /**
   * A generic class.
   *
   * @param <T> the type parameter
   */
  static class RawParent<T> {}

  /** A class whose superclass is a raw type. */
  @SuppressWarnings("rawtypes")
  static class RawChild extends RawParent {}

  /** A class whose superclass is a parameterized type. */
  static class StringChild extends RawParent<String> {}

  /** A raw superclass does not match the generic class, and does not cause an exception. */
  @Test
  public void rawSuperclassDoesNotMatchTest() {
    GenericClassType parent = (GenericClassType) ClassOrInterfaceType.forClass(RawParent.class);
    assertNull(ClassOrInterfaceType.forClass(RawChild.class).getMatchingSupertype(parent));
    InstantiatedType supertype =
        ClassOrInterfaceType.forClass(StringChild.class).getMatchingSupertype(parent);
    assertNotNull(supertype);
    assertEquals(parent.instantiate(JavaTypes.STRING_TYPE), supertype);
  }

  /** A class with a generic member class. */
  @SuppressWarnings("ClassCanBeStatic")
  static class ArrayOwner {
    /**
     * A generic member class.
     *
     * @param <X> the type parameter
     */
    class Base<X> {}
  }

  /**
   * A class whose superclass is a member class whose type argument is an array of this class's type
   * parameter.
   *
   * @param <U> the type parameter
   */
  static class ArrayOwnerChild<U> extends ArrayOwner.Base<U[]> {
    /**
     * Creates an ArrayOwnerChild.
     *
     * @param owner the enclosing instance of the superclass
     */
    ArrayOwnerChild(ArrayOwner owner) {
      owner.super();
    }
  }

  /** Fields whose types are used in the tests. */
  @SuppressWarnings("unused")
  static class ArrayChildHolder {
    /** A field whose type has a wildcard type argument. */
    ArrayOwnerChild<?> wildcardChild;

    /** A field whose type has no wildcard type argument. */
    ArrayOwnerChild<String> stringChild;
  }

  /**
   * The search for the supertype of a type with a wildcard argument whose class is that of a member
   * class goal type captures the wildcard, rather than creating an array of a wildcard.
   */
  @Test
  public void memberSupertypeOfWildcardTypeTest() throws NoSuchFieldException {
    ClassOrInterfaceType base = ClassOrInterfaceType.forClass(ArrayOwner.Base.class);
    TypeVariable x = base.getTypeParameters().get(0);

    ClassOrInterfaceType stringChild =
        ClassOrInterfaceType.forType(
            ArrayChildHolder.class.getDeclaredField("stringChild").getGenericType());
    Substitution stringSubstitution = stringChild.getInstantiatingSubstitution(base);
    assertNotNull(stringSubstitution);
    assertEquals(ArrayType.ofComponentType(JavaTypes.STRING_TYPE), stringSubstitution.get(x));

    ClassOrInterfaceType wildcardChild =
        ClassOrInterfaceType.forType(
            ArrayChildHolder.class.getDeclaredField("wildcardChild").getGenericType());
    Substitution wildcardSubstitution = wildcardChild.getInstantiatingSubstitution(base);
    assertNotNull(wildcardSubstitution);
    ReferenceType xType = wildcardSubstitution.get(x);
    assertTrue(xType.isArray());
    assertTrue(((ArrayType) xType).getComponentType() instanceof CaptureTypeVariable);
  }

  /**
   * A generic class with a generic class nested in a non-generic member class.
   *
   * @param <A> the first type parameter
   * @param <B> the second type parameter
   */
  @SuppressWarnings("ClassCanBeStatic")
  static class PairOuter<A, B> {
    /** A non-generic member class. */
    class Middle {
      /**
       * A generic member class.
       *
       * @param <U> the type parameter
       */
      class Inner<U> {}
    }
  }

  /**
   * Fields whose types are nested in a non-generic member class.
   *
   * @param <X> a type parameter
   * @param <Y> a type parameter
   */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  private static class PairOuterFields<X, Y> {
    /** A field whose outermost type arguments differ. */
    PairOuter<X, Y>.Middle.Inner<X> different;

    /** A field whose outermost type arguments are the same type variable. */
    PairOuter<X, X>.Middle.Inner<Y> same;

    /** A field whose type is an instantiation of the type of {@link #different}. */
    PairOuter<X, X>.Middle.Inner<X> consistent;
  }

  /**
   * {@code PairOuter<X, Y>.Middle.Inner<X>} is not an instantiation of {@code PairOuter<X,
   * X>.Middle.Inner<Y>}, because the outermost type arguments would instantiate {@code X} as both
   * {@code X} and {@code Y}. Nor is the reverse true: the outermost type arguments would
   * instantiate {@code X} as {@code X}, but the member type argument would instantiate it as {@code
   * Y}. {@code PairOuter<X, X>.Middle.Inner<X>} is an instantiation of {@code PairOuter<X,
   * Y>.Middle.Inner<X>}, by {@code [Y := X]}.
   */
  @Test
  public void inconsistentOutermostTypeArgumentsTest() throws NoSuchFieldException {
    ClassOrInterfaceType different =
        ClassOrInterfaceType.forType(
            PairOuterFields.class.getDeclaredField("different").getGenericType());
    ClassOrInterfaceType same =
        ClassOrInterfaceType.forType(
            PairOuterFields.class.getDeclaredField("same").getGenericType());
    assertFalse(different.isInstantiationOf(same));
    assertFalse(same.isInstantiationOf(different));
    ClassOrInterfaceType consistent =
        ClassOrInterfaceType.forType(
            PairOuterFields.class.getDeclaredField("consistent").getGenericType());
    assertTrue(consistent.isInstantiationOf(different));
  }

  /**
   * A generic class whose superclass is a member class of a parameterized type.
   *
   * @param <U> the type parameter
   */
  static class IntegerInnerSubclass<U> extends Outer<Integer>.Inner {
    /**
     * Creates an IntegerInnerSubclass.
     *
     * @param outer the enclosing instance of the superclass
     */
    IntegerInnerSubclass(Outer<Integer> outer) {
      outer.super();
    }
  }

  /** Declares methods and fields whose types are used in tests of member class supertypes. */
  @SuppressWarnings("UnusedVariable") // the fields are read reflectively
  static class MemberSupertypeHolder {
    /**
     * A method whose parameter type is a member class of a generic type.
     *
     * @param <X> the type argument of the enclosing type
     * @param inner an inner object
     */
    static <X> void ofX(Outer<X>.Inner inner) {}

    /** An {@code IntegerInnerSubclass<String>}. */
    IntegerInnerSubclass<String> integerInnerSubclass;

    /** An {@code Outer<? extends Number>.Inner}. */
    Outer<? extends Number>.Inner extendsNumberInner;

    /** An {@code Outer<? extends CharSequence>.Inner}. */
    Outer<? extends CharSequence>.Inner extendsCharSequenceInner;

    /** An {@code Outer<?>.StringInner}. */
    Outer<?>.StringInner wildcardStringInner;

    /** An {@code Outer<Integer>.StringInner}. */
    Outer<Integer>.StringInner integerStringInner;

    /** An {@code Outer<?>.SameArgumentInner}. */
    Outer<?>.SameArgumentInner wildcardSameArgumentInner;
  }

  /**
   * Returns the type of the given field of {@link MemberSupertypeHolder}.
   *
   * @param name a field's name
   * @return the type of the field
   */
  private static ClassOrInterfaceType memberSupertypeFieldType(String name)
      throws NoSuchFieldException {
    return ClassOrInterfaceType.forType(
        MemberSupertypeHolder.class.getDeclaredField(name).getGenericType());
  }

  /**
   * A class that is not a member class, but whose superclass is a member class, is matched against
   * a member class goal through its superclass.
   */
  @Test
  public void nonMemberSubclassOfMemberClassSubstitutionTest() throws NoSuchMethodException {
    ClassOrInterfaceType goal =
        ClassOrInterfaceType.forType(
            MemberSupertypeHolder.class.getDeclaredMethod("ofX", Outer.Inner.class)
                .getGenericParameterTypes()[0]);
    List<TypeVariable> goalParameters = goal.getTypeParameters();
    assertEquals(1, goalParameters.size());
    Substitution substitution =
        ClassOrInterfaceType.forClass(StringInnerSubclassOfInner.class)
            .getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(goalParameters.get(0)));
    // An unrelated class does not instantiate the goal.
    assertNull(JavaTypes.STRING_TYPE.getInstantiatingSubstitution(goal));
  }

  /**
   * A subtype of a member class that declares no type parameters is compared with it by containment
   * of the type arguments of the enclosing types.
   */
  @Test
  public void subtypeOfMemberClassWithWildcardOwnerTest() throws NoSuchFieldException {
    ClassOrInterfaceType source = memberSupertypeFieldType("integerInnerSubclass");
    assertTrue(source.isSubtypeOfOrEqualTo(memberSupertypeFieldType("extendsNumberInner")));
    assertFalse(source.isSubtypeOfOrEqualTo(memberSupertypeFieldType("extendsCharSequenceInner")));
  }

  /**
   * Matching a member class whose enclosing type has a wildcard argument uses one capture of the
   * wildcard, so that the substitutions for the enclosing type and for the member class agree.
   */
  @Test
  public void memberClassWithWildcardOwnerSubstitutionTest() throws NoSuchFieldException {
    GenericClassType genericInnerType =
        (GenericClassType) ClassOrInterfaceType.forClass(Outer.GenericInner.class);
    List<TypeVariable> genericInnerParameters = genericInnerType.getTypeParameters();

    Substitution wildcardSubstitution =
        memberSupertypeFieldType("wildcardStringInner")
            .getInstantiatingSubstitution(genericInnerType);
    assertNotNull(wildcardSubstitution);
    ReferenceType enclosingArgument = wildcardSubstitution.get(genericInnerParameters.get(0));
    assertTrue(enclosingArgument instanceof CaptureTypeVariable);
    assertEquals(JavaTypes.STRING_TYPE, wildcardSubstitution.get(genericInnerParameters.get(1)));

    Substitution integerSubstitution =
        memberSupertypeFieldType("integerStringInner")
            .getInstantiatingSubstitution(genericInnerType);
    assertNotNull(integerSubstitution);
    assertEquals(
        JavaTypes.INT_TYPE.toBoxedPrimitive(),
        integerSubstitution.get(genericInnerParameters.get(0)));
    assertEquals(JavaTypes.STRING_TYPE, integerSubstitution.get(genericInnerParameters.get(1)));

    // For Outer<?>.SameArgumentInner, whose superclass is Outer<T>.GenericInner<T>, the enclosing
    // type and the member class bind their type parameters to the same capture variable.  The
    // binding of the member class above, String, could not detect two separate captures.
    Substitution sameArgumentSubstitution =
        memberSupertypeFieldType("wildcardSameArgumentInner")
            .getInstantiatingSubstitution(genericInnerType);
    assertNotNull(sameArgumentSubstitution);
    ReferenceType sameEnclosingArgument =
        sameArgumentSubstitution.get(genericInnerParameters.get(0));
    assertTrue(sameEnclosingArgument instanceof CaptureTypeVariable);
    assertSame(sameEnclosingArgument, sameArgumentSubstitution.get(genericInnerParameters.get(1)));
  }

  /**
   * An interface.
   *
   * @param <X> the type parameter
   */
  interface SelfReferringInterface<X> {}

  /** A class whose supertype makes a subtype query depend on itself. */
  static class SelfReferringClass
      implements SelfReferringInterface<SelfReferringInterface<? super SelfReferringClass>> {}

  /**
   * A subtype query that depends on itself terminates. The comparison of type arguments only refers
   * back to itself, so it does not establish the subtype relationship (JLS section 4.5.1).
   */
  @Test
  public void cyclicSubtypeQueryTerminatesTest() {
    ClassOrInterfaceType type = ClassOrInterfaceType.forClass(SelfReferringClass.class);
    InstantiatedType iface = (InstantiatedType) type.getInterfaces().get(0);
    // SelfReferringInterface<? super SelfReferringClass>
    ReferenceType target = ((ReferenceArgument) iface.getTypeArguments().get(0)).getReferenceType();
    assertFalse(Subtyping.isSubtypeOrEqual(type, target));
    // The class is a subtype of the interface type that it declares.
    assertTrue(Subtyping.isSubtypeOrEqual(type, iface));
  }

  /**
   * A generic class with a member class that declares no type parameters.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("ClassCanBeStatic")
  static class PlainOuter<T> {
    /** A member class that declares no type parameters. */
    class Plain {}
  }

  /**
   * A generic class whose superclass is a member class of a parameterized type.
   *
   * @param <X> the type parameter
   */
  static class PlainOuterChild<X> extends PlainOuter<String>.Plain {
    /**
     * Creates a {@code PlainOuterChild}.
     *
     * @param outer the enclosing instance of the superclass
     */
    PlainOuterChild(PlainOuter<String> outer) {
      outer.super();
    }
  }

  /** Methods whose return types are used in the tests. */
  @SuppressWarnings("unused")
  private abstract static class PlainOuterHolder {
    abstract PlainOuter<? extends CharSequence>.Plain charSequencePlain();

    abstract PlainOuter<? extends Number>.Plain numberPlain();
  }

  /**
   * A generic class type, such as {@code PlainOuterChild<X>}, is a subtype of a member class of a
   * wildcard-parameterized type exactly when its InstantiatedType form is: its declared superclass
   * {@code PlainOuter<String>.Plain} is a subtype of {@code PlainOuter<? extends
   * CharSequence>.Plain} but not of {@code PlainOuter<? extends Number>.Plain}.
   */
  @Test
  public void testGenericClassSubtypeOfMemberOfWildcardType() throws NoSuchMethodException {
    ReferenceType charSequencePlain =
        ReferenceType.forType(
            PlainOuterHolder.class.getDeclaredMethod("charSequencePlain").getGenericReturnType());
    ReferenceType numberPlain =
        ReferenceType.forType(
            PlainOuterHolder.class.getDeclaredMethod("numberPlain").getGenericReturnType());
    GenericClassType child =
        (GenericClassType) ClassOrInterfaceType.forClass(PlainOuterChild.class);
    InstantiatedType instantiatedChild = child.toInstantiatedType();

    assertTrue(child.isSubtypeOfOrEqualTo(charSequencePlain));
    assertTrue(instantiatedChild.isSubtypeOfOrEqualTo(charSequencePlain));
    assertFalse(child.isSubtypeOfOrEqualTo(numberPlain));
    assertFalse(instantiatedChild.isSubtypeOfOrEqualTo(numberPlain));
  }

  /**
   * Tests that a member class with no type parameters of its own is a subtype of the same member
   * class of an enclosing type whose type arguments contain those of its enclosing type.
   */
  @Test
  public void memberOfContainingEnclosingTypeSubtypeTest() throws NoSuchMethodException {
    ClassOrInterfaceType integerInner = wildcardHolderReturnType("integerInner");
    ClassOrInterfaceType numberWildcardInner = wildcardHolderReturnType("numberWildcardInner");
    ClassOrInterfaceType stringInner = wildcardHolderReturnType("stringInner");

    // Outer<Integer>.Inner is a subtype of Outer<? extends Number>.Inner.
    assertTrue(integerInner.isSubtypeOfOrEqualTo(numberWildcardInner));
    // Outer<String>.Inner is not, and the fixed owners Integer and String are unrelated.
    assertFalse(stringInner.isSubtypeOfOrEqualTo(numberWildcardInner));
    assertFalse(integerInner.isSubtypeOfOrEqualTo(stringInner));
    assertFalse(stringInner.isSubtypeOfOrEqualTo(integerInner));
    // Outer<? extends Number>.Inner is not a subtype of Outer<Integer>.Inner.
    assertFalse(numberWildcardInner.isSubtypeOfOrEqualTo(integerInner));
  }

  /**
   * A non-generic class is a subtype of an interface type whose type arguments contain those of its
   * superinterface, as {@code StringList} is a subtype of {@code Collection<? extends
   * CharSequence>} because {@code Collection<String>} is.
   */
  @Test
  public void nonGenericClassInterfaceContainmentTest() throws NoSuchMethodException {
    ClassOrInterfaceType target = wildcardHolderReturnType("collectionOfExtendsCharSequence");
    ClassOrInterfaceType stringList = ClassOrInterfaceType.forClass(StringList.class);
    ClassOrInterfaceType integerList = ClassOrInterfaceType.forClass(IntegerList.class);
    assertTrue(stringList.isSubtypeOfOrEqualTo(target));
    assertFalse(integerList.isSubtypeOfOrEqualTo(target));
    // The superclass gives the same answer.
    assertTrue(stringList.getSuperclass().isSubtypeOfOrEqualTo(target));
    assertFalse(integerList.getSuperclass().isSubtypeOfOrEqualTo(target));
  }

  /**
   * A generic interface whose method returns a type whose type argument is a wildcard bounded by
   * the type parameter of the interface.
   *
   * @param <E> the type parameter
   */
  interface Tag<E> {
    /**
     * Returns a tag.
     *
     * @return a tag
     */
    Tag<? extends E> target();
  }

  /**
   * A generic class that implements an instantiation of {@link Tag} that does not use its type
   * parameter.
   *
   * @param <X> the type parameter
   */
  abstract static class FixedTag<X> implements Tag<String> {}

  /**
   * A generic subclass of {@link FixedTag}.
   *
   * @param <Y> the type parameter
   */
  abstract static class FixedTagSub<Y> extends FixedTag<Y> {}

  /**
   * The generic form of a class is a subtype of an interface type according to the type arguments
   * of the superinterface that the class declares: {@code FixedTag<X>} implements {@code
   * Tag<String>}, which is not a subtype of {@code Tag<? extends E>} for the type parameter {@code
   * E} of {@code Tag}.
   */
  @Test
  public void genericFormInterfaceContainmentTest() throws NoSuchMethodException {
    ClassOrInterfaceType target =
        ClassOrInterfaceType.forType(Tag.class.getDeclaredMethod("target").getGenericReturnType());
    ClassOrInterfaceType fixedTag = ClassOrInterfaceType.forClass(FixedTag.class);
    ClassOrInterfaceType fixedTagSub = ClassOrInterfaceType.forClass(FixedTagSub.class);
    assertFalse(fixedTag.isSubtypeOfOrEqualTo(target));
    assertFalse(fixedTagSub.isSubtypeOfOrEqualTo(target));
    // Tag<String> is a subtype of the generic form Tag<E>, as a parameterized type is a subtype of
    // the generic form of its class.
    ClassOrInterfaceType tagGenericForm = ClassOrInterfaceType.forClass(Tag.class);
    assertTrue(fixedTag.isSubtypeOfOrEqualTo(tagGenericForm));
    assertTrue(fixedTagSub.isSubtypeOfOrEqualTo(tagGenericForm));
  }

  /**
   * A generic class whose second type parameter is bounded by its first, and whose superclass fixes
   * the first type argument.
   *
   * @param <X> the first type parameter
   * @param <Y> the second type parameter
   */
  @SuppressWarnings("unused") // the field is read reflectively
  static class BoundDependentChild<X, Y extends X> extends Pair<String, Y> {
    /** A field whose type is {@code Pair<X, Y>}. */
    Pair<X, Y> view;
  }

  /**
   * As {@link BoundDependentChild}, but the bound of the second type parameter does not depend on
   * the first.
   *
   * @param <X> the first type parameter
   * @param <Y> the second type parameter
   */
  @SuppressWarnings("unused") // the field is read reflectively
  static class BoundIndependentChild<X, Y extends Number> extends Pair<String, Y> {
    /** A field whose type is {@code Pair<X, Y>}. */
    Pair<X, Y> view;
  }

  /**
   * The superclass {@code Pair<String, Y>} of {@code BoundDependentChild<X, Y extends X>} does not
   * instantiate {@code Pair<X, Y>}: the substitution {@code [X := String]} would change the bound
   * of the goal's {@code Y} to {@code String}. For {@code BoundIndependentChild<X, Y extends
   * Number>}, whose {@code Y} is unchanged by the substitution, it does.
   */
  @Test
  public void substitutionMayNotChangeBoundOfMatchedVariableTest() throws NoSuchFieldException {
    ClassOrInterfaceType dependent = ClassOrInterfaceType.forClass(BoundDependentChild.class);
    ReferenceType dependentGoal =
        ReferenceType.forType(BoundDependentChild.class.getDeclaredField("view").getGenericType());
    assertNull(dependent.getInstantiatingSubstitution(dependentGoal));

    ClassOrInterfaceType independent = ClassOrInterfaceType.forClass(BoundIndependentChild.class);
    ReferenceType independentGoal =
        ReferenceType.forType(
            BoundIndependentChild.class.getDeclaredField("view").getGenericType());
    Substitution substitution = independent.getInstantiatingSubstitution(independentGoal);
    assertNotNull(substitution);
    TypeVariable x = TypeVariable.forType(BoundIndependentChild.class.getTypeParameters()[0]);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(x));
  }

  /** A class that {@link MissingArgLoader} does not load. */
  static class MissingArg {}

  /**
   * A class loader that defines its own copy of {@link ClassOrInterfaceTypeTest} and of each class
   * nested in it, except {@link MissingArg}, which it does not load. In a class that this loader
   * defines, a generic signature that names {@link MissingArg} names a class that is absent at run
   * time, so reading the signature throws {@link TypeNotPresentException}.
   *
   * <p>{@link ClassOrInterfaceTypeTest} must not mention a class that is nested in a
   * package-private class of another file. The parent of this loader defines such a class, so the
   * copy of {@link ClassOrInterfaceTypeTest} is in a different run-time package and cannot access
   * the package-private class. On JDK 8 and JDK 11, {@link Class#getEnclosingClass} then throws
   * {@link IllegalAccessError} for a class that this loader defines.
   */
  static class MissingArgLoader extends ClassLoader {
    /** Creates a MissingArgLoader. */
    MissingArgLoader() {
      super(ClassOrInterfaceTypeTest.class.getClassLoader());
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
      if (name.equals(MissingArg.class.getName())) {
        throw new ClassNotFoundException(name);
      }
      String testClassName = ClassOrInterfaceTypeTest.class.getName();
      if (!name.equals(testClassName) && !name.startsWith(testClassName + "$")) {
        return super.loadClass(name, resolve);
      }
      synchronized (getClassLoadingLock(name)) {
        Class<?> result = findLoadedClass(name);
        if (result == null) {
          byte[] bytes = classBytes(name);
          result = defineClass(name, bytes, 0, bytes.length);
        }
        return result;
      }
    }

    /**
     * Returns the contents of the class file of the class named {@code name}, which the parent of
     * this loader can load.
     *
     * @param name the binary name of a class
     * @return the contents of the class file of the class
     * @throws ClassNotFoundException if the parent of this loader has no class file for the class
     */
    private byte[] classBytes(String name) throws ClassNotFoundException {
      String resource = name.replace('.', '/') + ".class";
      try (InputStream in = getParent().getResourceAsStream(resource)) {
        if (in == null) {
          throw new ClassNotFoundException(name);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = in.read(buffer)) != -1) {
          out.write(buffer, 0, count);
        }
        return out.toByteArray();
      } catch (IOException e) {
        throw new ClassNotFoundException(name, e);
      }
    }
  }

  /**
   * A generic class whose superclass, {@link Plain}, is not generic.
   *
   * @param <P> the type parameter
   */
  static class PlainParent<P> extends Plain {}

  /**
   * A generic class whose superclass has the type argument {@link MissingArg}.
   *
   * @param <X> the type parameter
   */
  static class MissingArgChild<X> extends PlainParent<MissingArg> {}

  /**
   * A generic class whose type parameter has the bound {@link MissingArg}.
   *
   * @param <X> the type parameter
   */
  static class MissingBoundChild<X extends MissingArg> extends PlainParent<String> {}

  /** A class with a field whose type is {@code MissingBoundChild<?>}. */
  @SuppressWarnings("unused") // only the type of the field is of interest
  static class MissingBoundHolder {
    /** A field whose type is {@code MissingBoundChild<?>}. */
    MissingBoundChild<?> wildcardChild;
  }

  /**
   * A generic class whose type parameter has the bound {@link MissingArg}, and whose superclass is
   * a member class, which declares no type parameters, of a parameterized type.
   *
   * @param <X> the type parameter
   */
  abstract static class MissingBoundInnerChild<X extends MissingArg> extends Outer<String>.Inner {
    /**
     * Creates a MissingBoundInnerChild.
     *
     * @param outer the enclosing instance of the superclass
     */
    MissingBoundInnerChild(Outer<String> outer) {
      outer.super();
    }

    /**
     * Returns a member class of a type with a wildcard argument. Its return type is read by
     * reflection.
     *
     * @return an inner class of some instantiation of {@link Outer}
     */
    abstract Outer<?>.Inner wildcardInner();
  }

  /**
   * Returns the type of the copy, which {@link MissingArgLoader} defines, of the class nested in
   * {@link ClassOrInterfaceTypeTest} whose simple name is {@code simpleName}.
   *
   * @param loader a MissingArgLoader
   * @param simpleName the simple name of a class nested in {@link ClassOrInterfaceTypeTest}
   * @return the type of the copy of the class that {@code loader} defines
   * @throws ClassNotFoundException if {@link ClassOrInterfaceTypeTest} has no such nested class
   */
  private static ClassOrInterfaceType missingArgLoaderType(
      MissingArgLoader loader, String simpleName) throws ClassNotFoundException {
    return ClassOrInterfaceType.forClass(
        loader.loadClass(ClassOrInterfaceTypeTest.class.getName() + "$" + simpleName));
  }

  /**
   * A subclass check does not read the superclass signature of a class that is not a subclass of
   * the goal, nor of a class that is a subclass of a goal class that has only one type or of the
   * generic declaration of a goal class. Reading the superclass signature of {@link
   * MissingArgChild} throws {@link TypeNotPresentException}.
   */
  @Test
  public void subclassOfWithMissingSuperclassArgumentTest() throws ClassNotFoundException {
    MissingArgLoader loader = new MissingArgLoader();
    ClassOrInterfaceType child = missingArgLoaderType(loader, "MissingArgChild");
    assertThrows(
        TypeNotPresentException.class, () -> child.getRuntimeClass().getGenericSuperclass());
    assertFalse(child.isSubtypeOfOrEqualTo(ClassOrInterfaceType.forClass(Number.class)));
    assertTrue(child.isSubtypeOfOrEqualTo(missingArgLoaderType(loader, "Plain")));
    // The generic declaration of PlainParent matches the erased superclass of MissingArgChild.
    assertTrue(child.isSubtypeOfOrEqualTo(missingArgLoaderType(loader, "PlainParent")));
  }

  /**
   * A subclass check of a generic class against its declared superclass does not resolve the bounds
   * of the type parameters of the class. Resolving the bound of the type parameter of {@link
   * MissingBoundChild} throws {@link TypeNotPresentException}.
   */
  @Test
  public void subclassOfWithMissingParameterBoundTest() throws ClassNotFoundException {
    MissingArgLoader loader = new MissingArgLoader();
    ClassOrInterfaceType child = missingArgLoaderType(loader, "MissingBoundChild");
    assertThrows(
        TypeNotPresentException.class,
        () -> child.getRuntimeClass().getTypeParameters()[0].getBounds());
    ClassOrInterfaceType stringParent =
        ClassOrInterfaceType.forType(child.getRuntimeClass().getGenericSuperclass());
    assertTrue(child.isSubtypeOfOrEqualTo(stringParent));
    // Nor does the check whether the generic class is within the bound of its declared superclass.
    assertTrue(new EagerReferenceBound(stringParent).isUpperBound(child, Substitution.EMPTY));
  }

  /** A class that implements {@code Supplier<String>}. */
  abstract static class StringSupplierBase implements Supplier<String> {}

  /**
   * A class whose superclass implements {@code Supplier<String>}, and which implements an unrelated
   * interface whose type argument is {@link MissingArg}.
   */
  abstract static class MissingInterfaceArgChild extends StringSupplierBase
      implements Consumer<MissingArg> {}

  /**
   * A check of a class against an interface that its superclass implements does not read the
   * generic signatures of the unrelated interfaces of the class. Reading the interfaces of {@link
   * MissingInterfaceArgChild} throws {@link TypeNotPresentException}.
   */
  @Test
  public void subtypeWithMissingUnrelatedInterfaceArgumentTest() throws ClassNotFoundException {
    MissingArgLoader loader = new MissingArgLoader();
    ClassOrInterfaceType child = missingArgLoaderType(loader, "MissingInterfaceArgChild");
    assertThrows(
        TypeNotPresentException.class, () -> child.getRuntimeClass().getGenericInterfaces());
    GenericClassType supplier = GenericClassType.forClass(Supplier.class);
    assertTrue(child.isSubtypeOfOrEqualTo(supplier.instantiate(JavaTypes.STRING_TYPE)));
    assertFalse(child.isSubtypeOfOrEqualTo(supplier.instantiate(JavaTypes.OBJECT_TYPE)));
  }

  /**
   * A class whose superclass implements {@code Supplier<String>}, and which implements {@code
   * Supplier<String>} directly as well as an unrelated interface whose type argument is {@link
   * MissingArg}.
   */
  abstract static class MissingInterfaceArgSupplierChild extends StringSupplierBase
      implements Supplier<String>, Consumer<MissingArg> {}

  /**
   * When a direct interface leads to the goal interface but reading the generic interfaces of
   * {@link MissingInterfaceArgSupplierChild} throws {@link TypeNotPresentException}, the check
   * finds the goal interface through the superclass.
   */
  @Test
  public void subtypeWithMissingInterfaceArgumentAndDirectGoalTest() throws ClassNotFoundException {
    MissingArgLoader loader = new MissingArgLoader();
    ClassOrInterfaceType child = missingArgLoaderType(loader, "MissingInterfaceArgSupplierChild");
    assertThrows(
        TypeNotPresentException.class, () -> child.getRuntimeClass().getGenericInterfaces());
    GenericClassType supplier = GenericClassType.forClass(Supplier.class);
    assertTrue(child.isSubtypeOfOrEqualTo(supplier.instantiate(JavaTypes.STRING_TYPE)));
  }

  /**
   * An interface that extends {@code Supplier<String>} and an interface whose type argument is
   * {@link MissingArg}.
   */
  interface MissingArgSupplier extends Supplier<String>, Consumer<MissingArg> {}

  /**
   * A class whose superclass implements {@code Supplier<String>}, and which implements an interface
   * that extends {@code Supplier<String>} and whose generic interfaces name {@link MissingArg}.
   */
  abstract static class MissingSuperinterfaceArgChild extends StringSupplierBase
      implements MissingArgSupplier {}

  /**
   * When a direct interface leads to the goal interface but reading the generic interfaces of that
   * direct interface throws {@link TypeNotPresentException}, the check finds the goal interface
   * through the superclass.
   */
  @Test
  public void subtypeWithMissingSuperinterfaceArgumentTest() throws ClassNotFoundException {
    MissingArgLoader loader = new MissingArgLoader();
    ClassOrInterfaceType child = missingArgLoaderType(loader, "MissingSuperinterfaceArgChild");
    ClassOrInterfaceType broken = missingArgLoaderType(loader, "MissingArgSupplier");
    assertThrows(
        TypeNotPresentException.class, () -> broken.getRuntimeClass().getGenericInterfaces());
    GenericClassType supplier = GenericClassType.forClass(Supplier.class);
    assertTrue(child.isSubtypeOfOrEqualTo(supplier.instantiate(JavaTypes.STRING_TYPE)));
    assertFalse(child.isSubtypeOfOrEqualTo(supplier.instantiate(JavaTypes.OBJECT_TYPE)));
  }

  /**
   * A check of {@code MissingBoundChild<?>} against {@code Object} does not resolve the bound of
   * the type parameter of {@link MissingBoundChild}, as capture conversion would.
   */
  @Test
  public void wildcardTypeWithMissingParameterBoundIsSubtypeOfObjectTest()
      throws ClassNotFoundException, NoSuchFieldException {
    MissingArgLoader loader = new MissingArgLoader();
    Class<?> holder = missingArgLoaderType(loader, "MissingBoundHolder").getRuntimeClass();
    ReferenceType wildcardChild =
        ReferenceType.forType(holder.getDeclaredField("wildcardChild").getGenericType());
    assertTrue(wildcardChild.isSubtypeOfOrEqualTo(JavaTypes.OBJECT_TYPE));
  }

  /**
   * A check of {@code MissingBoundChild<?>} against its non-generic superclass {@link Plain} does
   * not resolve the bound of the type parameter of {@link MissingBoundChild}, as capture conversion
   * would.
   */
  @Test
  public void wildcardTypeWithMissingParameterBoundIsSubtypeOfPlainTest()
      throws ClassNotFoundException, NoSuchFieldException {
    MissingArgLoader loader = new MissingArgLoader();
    Class<?> holder = missingArgLoaderType(loader, "MissingBoundHolder").getRuntimeClass();
    ReferenceType wildcardChild =
        ReferenceType.forType(holder.getDeclaredField("wildcardChild").getGenericType());
    assertTrue(wildcardChild.isSubtypeOfOrEqualTo(missingArgLoaderType(loader, "Plain")));
    assertFalse(wildcardChild.isSubtypeOfOrEqualTo(ClassOrInterfaceType.forClass(Number.class)));
  }

  /**
   * The check whether the generic form of {@link MissingBoundChild} is within the bound {@code
   * Object}, or within the bound {@link Plain}, does not resolve the bound of its type parameter.
   */
  @Test
  public void genericClassWithMissingParameterBoundHasTrivialUpperBoundTest()
      throws ClassNotFoundException {
    MissingArgLoader loader = new MissingArgLoader();
    ClassOrInterfaceType child = missingArgLoaderType(loader, "MissingBoundChild");
    EagerReferenceBound bound = new EagerReferenceBound(child);
    assertTrue(bound.hasUpperBound(JavaTypes.OBJECT_TYPE, Substitution.EMPTY));
    assertTrue(bound.hasUpperBound(missingArgLoaderType(loader, "Plain"), Substitution.EMPTY));
  }

  /**
   * A check of the generic form of {@link MissingBoundChild} against a bound of the same class
   * needs the bound of its type parameter, which cannot be read. The check fails rather than
   * throwing {@link TypeNotPresentException}.
   */
  @Test
  public void genericClassWithMissingParameterBoundSameClassBoundTest()
      throws ClassNotFoundException {
    MissingArgLoader loader = new MissingArgLoader();
    GenericClassType child = (GenericClassType) missingArgLoaderType(loader, "MissingBoundChild");
    // MissingBoundChild<String>, which has no wildcard to capture.
    InstantiatedType childOfString =
        new InstantiatedType(
            child, Collections.singletonList(TypeArgument.forType(JavaTypes.STRING_TYPE)));
    EagerReferenceBound bound = new EagerReferenceBound(childOfString);
    assertFalse(bound.isUpperBound(child, Substitution.EMPTY));
  }

  /** A class that implements an interface whose type argument is {@link MissingArg}. */
  abstract static class MissingInterfaceArgBridge implements Consumer<MissingArg> {}

  /**
   * A generic class with a superclass that implements an interface whose type argument is {@link
   * MissingArg}.
   *
   * @param <T> the type parameter
   */
  abstract static class MissingArgBridgeChild<T> extends MissingInterfaceArgBridge {}

  /**
   * A class with a raw superclass, which implements an interface whose type argument is {@link
   * MissingArg}.
   */
  @SuppressWarnings("rawtypes")
  abstract static class MissingInterfaceArgRawChild extends PlainParent
      implements Consumer<MissingArg> {}

  /**
   * A search for a raw supertype finds it even if the declaration of another supertype names a
   * missing class.
   */
  @Test
  public void rawSupertypeWithMissingInterfaceArgumentTest() throws ClassNotFoundException {
    MissingArgLoader loader = new MissingArgLoader();
    ClassOrInterfaceType child = missingArgLoaderType(loader, "MissingArgBridgeChild");
    ClassOrInterfaceType rawChild = child.getRawtype();
    assertThrows(TypeNotPresentException.class, () -> rawChild.getSupertypesInclusive());
    assertTrue(rawChild.hasRawSupertype(child.getRuntimeClass()));

    ClassOrInterfaceType rawParentChild =
        missingArgLoaderType(loader, "MissingInterfaceArgRawChild");
    assertThrows(TypeNotPresentException.class, () -> rawParentChild.getSupertypesInclusive());
    Class<?> parent = missingArgLoaderType(loader, "PlainParent").getRuntimeClass();
    assertTrue(rawParentChild.hasRawSupertype(parent));

    // The declaration of the only supertype that leads to Consumer cannot be read.
    ClassOrInterfaceType bridge = missingArgLoaderType(loader, "MissingInterfaceArgBridge");
    assertFalse(bridge.hasRawSupertype(Consumer.class));
  }

  /**
   * A generic class whose supertypes are raw types.
   *
   * @param <T> the type parameter
   */
  @SuppressWarnings("rawtypes")
  abstract static class GenericChildOfRaw<T> extends PlainParent implements Supplier {}

  /**
   * A generic class whose supertypes are parameterized types.
   *
   * @param <T> the type parameter
   */
  abstract static class GenericChildOfParameterized<T> extends PlainParent<String>
      implements Supplier<T> {}

  /** A search for a raw supertype of a generic class uses the supertypes that it declares. */
  @Test
  public void rawSupertypeOfGenericClassTest() {
    ClassOrInterfaceType childOfRaw = ClassOrInterfaceType.forClass(GenericChildOfRaw.class);
    assertTrue(childOfRaw.hasRawSupertype(PlainParent.class));
    assertTrue(childOfRaw.hasRawSupertype(Supplier.class));

    ClassOrInterfaceType childOfParameterized =
        ClassOrInterfaceType.forClass(GenericChildOfParameterized.class);
    assertFalse(childOfParameterized.hasRawSupertype(PlainParent.class));
    assertFalse(childOfParameterized.hasRawSupertype(Supplier.class));
  }

  /**
   * A generic class whose first type parameter has the bound {@link MissingArg}.
   *
   * @param <X> the first type parameter
   * @param <U> the second type parameter
   */
  static class MissingBoundPair<X extends MissingArg, U> {}

  /**
   * A generic class whose type parameter has the bound {@link MissingArg}, with a generic inner
   * class.
   *
   * @param <T> the type parameter
   */
  static class MissingBoundOuter<T extends MissingArg> {
    /**
     * A generic inner class.
     *
     * @param <Z> the type parameter
     */
    @SuppressWarnings("ClassCanBeStatic") // a member of a parameterized type
    class Inner<Z> {}
  }

  /** A class whose members have types that mention classes with a missing parameter bound. */
  @SuppressWarnings({
    "unused", // read reflectively
    "UnusedMethod", // read reflectively
    "UnusedVariable", // read reflectively
    "PMD.UnusedFormalParameter" // only the signature is used
  })
  static class MissingBoundPairHolder {
    /** A field whose type is {@code MissingBoundPair<?, String>}. */
    MissingBoundPair<?, String> stringPair;

    /** A field whose type is {@code MissingBoundPair<?, ?>}. */
    MissingBoundPair<?, ?> wildcardPair;

    /** A field whose type is {@code MissingBoundOuter<?>.Inner<String>}. */
    MissingBoundOuter<?>.Inner<String> wildcardOwnerInner;

    /**
     * A method whose parameter type is a member class of a type with a wildcard argument.
     *
     * @param <Z> the type parameter
     * @param inner an argument
     */
    <Z> void takeInner(MissingBoundOuter<?>.Inner<Z> inner) {}
  }

  /**
   * Direct containment of the type arguments decides that {@code MissingBoundPair<?, String>} is a
   * subtype of {@code MissingBoundPair<?, ?>}, without capture conversion, which would resolve the
   * missing bound of the first type parameter.
   */
  @Test
  public void wildcardTypeWithMissingParameterBoundIsContainedTest()
      throws ClassNotFoundException, NoSuchFieldException {
    MissingArgLoader loader = new MissingArgLoader();
    Class<?> holder = missingArgLoaderType(loader, "MissingBoundPairHolder").getRuntimeClass();
    ReferenceType stringPair =
        ReferenceType.forType(holder.getDeclaredField("stringPair").getGenericType());
    ReferenceType wildcardPair =
        ReferenceType.forType(holder.getDeclaredField("wildcardPair").getGenericType());
    assertTrue(stringPair.isSubtypeOfOrEqualTo(wildcardPair));
  }

  /**
   * {@code MissingBoundOuter<?>.Inner<String>} instantiates {@code MissingBoundOuter<?>.Inner<Z>},
   * by matching the wildcard owners directly, without capture conversion, which would resolve the
   * missing bound of the type parameter of {@link MissingBoundOuter}.
   */
  @Test
  public void wildcardOwnerWithMissingParameterBoundInstantiatesTest()
      throws ClassNotFoundException, NoSuchFieldException, NoSuchMethodException {
    MissingArgLoader loader = new MissingArgLoader();
    Class<?> holder = missingArgLoaderType(loader, "MissingBoundPairHolder").getRuntimeClass();
    ReferenceType inner =
        ReferenceType.forType(holder.getDeclaredField("wildcardOwnerInner").getGenericType());
    Class<?> innerClass = missingArgLoaderType(loader, "MissingBoundOuter$Inner").getRuntimeClass();
    java.lang.reflect.Method takeInner = holder.getDeclaredMethod("takeInner", innerClass);
    ReferenceType goal = ReferenceType.forType(takeInner.getGenericParameterTypes()[0]);
    TypeVariable z = TypeVariable.forType(takeInner.getTypeParameters()[0]);
    Substitution substitution = inner.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(z));
  }

  /**
   * A generic class whose first type parameter has the bound {@link MissingArg}, with an inner
   * class that declares no type parameters.
   *
   * @param <A> the first type parameter
   * @param <B> the second type parameter
   */
  static class MissingBoundOwner<A extends MissingArg, B> {
    /** An inner class that declares no type parameters. */
    @SuppressWarnings("ClassCanBeStatic") // a member of a parameterized type
    class Plain {}
  }

  /** A class whose members have types that are member classes of {@link MissingBoundOwner}. */
  @SuppressWarnings({
    "unused", // read reflectively
    "UnusedMethod", // read reflectively
    "UnusedVariable", // read reflectively
    "PMD.UnusedFormalParameter" // only the signature is used
  })
  static class MissingBoundOwnerHolder {
    /** A field whose type is {@code MissingBoundOwner<?, String>.Plain}. */
    MissingBoundOwner<?, String>.Plain stringOwnerPlain;

    /**
     * A method whose parameter type is a member class of a type with a wildcard argument.
     *
     * @param <X> the type parameter
     * @param plain an argument
     */
    <X> void takePlain(MissingBoundOwner<?, X>.Plain plain) {}
  }

  /**
   * {@code MissingBoundOwner<?, String>.Plain} instantiates {@code MissingBoundOwner<?, X>.Plain},
   * a member class that declares no type parameters, by matching the wildcard owners directly,
   * without capture conversion, which would resolve the missing bound of the first type parameter
   * of {@link MissingBoundOwner}.
   */
  @Test
  public void wildcardOwnerOfPlainMemberWithMissingParameterBoundInstantiatesTest()
      throws ClassNotFoundException, NoSuchFieldException, NoSuchMethodException {
    MissingArgLoader loader = new MissingArgLoader();
    Class<?> holder = missingArgLoaderType(loader, "MissingBoundOwnerHolder").getRuntimeClass();
    ReferenceType plain =
        ReferenceType.forType(holder.getDeclaredField("stringOwnerPlain").getGenericType());
    Class<?> plainClass = missingArgLoaderType(loader, "MissingBoundOwner$Plain").getRuntimeClass();
    java.lang.reflect.Method takePlain = holder.getDeclaredMethod("takePlain", plainClass);
    ReferenceType goal = ReferenceType.forType(takePlain.getGenericParameterTypes()[0]);
    TypeVariable x = TypeVariable.forType(takePlain.getTypeParameters()[0]);
    Substitution substitution = plain.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(x));
  }

  /**
   * A generic class that implements {@link Runnable} and an interface whose type argument is {@link
   * MissingArg}.
   *
   * @param <X> the type parameter
   */
  static class MissingInterfaceArgJob<X> implements Runnable, Supplier<MissingArg> {
    @Override
    public void run() {}

    @Override
    public MissingArg get() {
      throw new UnsupportedOperationException();
    }
  }

  /**
   * The check for consistent bindings against a type, such as {@link Runnable}, that constrains no
   * type arguments does not read the generic interfaces of the possible subtype. Reading the
   * generic interfaces of {@link MissingInterfaceArgJob} throws {@link TypeNotPresentException}.
   */
  @Test
  public void consistentBindingsWithMissingInterfaceArgumentTest() throws ClassNotFoundException {
    MissingArgLoader loader = new MissingArgLoader();
    ClassOrInterfaceType job = missingArgLoaderType(loader, "MissingInterfaceArgJob");
    assertThrows(TypeNotPresentException.class, () -> job.getRuntimeClass().getGenericInterfaces());
    ClassOrInterfaceType runnable = ClassOrInterfaceType.forClass(Runnable.class);
    assertTrue(Subtyping.hasConsistentBindings(job, runnable, Substitution.EMPTY));
  }

  /** A class that implements an interface whose type argument is {@link MissingArg}. */
  static class MissingConsumerBridge implements Consumer<MissingArg> {
    @Override
    public void accept(MissingArg arg) {}
  }

  /**
   * A generic class that implements {@link Supplier} directly and extends a class whose interface
   * has the type argument {@link MissingArg}.
   *
   * @param <S> a type parameter
   * @param <X> the type of the supplied values
   */
  static class SupplierChild<S, X> extends MissingConsumerBridge implements Supplier<X> {
    @Override
    public X get() {
      throw new UnsupportedOperationException();
    }
  }

  /**
   * For the sibling type parameters {@code S} and {@code X} of {@link SupplierChild} and the
   * substitution {@code [S := Integer, X := X]}, {@code SupplierChild<S, X>} is a lower bound of
   * {@code Supplier<String>}, by choosing {@code String} for {@code X}. The check for consistent
   * bindings finds the direct interface {@code Supplier<X>} without reading the generic interfaces
   * of {@link MissingConsumerBridge}, which throws {@link TypeNotPresentException}.
   */
  @Test
  public void consistentBindingsWithMissingUnrelatedInterfaceTest() throws ClassNotFoundException {
    MissingArgLoader loader = new MissingArgLoader();
    assertThrows(
        TypeNotPresentException.class,
        () ->
            missingArgLoaderType(loader, "MissingConsumerBridge")
                .getRuntimeClass()
                .getGenericInterfaces());
    GenericClassType child = (GenericClassType) missingArgLoaderType(loader, "SupplierChild");
    List<TypeVariable> parameters = child.getTypeParameters();
    TypeVariable s = parameters.get(0);
    TypeVariable x = parameters.get(1);
    Substitution xIsUnknown =
        new Substitution(Arrays.asList(s, x), ReferenceType.forClass(Integer.class), x);
    EagerReferenceBound supplierOfString =
        new EagerReferenceBound(
            GenericClassType.forClass(Supplier.class).instantiate(JavaTypes.STRING_TYPE));
    assertTrue(
        supplierOfString.hasLowerBound(
            new EagerReferenceBound(child.instantiate(s, x)), xIsUnknown));
  }

  /**
   * As for {@link #subclassOfWithMissingParameterBoundTest}, but the declared superclass is a
   * member class, which declares no type parameters, of a parameterized type: {@code
   * Outer<String>.Inner}. The comparison of its enclosing type by containment, as with {@code
   * Outer<?>.Inner}, still holds.
   */
  @Test
  public void subclassOfMemberWithMissingParameterBoundTest()
      throws ClassNotFoundException, NoSuchMethodException {
    MissingArgLoader loader = new MissingArgLoader();
    ClassOrInterfaceType child = missingArgLoaderType(loader, "MissingBoundInnerChild");
    assertThrows(
        TypeNotPresentException.class,
        () -> child.getRuntimeClass().getTypeParameters()[0].getBounds());
    ClassOrInterfaceType stringInner =
        ClassOrInterfaceType.forType(child.getRuntimeClass().getGenericSuperclass());
    assertTrue(stringInner instanceof NonParameterizedType);
    assertTrue(stringInner.isParameterized());
    assertTrue(child.isSubtypeOfOrEqualTo(stringInner));
    ClassOrInterfaceType wildcardInner =
        ClassOrInterfaceType.forType(
            child.getRuntimeClass().getDeclaredMethod("wildcardInner").getGenericReturnType());
    assertTrue(child.isSubtypeOfOrEqualTo(wildcardInner));
  }
}
