package randoop.types;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import org.junit.Test;

/**
 * Tests {@link ClassOrInterfaceType#getInstantiatingSubstitution(ReferenceType)} for member classes
 * whose enclosing types have wildcard arguments or type variables.
 */
public class EnclosingTypeMatchingTest {

  /**
   * A generic class with a generic member class.
   *
   * @param <T> the type parameter
   */
  public static class Target<T> {
    /**
     * A generic member class.
     *
     * @param <U> the type parameter
     */
    public class Base<U> {}
  }

  /**
   * A generic class whose member classes extend member classes.
   *
   * @param <T> the type parameter
   */
  public static class Outer<T> {
    /** A member class whose superclass is a member class of another parameterized type. */
    public class Derived extends Target<String>.Base<T> {
      /**
       * Creates a Derived.
       *
       * @param target the enclosing instance of the superclass
       */
      public Derived(Target<String> target) {
        target.super();
      }
    }

    /** A member class that declares no type parameters. */
    public class Plain {}

    /** A member class that declares no type parameters, whose superclass is {@link Plain}. */
    public class PlainSub extends Plain {}

    /** A member class that declares no type parameters, whose superclass mentions {@code T}. */
    public class PairChild extends Pair<T, String> {}

    /**
     * A generic member class whose superclass mentions {@code T} and its own type parameter.
     *
     * @param <S> the type parameter
     */
    public class TripleChild<S> extends Triple<T, S, String> {}
  }

  /**
   * A generic class with two type parameters.
   *
   * @param <A> the first type parameter
   * @param <B> the second type parameter
   */
  public static class Pair<A, B> {}

  /**
   * A generic class with three type parameters.
   *
   * @param <A> the first type parameter
   * @param <B> the second type parameter
   * @param <C> the third type parameter
   */
  public static class Triple<A, B, C> {}

  /**
   * Fields whose types are used in the tests.
   *
   * @param <X> a type parameter
   */
  @SuppressWarnings("unused") // the fields are read reflectively
  public static class Fields<X> {
    /** A member class of a type with a wildcard argument. */
    Outer<?>.Derived wildcardDerived;

    /** A member class of a type with a wildcard argument. */
    Outer<?>.PlainSub wildcardPlainSub;

    /** A goal type whose own type argument is a wildcard. */
    Target<X>.Base<?> wildcardGoal;

    /** A member class of a type with a wildcard argument; its superclass mentions the wildcard. */
    Outer<?>.PairChild wildcardPairChild;

    /** A goal type whose first type argument is a wildcard. */
    Pair<?, X> wildcardPairGoal;

    /** A generic member class of a type with a wildcard argument, with a wildcard argument. */
    Outer<?>.TripleChild<?> wildcardTripleChild;

    /** A goal type whose first two type arguments are wildcards. */
    Triple<?, ?, X> wildcardTripleGoal;
  }

  /**
   * Returns the type of the given field of {@link Fields}.
   *
   * @param name the name of a field of {@link Fields}
   * @return the type of the field
   * @throws NoSuchFieldException if there is no such field
   */
  private static ClassOrInterfaceType fieldType(String name) throws NoSuchFieldException {
    return (ClassOrInterfaceType)
        Type.forType(Fields.class.getDeclaredField(name).getGenericType());
  }

  /**
   * The superclass of {@code Outer<?>.Derived} is {@code Target<String>.Base<?>}, which matches the
   * goal type {@code Target<X>.Base<?>} with {@code X := String}. The superclass of the capture
   * conversion, {@code Target<String>.Base<CAP>}, does not match it, because a capture variable is
   * not the wildcard.
   */
  @Test
  public void testWildcardMatchesUncapturedSupertype() throws NoSuchFieldException {
    ClassOrInterfaceType wildcardDerived = fieldType("wildcardDerived");
    ClassOrInterfaceType goal = fieldType("wildcardGoal");
    TypeVariable x = TypeVariable.forType(Fields.class.getTypeParameters()[0]);
    Substitution substitution = wildcardDerived.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(x));
  }

  /**
   * The superclass of {@code Outer<?>.PairChild} is {@code Pair<?, String>}, which matches the goal
   * type {@code Pair<?, X>} with {@code X := String}. The superclass of the capture conversion,
   * {@code Pair<CAP, String>}, does not match it, so the match retries with the uncaptured type,
   * whose enclosing type must not be captured again.
   */
  @Test
  public void testWildcardOwnerKeptInUncapturedSuperclass() throws NoSuchFieldException {
    ClassOrInterfaceType wildcardPairChild = fieldType("wildcardPairChild");
    ClassOrInterfaceType goal = fieldType("wildcardPairGoal");
    TypeVariable x = TypeVariable.forType(Fields.class.getTypeParameters()[0]);
    Substitution substitution = wildcardPairChild.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(x));
  }

  /**
   * As for {@link #testWildcardOwnerKeptInUncapturedSuperclass}, but for a generic member class
   * with a wildcard argument of its own: the superclass of {@code Outer<?>.TripleChild<?>} is
   * {@code Triple<?, ?, String>}, which matches {@code Triple<?, ?, X>} with {@code X := String}.
   */
  @Test
  public void testWildcardOwnerKeptInUncapturedSuperclassOfGenericMember()
      throws NoSuchFieldException {
    ClassOrInterfaceType wildcardTripleChild = fieldType("wildcardTripleChild");
    ClassOrInterfaceType goal = fieldType("wildcardTripleGoal");
    TypeVariable x = TypeVariable.forType(Fields.class.getTypeParameters()[0]);
    Substitution substitution = wildcardTripleChild.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(x));
  }

  /**
   * The superclass of the capture conversion of {@code Outer<?>.PlainSub} is {@code
   * Outer<CAP>.Plain}, which binds {@code T} to {@code CAP} in the generic form {@code
   * Outer<T>.Plain}.
   */
  @Test
  public void testNonGenericMemberSuperclassOfCapture() throws NoSuchFieldException {
    ClassOrInterfaceType wildcardPlainSub = fieldType("wildcardPlainSub");
    ClassOrInterfaceType goal = ClassOrInterfaceType.forClass(Outer.Plain.class);
    TypeVariable t = TypeVariable.forType(Outer.class.getTypeParameters()[0]);
    Substitution substitution = wildcardPlainSub.getInstantiatingSubstitution(goal);
    assertNotNull(substitution);
    assertTrue(String.valueOf(substitution), substitution.get(t) instanceof CaptureTypeVariable);
  }

  /**
   * A generic class with a generic member class, and methods whose return types are member classes
   * of instantiations of the class that mention its first type parameter.
   *
   * @param <A> a type parameter
   * @param <B> a type parameter
   */
  @SuppressWarnings("unused") // the members are read reflectively
  public abstract static class OwnerPair<A, B> {
    /**
     * A generic member class.
     *
     * @param <I> the type parameter
     */
    public class Inner<I> {}

    /** A field whose type is {@code OwnerPair<A, String>.Inner<Integer>}. */
    OwnerPair<A, String>.Inner<Integer> field;

    /**
     * Returns a type whose type argument is the first type argument of its enclosing type.
     *
     * @param <Y> a type parameter
     * @return a value of type {@code OwnerPair<A, Y>.Inner<A>}
     */
    abstract <Y> OwnerPair<A, Y>.Inner<A> fixedGoal();

    /**
     * Returns a type whose type arguments are type variables of this method.
     *
     * @param <Y> a type parameter
     * @param <Z> a type parameter
     * @return a value of type {@code OwnerPair<A, Y>.Inner<Z>}
     */
    abstract <Y, Z> OwnerPair<A, Y>.Inner<Z> freeGoal();
  }

  /**
   * Matching the enclosing types {@code OwnerPair<A, String>} and {@code OwnerPair<A, Y>} binds
   * {@code Y} but not {@code A}, which is matched with itself, so {@code A} may not be bound to
   * another type: {@code OwnerPair<A, String>.Inner<Integer>} does not instantiate {@code
   * OwnerPair<A, Y>.Inner<A>}, which would make the enclosing type {@code OwnerPair<Integer,
   * String>}. It instantiates {@code OwnerPair<A, Y>.Inner<Z>}.
   */
  @Test
  public void testOwnerArgumentMatchedWithItselfIsFixed()
      throws NoSuchFieldException, NoSuchMethodException {
    ClassOrInterfaceType type =
        (ClassOrInterfaceType)
            Type.forType(OwnerPair.class.getDeclaredField("field").getGenericType());
    Method fixedGoal = OwnerPair.class.getDeclaredMethod("fixedGoal");
    Method freeGoal = OwnerPair.class.getDeclaredMethod("freeGoal");
    assertNull(
        type.getInstantiatingSubstitution(
            (ReferenceType) Type.forType(fixedGoal.getGenericReturnType())));
    Substitution substitution =
        type.getInstantiatingSubstitution(
            (ReferenceType) Type.forType(freeGoal.getGenericReturnType()));
    assertNotNull(substitution);
    TypeVariable y = TypeVariable.forType(freeGoal.getTypeParameters()[0]);
    TypeVariable z = TypeVariable.forType(freeGoal.getTypeParameters()[1]);
    assertEquals(JavaTypes.STRING_TYPE, substitution.get(y));
    assertEquals(JavaTypes.INT_TYPE.toBoxedPrimitive(), substitution.get(z));
  }

  /**
   * A generic class with a generic member class, and a method whose return type is a member class
   * whose type argument is bounded by the type parameter of the class.
   *
   * @param <A> a type parameter
   */
  @SuppressWarnings("unused") // the members are read reflectively
  public abstract static class BoundedOwner<A> {
    /**
     * A generic member class.
     *
     * @param <I> the type parameter
     */
    public class Box<I> {}

    /** A field whose type is {@code BoundedOwner<A>.Box<String>}. */
    BoundedOwner<A>.Box<String> stringBox;

    /**
     * Returns a type whose type argument is bounded by the type argument of its enclosing type.
     *
     * @param <X> a type parameter
     * @return a value of type {@code BoundedOwner<A>.Box<X>}
     */
    abstract <X extends A> BoundedOwner<A>.Box<X> boundedGoal();
  }

  /** Fields whose types are member classes of instantiations of {@link BoundedOwner}. */
  @SuppressWarnings("unused") // the fields are read reflectively
  public static class BoundedOwnerFields {
    /** A field whose type is {@code BoundedOwner<CharSequence>.Box<String>}. */
    BoundedOwner<CharSequence>.Box<String> charSequenceBox;
  }

  /**
   * For {@code <X extends A>}, {@code BoundedOwner<A>.Box<String>} does not instantiate {@code
   * BoundedOwner<A>.Box<X>}: the enclosing type fixes {@code A}, and {@code String} is not known to
   * be a subtype of {@code A}. Both {@link InstantiatedType#isInstantiationOf(ReferenceType)} and
   * {@link InstantiatedType#getInstantiatingSubstitution(ReferenceType)} reject it. But {@code
   * BoundedOwner<CharSequence>.Box<String>} instantiates it, because matching the enclosing types
   * binds {@code A} to {@code CharSequence}.
   */
  @Test
  public void testFixedOwnerVariableInBoundOfArgument()
      throws NoSuchFieldException, NoSuchMethodException {
    ReferenceType stringBox =
        (ReferenceType)
            Type.forType(BoundedOwner.class.getDeclaredField("stringBox").getGenericType());
    ReferenceType goal =
        (ReferenceType)
            Type.forType(
                BoundedOwner.class.getDeclaredMethod("boundedGoal").getGenericReturnType());
    assertFalse(stringBox.isInstantiationOf(goal));
    assertNull(stringBox.getInstantiatingSubstitution(goal));

    ReferenceType charSequenceBox =
        (ReferenceType)
            Type.forType(
                BoundedOwnerFields.class.getDeclaredField("charSequenceBox").getGenericType());
    assertTrue(charSequenceBox.isInstantiationOf(goal));
  }
}
