package randoop.reflection;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.checkerframework.checker.nullness.qual.Nullable;

/** Methods whose type variables have bounds that mention other type variables of the method. */
public class RelatedBoundsCase {

  /**
   * Returns the given value.
   *
   * @param <K> the result type
   * @param <V> the argument type, a subtype of {@code K}
   * @param value a value
   * @return {@code value}
   */
  public static <K, V extends K> K widen(V value) {
    return value;
  }

  /**
   * Returns the first argument.
   *
   * @param <A> the result type
   * @param <B> the type of the first argument, a subtype of {@code A}
   * @param <C> the type of the second argument, a subtype of {@code B}
   * @param b a value
   * @param c a value
   * @return {@code b}
   */
  public static <A, B extends A, C extends B> A chain(B b, C c) {
    return b;
  }

  /**
   * Returns the size of the given map.
   *
   * @param <X> the key and value type
   * @param map a map whose keys and values have the same type
   * @return the size of {@code map}
   */
  public static <X> int sameKeyAndValue(java.util.Map<X, X> map) {
    return map.size();
  }

  /**
   * Returns null. The parameter type is parameterized, so {@code M} is instantiated by matching an
   * input type, and the bound of {@code M} mentions {@code K} and {@code V}, which remain to be
   * instantiated.
   *
   * @param <K> the key type of the maps
   * @param <V> the value type of the maps
   * @param <M> the type of the maps
   * @param maps a collection of maps
   * @return null
   */
  public static <K, V, M extends Map<K, V>> @Nullable Map<K, V> someMap(Collection<M> maps) {
    return null;
  }

  /**
   * Returns null. {@code V} is instantiated by matching an input type. {@code K} occurs in the
   * return type and in the bound of {@code V}, but not in the parameter type.
   *
   * @param <K> the result type
   * @param <V> the type of the nodes
   * @param nodes a list of nodes
   * @return null
   */
  public static <K, V extends Map<K, V>> @Nullable K selfMapKey(List<V> nodes) {
    return null;
  }

  /** A key of a {@link Node}. It is not an input type in the tests. */
  public static class Key {}

  /** A map from keys to nodes. */
  @SuppressWarnings("serial")
  public static class Node extends HashMap<Key, Node> {}

  /**
   * A generic class with a member class.
   *
   * @param <E> the type parameter
   */
  public static class Outer<E> {
    /** A member class that declares no type parameters. */
    public class Inner {}
  }

  /** A list whose elements are of a member class of a parameterized type. */
  public static @Nullable ArrayList<Outer<Key>.Inner> innerList = null;

  /**
   * Returns null. {@code V} is instantiated by matching an input type, and {@code K} occurs only in
   * the enclosing type in the bound of {@code V}.
   *
   * @param <K> the result type
   * @param <V> the type of the elements
   * @param elements a list of elements
   * @return null
   */
  public static <K, V extends Outer<K>.Inner> @Nullable K ownerKey(List<V> elements) {
    return null;
  }

  /**
   * Returns null. {@code V} is instantiated by matching an input type, and {@code T} must then be
   * the type of {@code V} or a supertype of it that is comparable to itself. For an argument of
   * type {@code List<Derived>}, {@code T} must be the proper supertype {@link Base}.
   *
   * @param <T> the result type
   * @param <V> the type of the elements
   * @param elements a list of elements
   * @return null
   */
  public static <T extends Comparable<T>, V extends T> @Nullable T comparableSupertype(
      List<V> elements) {
    return null;
  }

  /**
   * Returns null. {@code M} is instantiated by matching an input type, and {@code K} and {@code V}
   * occur only in the bound of {@code M} and in the result type.
   *
   * @param <K> the result type, the key type of {@code M}
   * @param <V> the value type of {@code M}
   * @param <M> the type of the elements
   * @param maps a collection of maps
   * @return null
   */
  public static <K, V, M extends Map<K, V>> @Nullable K someKey(Collection<M> maps) {
    return null;
  }

  /**
   * Returns null. If the output type is matched against a goal type, then {@code S} is instantiated
   * by that match, and {@code T}, which occurs in the parameter type, must then be a supertype of
   * the type of {@code S}.
   *
   * @param <T> the element type of the argument
   * @param <S> the element type of the result, a subtype of {@code T}
   * @param elements a list
   * @return null
   */
  public static <T, S extends T> @Nullable List<S> narrow(List<T> elements) {
    return null;
  }

  /**
   * Returns null. If the output type is matched against a goal type, then {@code M} is instantiated
   * by that match, and {@code K} and {@code V} occur only in the bound of {@code M}.
   *
   * @param <K> the key type of the maps
   * @param <V> the value type of the maps
   * @param <M> the type of the maps
   * @return null
   */
  public static <K, V, M extends Map<K, V>> @Nullable List<M> makeMaps() {
    return null;
  }

  /**
   * A class that is comparable to itself. It exists to test the {@code Comparable<Base>} type
   * relationship, not the behavior of {@code equals} or {@code hashCode}.
   */
  @SuppressWarnings("PMD.OverrideBothEqualsAndHashCodeOnComparable") // only its type is used
  public static class Base implements Comparable<Base> {
    @Override
    public int compareTo(Base other) {
      return 0;
    }
  }

  /** A subclass of a comparable class. It is comparable only to {@link Base}, not to itself. */
  public static class Derived extends Base {}

  /** A class that is comparable to itself, and that code in another package cannot name. */
  @SuppressWarnings("PMD.OverrideBothEqualsAndHashCodeOnComparable") // only its type is used
  static class HiddenBase implements Comparable<HiddenBase> {
    @Override
    public int compareTo(HiddenBase other) {
      return 0;
    }
  }

  /** A public subclass of a class that code in another package cannot name. */
  public static class PublicLeaf extends HiddenBase {}

  /** A map whose keys are maps of its own type, and that code in another package cannot name. */
  static class HiddenMap extends HashMap<HiddenMap, String> {
    /** ID for serializing this class. */
    private static final long serialVersionUID = 20261130;
  }
}
