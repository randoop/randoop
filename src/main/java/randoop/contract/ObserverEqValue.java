package randoop.contract;

import java.lang.reflect.Executable;
import java.util.Arrays;
import java.util.Objects;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.main.RandoopBug;
import randoop.operation.CallableOperation;
import randoop.operation.TypedOperation;
import randoop.sequence.Value;
import randoop.sequence.Variable;
import randoop.types.JavaTypes;
import randoop.types.Type;
import randoop.types.TypeTuple;
import randoop.util.JavaLangNames;
import randoop.util.Util;

/**
 * A check recording the value that an observer method returned during execution, e.g. a check
 * recording that a collection's {@code size()} method returned {@code 3}.
 *
 * <p>ObserverEqValue checks are not checks that must hold of all objects of a given class (unlike a
 * check like {@link EqualsReflexive}, which must hold for any objects, no matter its execution
 * context).
 */
public final class ObserverEqValue extends ObjectContract {

  /** The observer method. */
  public TypedOperation observer;

  /** The run-time result of calling the observer: a primitive value or String. */
  public Object value;

  @Override
  public boolean equals(@Nullable Object o) {
    if (o == this) {
      return true;
    }
    if (!(o instanceof ObserverEqValue)) {
      return false;
    }
    ObserverEqValue other = (ObserverEqValue) o;
    return observer.equals(other.observer) && Objects.equals(value, other.value);
  }

  @Override
  public int hashCode() {
    return Objects.hash(observer, value);
  }

  /**
   * Create a new ObserverEqValue.
   *
   * @param observer the observer method
   * @param value the run-time result of calling the observer: a primitive value or String
   */
  public ObserverEqValue(TypedOperation observer, Object value) {
    super();
    assert observer.isMethodCall() || observer.isConstructorCall()
        : "Observer must be MethodCall or ConstructorCall, got " + observer;
    this.observer = observer;
    this.value = value;
    if (!isLiteralValue(value)) {
      throw new RandoopBug(
          String.format(
              "Cannot represent %s as a literal; observer = %s",
              Util.toStringAndClassSafely(value), observer));
    }
  }

  /**
   * Returns true if the argument can be written as a literal in Java source code.
   *
   * @param value the value to be tested
   * @return true if the argument can be written as a literal in Java source code
   */
  public static boolean isLiteralValue(Object value) {
    if (value == null) {
      return true;
    }
    Class<?> cls = value.getClass();
    // `cls.isEnum()` is false for an enum constant that has a body.
    if (cls == Class.class || cls == String.class || value instanceof Enum) {
      return true;
    }
    Type type = Type.forClass(cls);
    if (type.isBoxedPrimitive()) {
      return true;
    }
    return false;
  }

  /** Returns code whose call to the observer has no type arguments and no casts. */
  @Override
  public String toCodeString() {
    String call;
    {
      CallableOperation operation = observer.getOperation();
      String methodname = operation.getName();
      if (operation.isStatic()) {
        Executable m = (Executable) operation.getReflectionObject();
        String theClass = m.getDeclaringClass().getName();
        call = String.format("%s.%s(x0)", theClass, methodname);
      } else {
        call = String.format("x0.%s()", methodname);
      }
    }
    return codeWithCall(call);
  }

  @Override
  public String toCodeString(Variable... vars) {
    StringBuilder call = new StringBuilder();
    observer.appendCode(Arrays.asList(vars), call);
    return codeWithCall(call.toString());
  }

  /**
   * Returns the code of this contract, given the code that calls the observer.
   *
   * @param call the code that calls the observer
   * @return the code of this contract
   */
  private String codeWithCall(String call) {
    StringBuilder b = new StringBuilder();
    Type outputType = observer.getOutputType();
    if (value == null) {
      b.append(String.format("org.junit.Assert.assertNull(\"%s == null\", %s);", call, call));
    } else if (outputType.runtimeClassIs(boolean.class)) {
      assert value.equals(true) || value.equals(false);
      if (value.equals(true)) {
        b.append(String.format("org.junit.Assert.assertTrue(%s);", call));
      } else {
        b.append(String.format("org.junit.Assert.assertFalse(%s);", call));
      }
    } else {
      // System.out.printf("value = %s - %s%n", value, value.getClass());
      // The cast selects `assertEquals(Object, Object)`.  Without the cast, a call that passes a
      // boxed primitive and a primitive is ambiguous, and `assertEquals(double, double)` always
      // fails.
      boolean needsCast =
          outputType.isBoxedPrimitive() || value instanceof Double || value instanceof Float;
      String cast = needsCast ? "(" + JavaLangNames.nameInTest(Object.class) + ") " : "";
      b.append(
          String.format(
              "org.junit.Assert.assertEquals(%s, %s%s);", call, cast, Value.toCodeString(value)));
    }
    return b.toString();
  }

  @Override
  public boolean evaluate(Object... objects) throws Throwable {
    assert objects.length == 0;
    throw new RuntimeException("not implemented.");
  }

  @Override
  public int getArity() {
    return 1;
  }

  /** The arguments to which this contract can be applied. */
  private static final TypeTuple inputTypes = new TypeTuple(Arrays.asList(JavaTypes.OBJECT_TYPE));

  @Override
  public TypeTuple getInputTypes() {
    return inputTypes;
  }

  @Override
  public String toCommentString() {
    return toCodeString();
  }

  @Override
  public String get_observer_str() {
    return observer.toString();
  }

  @Override
  public String toString() {
    return String.format(
        "<ObserverEqValue %s, value = '%s'", observer, Util.toStringAndClassSafely(value));
  }
}
