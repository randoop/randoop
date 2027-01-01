package compileerr;

import java.util.Collection;
import java.util.Collections;

/**
 * Test input whose operations have a receiver whose static type determines which member the receiver
 * expression denotes, or the type of that member.
 */
public class HiddenMembers {

  /** A constant of raw type. The type of {@code RAW_COLLECTION.toArray(b)} is {@code Object[]}. */
  @SuppressWarnings({"rawtypes"})
  public static final Collection RAW_COLLECTION = Collections.emptyList();

  /** A constant of raw type. The type of {@code RAW_BOX.value} is {@code Object}. */
  @SuppressWarnings({"rawtypes"})
  public static final Box RAW_BOX = new Box<String>();

  public static Class<String> stringClass() {
    return String.class;
  }

  /** Makes Randoop instantiate {@code Collection<E>} as {@code Collection<String>}. */
  public static Collection<String> stringCollection() {
    return Collections.emptyList();
  }

  /** A generic class. Its members have a type that mentions a type variable. */
  public static class Box<T> {
    public final T value = null;

    public T get() {
      return value;
    }

    public <S> S[] same(S[] a) {
      return a;
    }

    public int size() {
      return 0;
    }
  }

  /** Declares fields that a subclass hides. */
  public static class Base {
    public String differentType = "Base";
    public int sameType = 1;
    public int hiddenByIntermediateClass = 2;
    public int hiddenByPrivateField = 3;
    public int hiddenByStaticField = 4;
    public int ambiguous = 5;
    public int notHidden = 6;

    public Number covariant() {
      return 7;
    }

    public int inherited() {
      return 8;
    }
  }

  /** Hides a field of its superclass. */
  public static class Intermediate extends Base {
    public int hiddenByIntermediateClass = 12;
  }

  /** Declares a constant with the same name as a field of {@link Base}. */
  public interface Constants {
    int ambiguous = 25;
  }

  /** Hides fields of its superclasses. */
  public static class Derived extends Intermediate implements Constants {
    public int differentType = 20;
    public int sameType = 21;
    private int hiddenByPrivateField = 23;
    public static final int hiddenByStaticField = 24;

    @Override
    public Integer covariant() {
      return 27;
    }
  }

  /** Converts a string to an object. */
  public interface Converter<T> {
    T convert(String s);
  }

  /** Converts a string to a string. */
  public static class StringConverter implements Converter<String> {
    @Override
    public String convert(String s) {
      return s;
    }
  }

  /**
   * Implements a raw type, so {@code convert} can return a type that is not the type argument of
   * the {@code Converter} to which an instance is assigned.
   */
  @SuppressWarnings({"rawtypes"})
  public static class RawConverter implements Converter {
    @Override
    public Object convert(String s) {
      return s;
    }
  }

  /** Is itself generic, and implements a raw type. */
  @SuppressWarnings({"rawtypes"})
  public static class GenericRawConverter<E> implements Converter {
    @Override
    public Object convert(String s) {
      return s;
    }
  }

  /** Inherits from a parameterized type that implements a raw type. */
  public static class SubGenericRawConverter extends GenericRawConverter<String> {}

  /** Implements a raw type, but {@code convert} returns a specific type. */
  @SuppressWarnings({"rawtypes"})
  public static class RawStringConverter implements Converter {
    @Override
    public String convert(String s) {
      return s;
    }
  }

  /** An interface that has generic methods. */
  public interface ConverterFactory {
    <T> Class<? extends Converter<T>> getConverter(Class<T> forType);

    <T> T choose(T x);
  }

  /** Overrides each generic method by a method whose signature is the erasure of its signature. */
  public static class RawConverterFactory implements ConverterFactory {
    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public Class<? extends Converter<?>> getConverter(Class forType) {
      return forType == String.class ? StringConverter.class : null;
    }

    @Override
    public Object choose(Object x) {
      return x;
    }
  }

  /** A non-generic class that declares generic methods. */
  public static class Node {
    public <R> R accept(Converter<R> converter) {
      return converter.convert("Node");
    }

    public <R> Class<R> same(Class<R> c) {
      return c;
    }
  }

  /** A raw view of this class erases the types of the methods that it declares. */
  public static class GenericNode<E> extends Node {
    @Override
    public <R> R accept(Converter<R> converter) {
      return converter.convert("GenericNode");
    }

    @Override
    public <R> Class<R> same(Class<R> c) {
      return c;
    }
  }

  /** A non-generic class whose superclass is a raw type. */
  @SuppressWarnings({"rawtypes"})
  public static class RawNodeSubclass extends GenericNode {}

  /** A non-generic class whose superclass is not a raw type. */
  public static class StringNode extends GenericNode<String> {}

  /**
   * A raw view of this class makes {@code GenericNode} a raw type, even though a non-generic class
   * is between the two classes.
   */
  public static class StringNodeSubclass<E> extends StringNode {}

  @SuppressWarnings({"rawtypes"})
  public static StringNodeSubclass rawStringNodeSubclass() {
    return new StringNodeSubclass<String>();
  }

  @SuppressWarnings({"rawtypes"})
  public static GenericNode rawNode() {
    return new GenericNode<String>();
  }
}
