package randoop.reflection;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.TreeSet;
import org.junit.Test;
import randoop.ExceptionalExecution;
import randoop.ExecutionOutcome;
import randoop.condition.RandoopSpecificationError;
import randoop.operation.TypedOperation;

/**
 * Tests that {@link OperationExtractor} creates an operation for each member that a class inherits
 * from a raw type. The types in the signature of such an operation are erased (JLS section 4.8).
 */
public class RawSupertypeTest {

  /**
   * A generic class.
   *
   * @param <T> the type of the value
   */
  public static class Base<T extends CharSequence> {
    /** An instance field whose type mentions the type parameter. */
    public T value;

    /** A static field, whose type is not erased in a raw type. */
    public static List<String> names = new ArrayList<>();

    /** Creates a Base. */
    protected Base() {}

    /**
     * Returns null.
     *
     * @return null
     */
    public T get() {
      return null;
    }

    /**
     * Does nothing.
     *
     * @param list a list
     * @param array an array
     */
    public void put(List<T> list, T[] array) {}

    /**
     * Returns the argument.
     *
     * @param <S> the type of the argument
     * @param s a value
     * @return the argument
     */
    public <S extends T> S same(S s) {
      return s;
    }

    /**
     * Returns the argument.
     *
     * @param <U> the type of the argument
     * @param u a value
     * @return the argument
     */
    public static <U> U id(U u) {
      return u;
    }
  }

  /** Extends a raw class. */
  @SuppressWarnings("rawtypes")
  public static class RawSub extends Base {
    /** Creates a RawSub. */
    public RawSub() {}
  }

  /** Extends a raw class indirectly. */
  public static class RawSubSub extends RawSub {
    /** Creates a RawSubSub. */
    public RawSubSub() {}
  }

  /**
   * A generic class that extends a raw class.
   *
   * @param <X> the type of the argument of {@code own}
   */
  @SuppressWarnings("rawtypes")
  public static class GenericRawSub<X> extends Base {
    /** Creates a GenericRawSub. */
    public GenericRawSub() {}

    /**
     * Does nothing.
     *
     * @param x a value
     */
    public void own(X x) {}
  }

  /** A class that a test cannot name. */
  static class Hidden {}

  /**
   * A generic class whose type parameter has an inaccessible bound.
   *
   * @param <H> the type of the value
   */
  public static class HiddenBound<H extends Hidden> {
    /** A field whose erased type is inaccessible. */
    public H value;

    /** Creates a HiddenBound. */
    protected HiddenBound() {}

    /**
     * Returns null.
     *
     * @return null
     */
    public H get() {
      return null;
    }

    /**
     * Returns 0.
     *
     * @return 0
     */
    public int size() {
      return 0;
    }
  }

  /** Extends a raw class. The erased types of some inherited members are inaccessible. */
  @SuppressWarnings("rawtypes")
  public static class RawHiddenBoundSub extends HiddenBound {
    /** Creates a RawHiddenBoundSub. */
    public RawHiddenBoundSub() {}
  }

  /**
   * A generic class whose methods have signatures that mention an inaccessible type.
   *
   * @param <T> a type parameter
   */
  public static class HiddenArgument<T> {
    /** Creates a HiddenArgument. */
    protected HiddenArgument() {}

    /**
     * Does nothing.
     *
     * @param items a list
     */
    public void addAll(List<Hidden> items) {}

    /**
     * Returns null.
     *
     * @return null
     */
    public List<Hidden> getAll() {
      return null;
    }

    /**
     * Does nothing. Its erased signature is inaccessible.
     *
     * @param item a value
     */
    public void add(Hidden item) {}

    /**
     * Does nothing. Its signature is not erased in a raw type.
     *
     * @param items a list
     */
    public static void addAllStatic(List<Hidden> items) {}
  }

  /** Extends a raw class. The erased types of some inherited methods are accessible. */
  @SuppressWarnings("rawtypes")
  public static class RawHiddenArgumentSub extends HiddenArgument {
    /** Creates a RawHiddenArgumentSub. */
    public RawHiddenArgumentSub() {}
  }

  /** Extends a parameterized type, so the types of inherited methods are not erased. */
  public static class StringHiddenArgumentSub extends HiddenArgument<String> {
    /** Creates a StringHiddenArgumentSub. */
    public StringHiddenArgumentSub() {}
  }

  /**
   * A generic class that a test cannot name.
   *
   * @param <T> the type of the value
   */
  static class HiddenBase<T extends CharSequence> {
    /** A field whose type is the type parameter. */
    public T value;

    /**
     * Returns the argument.
     *
     * @param <U> the type of the argument
     * @param u a value
     * @return the argument
     */
    public static <U> U id(U u) {
      return u;
    }
  }

  /** Extends the raw type of an inaccessible class. */
  @SuppressWarnings("rawtypes")
  public static class RawHiddenBaseSub extends HiddenBase {
    /** Creates a RawHiddenBaseSub. */
    public RawHiddenBaseSub() {}
  }

  /** Extends a parameterized type, not a raw type. */
  public static class StringSub extends Base<String> {
    /** Creates a StringSub. */
    public StringSub() {}
  }

  /**
   * A generic class with a member class.
   *
   * @param <T> the output type of a method of the member class
   */
  public static class Outer<T> {
    /** A member class that declares no type parameter. */
    public class Inner {
      /**
       * Returns null.
       *
       * @return null
       */
      public T get() {
        return null;
      }
    }
  }

  /** Extends a member class of a raw class. */
  @SuppressWarnings("rawtypes")
  public static class RawInnerSub extends Outer.Inner {
    /**
     * Creates a RawInnerSub.
     *
     * @param outer the enclosing instance
     */
    public RawInnerSub(Outer outer) {
      outer.super();
    }
  }

  /** Inherits a default method from a raw interface. */
  @SuppressWarnings("rawtypes")
  public static class RawIterator implements Iterator {
    /** Creates a RawIterator. */
    public RawIterator() {}

    @Override
    public boolean hasNext() {
      return false;
    }

    @Override
    public Object next() {
      return null;
    }
  }

  /** An enum that implements a raw interface, with a constant that implements its method. */
  @SuppressWarnings("rawtypes")
  public enum RawEnum implements Comparator {
    /** The constant. */
    ONLY {
      @Override
      public int compare(Object o1, Object o2) {
        return 0;
      }
    }
  }

  /**
   * Asserts that the operations of {@code c}, other than those that it inherits from {@code
   * Object}, are {@code expected}.
   *
   * @param c a class
   * @param expected the operations, in the form "name : (input types) -> output type"; each name
   *     omits the prefix "randoop.reflection.RawSupertypeTest$"
   */
  private static void assertOperations(Class<?> c, String... expected)
      throws RandoopSpecificationError {
    TreeSet<String> actual = new TreeSet<>();
    for (TypedOperation operation : OperationExtractor.operations(c)) {
      String name = operation.getName();
      if (name.startsWith("java.lang.Object.")) {
        continue;
      }
      actual.add(
          (name + " : " + operation.getInputTypes() + " -> " + operation.getOutputType())
              .replace(RawSupertypeTest.class.getName() + "$", ""));
    }
    assertEquals(
        String.join(System.lineSeparator(), new TreeSet<>(Arrays.asList(expected))),
        String.join(System.lineSeparator(), actual));
  }

  /**
   * Returns the operations for the members that {@code receiver} inherits from raw {@code Base}.
   *
   * @param receiver the name of a type that extends raw {@code Base}
   * @param others other operations
   * @return the operations for the members of raw {@code Base}, followed by {@code others}
   */
  private static String[] rawBaseMembers(String receiver, String... others) {
    List<String> result =
        new ArrayList<>(
            Arrays.asList(
                "Base.<get>(value) : (R) -> java.lang.CharSequence",
                "Base.<set>(value) : (R, java.lang.CharSequence) -> void",
                "Base.<get>(names) : () -> java.util.List<java.lang.String>",
                "Base.<set>(names) : (java.util.List<java.lang.String>) -> void",
                "Base.get : (R) -> java.lang.CharSequence",
                "Base.put : (R, java.util.List, java.lang.CharSequence[]) -> void",
                "Base.same : (R, java.lang.CharSequence) -> java.lang.CharSequence",
                "Base.id : (U) -> U"));
    result.replaceAll(s -> s.replace("(R", "(" + receiver));
    result.addAll(Arrays.asList(others));
    return result.toArray(new String[0]);
  }

  @Test
  public void rawSuperclass() throws RandoopSpecificationError {
    assertOperations(RawSub.class, rawBaseMembers("RawSub", "RawSub.<init> : () -> RawSub"));
  }

  @Test
  public void indirectRawSuperclass() throws RandoopSpecificationError {
    assertOperations(
        RawSubSub.class, rawBaseMembers("RawSubSub", "RawSubSub.<init> : () -> RawSubSub"));
  }

  @Test
  public void rawSuperclassOfGenericClass() throws RandoopSpecificationError {
    assertOperations(
        GenericRawSub.class,
        rawBaseMembers(
            "GenericRawSub<X>",
            "GenericRawSub<X>.<init> : () -> GenericRawSub<X>",
            "GenericRawSub<X>.own : (GenericRawSub<X>, X) -> void"));
  }

  @Test
  public void rawEnclosingTypeOfSuperclass() throws RandoopSpecificationError {
    assertOperations(
        RawInnerSub.class,
        "RawInnerSub.<init> : (Outer) -> RawInnerSub",
        "Outer$Inner.get : (RawInnerSub) -> java.lang.Object");
  }

  @Test
  public void rawInterface() throws RandoopSpecificationError {
    assertOperations(
        RawIterator.class,
        "RawIterator.<init> : () -> RawIterator",
        "RawIterator.hasNext : (RawIterator) -> boolean",
        "RawIterator.next : (RawIterator) -> java.lang.Object",
        "java.util.Iterator.remove : (RawIterator) -> void",
        "java.util.Iterator.forEachRemaining : (RawIterator, java.util.function.Consumer) -> void");
  }

  @Test
  public void rawInterfaceOfEnum() throws RandoopSpecificationError {
    assertOperations(
        RawEnum.class,
        "RawEnum.ONLY : () -> RawEnum",
        "RawEnum.compare : (RawEnum, java.lang.Object, java.lang.Object) -> int");
  }

  /** A member that a class inherits from a parameterized type is instantiated, not erased. */
  @Test
  public void parameterizedSuperclass() throws RandoopSpecificationError {
    String receiver = "Base<java.lang.String>";
    assertOperations(
        StringSub.class,
        "StringSub.<init> : () -> StringSub",
        receiver + ".<get>(value) : (" + receiver + ") -> java.lang.String",
        receiver + ".<set>(value) : (" + receiver + ", java.lang.String) -> void",
        receiver + ".<get>(names) : () -> java.util.List<java.lang.String>",
        receiver + ".<set>(names) : (java.util.List<java.lang.String>) -> void",
        receiver + ".get : (" + receiver + ") -> java.lang.String",
        receiver
            + ".put : ("
            + receiver
            + ", java.util.List<java.lang.String>, java.lang.String[]) -> void",
        receiver
            + ".same : ("
            + receiver
            + ", S extends java.lang.String) -> S extends java.lang.String",
        receiver + ".id : (U) -> U");
  }

  /** Randoop does not use an inherited member if its erased type is inaccessible. */
  @Test
  public void inaccessibleErasedType() throws RandoopSpecificationError {
    assertOperations(
        RawHiddenBoundSub.class,
        "RawHiddenBoundSub.<init> : () -> RawHiddenBoundSub",
        "HiddenBound.size : (RawHiddenBoundSub) -> int");
  }

  /**
   * Randoop uses a method inherited from a raw type if erasure removes each inaccessible type from
   * its signature.
   */
  @Test
  public void inaccessibleTypeArgument() throws RandoopSpecificationError {
    assertOperations(
        RawHiddenArgumentSub.class,
        "RawHiddenArgumentSub.<init> : () -> RawHiddenArgumentSub",
        "HiddenArgument.addAll : (RawHiddenArgumentSub, java.util.List) -> void",
        "HiddenArgument.getAll : (RawHiddenArgumentSub) -> java.util.List");
    assertOperations(
        StringHiddenArgumentSub.class,
        "StringHiddenArgumentSub.<init> : () -> StringHiddenArgumentSub");
  }

  /** A test can use a member of an inaccessible raw class as a member of an accessible subclass. */
  @Test
  public void inaccessibleRawSuperclass() throws RandoopSpecificationError {
    assertOperations(
        RawHiddenBaseSub.class,
        "RawHiddenBaseSub.<init> : () -> RawHiddenBaseSub",
        "RawHiddenBaseSub.<get>(value) : (RawHiddenBaseSub) -> java.lang.CharSequence",
        "RawHiddenBaseSub.<set>(value) : (RawHiddenBaseSub, java.lang.CharSequence) -> void",
        "RawHiddenBaseSub.id : (U) -> U");
  }

  /**
   * A test can store a value of the wrong type in a {@code Base<String>}, via its raw type. Reading
   * the field throws an exception in compiled code, so executing the operation must do so too.
   */
  @Test
  @SuppressWarnings("unchecked")
  public void fieldOfWrongType() throws RandoopSpecificationError {
    RawSub receiver = new RawSub();
    receiver.value = new StringBuilder();
    TypedOperation getter = null;
    for (TypedOperation operation : OperationExtractor.operations(StringSub.class)) {
      if (operation.getName().endsWith(".<get>(value)")) {
        getter = operation;
      }
    }
    assertNotNull(getter);
    ExecutionOutcome outcome = getter.execute(new Object[] {receiver});
    assertTrue(outcome.toString(), outcome instanceof ExceptionalExecution);
    assertTrue(((ExceptionalExecution) outcome).getException() instanceof ClassCastException);
  }
}
