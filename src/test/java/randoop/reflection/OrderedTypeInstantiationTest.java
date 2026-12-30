package randoop.reflection;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.NavigableSet;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import randoop.operation.TypedClassOperation;
import randoop.operation.TypedOperation;
import randoop.types.ClassOrInterfaceType;
import randoop.types.GenericClassType;
import randoop.types.InstantiatedType;
import randoop.types.JavaTypes;
import randoop.types.ReferenceArgument;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.types.TypeArgument;
import randoop.types.TypeVariable;

/**
 * Tests that {@link TypeInstantiator} instantiates the ordered type parameter of a class such as
 * {@code TreeSet} with a type that has an ordering.
 */
public class OrderedTypeInstantiationTest {

  /** A comparator interface that is not {@code java.util.Comparator}. */
  public interface MyComparator<T> {
    int compare(T o1, T o2);
  }

  /** A comparator for strings. */
  public static class MyStringComparator implements MyComparator<String> {
    @Override
    public int compare(String o1, String o2) {
      return o1.compareTo(o2);
    }
  }

  /** A class whose first type parameter is unordered and whose second is ordered. */
  public static class MyOrderedMap<V, K> {
    public MyOrderedMap() {}

    public MyOrderedMap(MyComparator<? super K> comparator) {}
  }

  /** A subclass of an ordered class, with no comparator constructor of its own. */
  public static class MyTreeSet<E> extends TreeSet<E> {
    private static final long serialVersionUID = 20261107L;

    public MyTreeSet() {}
  }

  /** A sorted type whose first type parameter is unordered and whose second is ordered. */
  public static class MySortedMap<V, K> {
    public MySortedMap(MyComparator<? super K> comparator) {}

    public MySortedMap(MySortedMap<?, K> other) {}

    public MyComparator<? super K> comparator() {
      return null;
    }
  }

  /** An instantiation of {@link MySortedMap} whose unordered type argument is not comparable. */
  public static class ThreadStringMap extends MySortedMap<Thread, String> {
    public ThreadStringMap() {
      super((MyComparator<? super String>) null);
    }
  }

  /** A comparator for threads, which are not comparable. */
  public static class MyThreadComparator implements MyComparator<Thread> {
    @Override
    public int compare(Thread o1, Thread o2) {
      return o1.getName().compareTo(o2.getName());
    }
  }

  /**
   * An ordered class with a constructor whose comparator orders the unordered type parameter, not
   * the ordered one.
   */
  public static class MismatchedComparatorSet<K, V> extends TreeSet<K> {
    private static final long serialVersionUID = 20261117L;

    public MismatchedComparatorSet(MyComparator<? super V> comparator, int n) {}
  }

  /** An ordered class whose ordered type parameter is bounded by its other type parameter. */
  public static class BoundedTreeSet<K extends V, V> extends TreeSet<K> {
    private static final long serialVersionUID = 20261117L;

    public BoundedTreeSet() {}
  }

  /** A sorted map whose ordered type argument, {@code Thread}, is not comparable. */
  public static class StringThreadMap extends MySortedMap<String, Thread> {
    public StringThreadMap() {
      super((MyComparator<? super Thread>) null);
    }
  }

  /** A sorted map with a constructor that copies another sorted map. */
  public static class CopyingSortedMap<V, K> extends MySortedMap<V, K> {
    public CopyingSortedMap(MySortedMap<V, K> other) {
      super(other);
    }
  }

  /**
   * A comparator interface whose type parameter has a bound, so that its {@code compare} method
   * erases to {@code compare(Number, Number)}.
   */
  public interface NumberOrder<T extends Number> {
    int compare(T o1, T o2);
  }

  /** An order on {@code AtomicInteger}, which is a {@code Number} that is not comparable. */
  public static class AtomicIntegerOrder implements NumberOrder<AtomicInteger> {
    @Override
    public int compare(AtomicInteger o1, AtomicInteger o2) {
      return Integer.compare(o1.get(), o2.get());
    }
  }

  /** An ordered set of numbers whose constructor takes a {@link NumberOrder}. */
  public static class NumberTreeSet<E extends Number> extends TreeSet<E> {
    private static final long serialVersionUID = 20261119L;

    public NumberTreeSet(NumberOrder<E> order) {
      super(order::compare);
    }
  }

  /** A set of threads, which are not comparable. */
  public static class ThreadTreeSet extends TreeSet<Thread> {
    private static final long serialVersionUID = 20261119L;

    public ThreadTreeSet() {
      super(new MyThreadOrder());
    }
  }

  /** A {@code java.util.Comparator} for threads. */
  public static class MyThreadOrder implements java.util.Comparator<Thread> {
    @Override
    public int compare(Thread o1, Thread o2) {
      return o1.getName().compareTo(o2.getName());
    }
  }

  /**
   * An ordered set whose constructor takes a {@code NavigableSet}, which inherits its {@code
   * comparator()} method from {@code SortedSet}.
   */
  public static class CopyingNavigableSet<E> extends TreeSet<E> {
    private static final long serialVersionUID = 20261119L;

    public CopyingNavigableSet(NavigableSet<E> other) {
      // Calls TreeSet(SortedSet), which uses the comparator of `other`.
      super(other);
    }
  }

  /**
   * A subclass of an ordered class whose own comparator constructor orders a different type
   * parameter. The superclass orders {@code K}.
   */
  public static class MixedTreeSet<K, V> extends TreeSet<K> {
    private static final long serialVersionUID = 20261122L;

    public MixedTreeSet() {}

    public MixedTreeSet(MyComparator<V> labels) {}
  }

  /** An interface that is a comparator of strings, not of its own type parameter. */
  public interface StringOrder<T> extends java.util.Comparator<String> {}

  /** A {@link StringOrder} whose type argument is {@code Thread}, which is not comparable. */
  public static class ThreadStringOrder implements StringOrder<Thread> {
    @Override
    public int compare(String o1, String o2) {
      return o1.compareTo(o2);
    }
  }

  /** A naturally ordered set whose constructor takes a {@link StringOrder} for its labels. */
  public static class LabeledTreeSet<E> extends TreeSet<E> {
    private static final long serialVersionUID = 20261122L;

    public LabeledTreeSet(StringOrder<E> labels) {}
  }

  /**
   * An ordered set whose ordered type parameter is bounded by its other type parameter, which is
   * bounded by {@code Number}, and whose constructor takes a comparator.
   */
  public static class ChainedBoundTreeSet<K extends V, V extends Number> extends TreeSet<K> {
    private static final long serialVersionUID = 20261122L;

    public ChainedBoundTreeSet(java.util.Comparator<K> order) {
      super(order);
    }
  }

  /** A {@code java.util.Comparator} for {@code AtomicInteger}, which is not comparable. */
  public static class AtomicIntegerComparator implements java.util.Comparator<AtomicInteger> {
    @Override
    public int compare(AtomicInteger o1, AtomicInteger o2) {
      return Integer.compare(o1.get(), o2.get());
    }
  }

  /** A sorted map from {@code Thread} to {@code BitSet}, which is not comparable. */
  public static class ThreadBitSetMap extends MySortedMap<Thread, BitSet> {
    public ThreadBitSetMap() {
      super((MyComparator<? super BitSet>) null);
    }
  }

  /** An ordered set whose constructor takes a sorted map with a fixed value type. */
  public static class FixedValueCopySet<K> extends TreeSet<K> {
    private static final long serialVersionUID = 20261122L;

    public FixedValueCopySet(MySortedMap<String, K> source) {}
  }

  /** A sorted map from {@code List<String>} to {@code Thread}, which is not comparable. */
  public static class StringListThreadMap extends MySortedMap<List<String>, Thread> {
    public StringListThreadMap() {
      super((MyComparator<? super Thread>) null);
    }
  }

  /**
   * An ordered set whose constructor takes a sorted map whose unordered type argument contains a
   * type parameter.
   */
  public static class NestedValueCopySet<K, V> extends TreeSet<K> {
    private static final long serialVersionUID = 20261129L;

    public NestedValueCopySet(MySortedMap<List<V>, K> source) {}
  }

  /** An ordered set whose constructor takes a comparator of its exact element type. */
  public static class ComparatorOrderSet<E> extends TreeSet<E> {
    private static final long serialVersionUID = 20261128L;

    public ComparatorOrderSet(java.util.Comparator<E> order) {
      super(order);
    }
  }

  /** An ordered set of runnables, whose constructor takes a contravariant comparator. */
  public static class RunnableTreeSet<T extends Runnable> extends TreeSet<T> {
    private static final long serialVersionUID = 20261128L;

    public RunnableTreeSet(java.util.Comparator<? super T> order) {
      super(order);
    }
  }

  /** An ordered set of runnables, whose constructor uses the natural ordering. */
  public static class NaturalRunnableTreeSet<T extends Runnable> extends TreeSet<T> {
    private static final long serialVersionUID = 20261206L;

    public NaturalRunnableTreeSet() {}
  }

  /** A {@code java.util.Comparator} for all objects. */
  public static class ObjectComparator implements java.util.Comparator<Object> {
    @Override
    public int compare(Object o1, Object o2) {
      return Integer.compare(o1.hashCode(), o2.hashCode());
    }
  }

  /** A {@code java.util.Comparator} for numbers. */
  public static class NumberComparator implements java.util.Comparator<Number> {
    @Override
    public int compare(Number o1, Number o2) {
      return Double.compare(o1.doubleValue(), o2.doubleValue());
    }
  }

  /** A number that is also a runnable, and is not comparable. */
  public abstract static class RunnableNumber extends Number implements Runnable {
    private static final long serialVersionUID = 20261206L;
  }

  /**
   * A naturally ordered set whose ordered type parameter is bounded by its other type parameter,
   * which is bounded by {@code Number}.
   */
  public static class ChainedBoundNaturalTreeSet<K extends V, V extends Number> extends TreeSet<K> {
    private static final long serialVersionUID = 20261128L;

    public ChainedBoundNaturalTreeSet() {}
  }

  /**
   * An ordered set whose constructor takes a comparator of lists of elements, which does not order
   * the elements.
   */
  public static class ListComparatorSet<E> extends TreeSet<E> {
    private static final long serialVersionUID = 20261130L;

    public ListComparatorSet(java.util.Comparator<? super List<E>> labelOrder) {}
  }

  /** An ordered set whose constructor takes a sorted map with a wildcard value type. */
  public static class NumberValueCopySet<K> extends TreeSet<K> {
    private static final long serialVersionUID = 20261130L;

    public NumberValueCopySet(MySortedMap<? extends Number, K> source) {}
  }

  /** A sorted map from {@code Integer} to {@code BitSet}, which is not comparable. */
  public static class IntegerBitSetMap extends MySortedMap<Integer, BitSet> {
    public IntegerBitSetMap() {
      super((MyComparator<? super BitSet>) null);
    }
  }

  /** A sorted map that declares its type parameters in the opposite order from its superclass. */
  public static class FlippedSortedMap<K, V> extends MySortedMap<V, K> {
    public FlippedSortedMap() {
      super((MyComparator<? super K>) null);
    }
  }

  /** A {@code FlippedSortedMap<Thread,String>}, which is a {@code MySortedMap<String,Thread>}. */
  public static class ThreadStringFlippedMap extends FlippedSortedMap<Thread, String> {}

  /** A generic class with a sorted member class. */
  public static class Owner<O> {
    /** A sorted member class, which orders its own type parameter. */
    public class Source<S> {
      public java.util.Comparator<? super S> comparator() {
        return null;
      }
    }

    /** A sorted member class that orders the type parameter of its enclosing class. */
    public class SortedView extends TreeSet<O> {
      private static final long serialVersionUID = 20261206L;
    }

    /**
     * A member class whose {@code comparator()} method compares the type parameter of its enclosing
     * class.
     */
    public class OrderedView {
      public java.util.Comparator<? super O> comparator() {
        return null;
      }
    }

    /** An {@code Owner<String>.Source<Thread>}. */
    public static class StringOwner extends Owner<String> {
      /** A source of threads, which are not comparable. */
      public class ThreadSource extends Source<Thread> {}
    }
  }

  /** An ordered set whose constructor takes a sorted member type of a generic class. */
  public static class MemberSourceCopySet<K, V> extends TreeSet<K> {
    private static final long serialVersionUID = 20261130L;

    public MemberSourceCopySet(Owner<V>.Source<K> source) {}
  }

  /**
   * A sorted set that delegates to a {@code TreeSet}, with no comparator constructor, and whose
   * element type parameter is not its first type parameter.
   */
  public static class DelegatingSortedSet<X, E> extends java.util.AbstractSet<E>
      implements java.util.SortedSet<E> {
    /** The set to which this delegates. */
    private final TreeSet<E> delegate = new TreeSet<>();

    public DelegatingSortedSet() {}

    @Override
    public boolean add(E e) {
      return delegate.add(e);
    }

    @Override
    public java.util.Iterator<E> iterator() {
      return delegate.iterator();
    }

    @Override
    public int size() {
      return delegate.size();
    }

    @Override
    public java.util.Comparator<? super E> comparator() {
      return delegate.comparator();
    }

    @Override
    public java.util.SortedSet<E> subSet(E fromElement, E toElement) {
      return delegate.subSet(fromElement, toElement);
    }

    @Override
    public java.util.SortedSet<E> headSet(E toElement) {
      return delegate.headSet(toElement);
    }

    @Override
    public java.util.SortedSet<E> tailSet(E fromElement) {
      return delegate.tailSet(fromElement);
    }

    @Override
    public E first() {
      return delegate.first();
    }

    @Override
    public E last() {
      return delegate.last();
    }
  }

  /**
   * A sorted set, with no ordered superclass, that naturally orders its elements and has a
   * constructor that takes a comparator for a different type parameter, its labels.
   */
  public static class LabeledSortedSet<E, L> extends java.util.AbstractSet<E>
      implements java.util.SortedSet<E> {
    /** The set to which this delegates. */
    private final TreeSet<E> delegate = new TreeSet<>();

    public LabeledSortedSet() {}

    public LabeledSortedSet(MyComparator<L> labelOrder) {}

    @Override
    public boolean add(E e) {
      return delegate.add(e);
    }

    @Override
    public java.util.Iterator<E> iterator() {
      return delegate.iterator();
    }

    @Override
    public int size() {
      return delegate.size();
    }

    @Override
    public java.util.Comparator<? super E> comparator() {
      return delegate.comparator();
    }

    @Override
    public java.util.SortedSet<E> subSet(E fromElement, E toElement) {
      return delegate.subSet(fromElement, toElement);
    }

    @Override
    public java.util.SortedSet<E> headSet(E toElement) {
      return delegate.headSet(toElement);
    }

    @Override
    public java.util.SortedSet<E> tailSet(E fromElement) {
      return delegate.tailSet(fromElement);
    }

    @Override
    public E first() {
      return delegate.first();
    }

    @Override
    public E last() {
      return delegate.last();
    }
  }

  /** A comparator class, not a comparator interface, that compares values by their hash codes. */
  public static class HashCodeOrder<T> implements java.util.Comparator<T> {
    @Override
    public int compare(T o1, T o2) {
      return Integer.compare(o1.hashCode(), o2.hashCode());
    }
  }

  /**
   * A sorted set whose {@code comparator()} method has a covariant return type that is a class, not
   * a comparator interface, and whose element type parameter is not its first type parameter.
   */
  public static class CovariantComparatorSortedSet<X, E> extends java.util.AbstractSet<E>
      implements java.util.SortedSet<E> {
    /** The set to which this delegates. */
    private final TreeSet<E> delegate = new TreeSet<>();

    public CovariantComparatorSortedSet() {}

    @Override
    public boolean add(E e) {
      return delegate.add(e);
    }

    @Override
    public java.util.Iterator<E> iterator() {
      return delegate.iterator();
    }

    @Override
    public int size() {
      return delegate.size();
    }

    @Override
    public HashCodeOrder<E> comparator() {
      return null;
    }

    @Override
    public java.util.SortedSet<E> subSet(E fromElement, E toElement) {
      return delegate.subSet(fromElement, toElement);
    }

    @Override
    public java.util.SortedSet<E> headSet(E toElement) {
      return delegate.headSet(toElement);
    }

    @Override
    public java.util.SortedSet<E> tailSet(E fromElement) {
      return delegate.tailSet(fromElement);
    }

    @Override
    public E first() {
      return delegate.first();
    }

    @Override
    public E last() {
      return delegate.last();
    }
  }

  /** A sorted map whose keys, threads, are not comparable. */
  public static class ThreadIntegerTreeMap extends TreeMap<Thread, Integer> {
    private static final long serialVersionUID = 20261130L;

    public ThreadIntegerTreeMap() {
      super(new MyThreadOrder());
    }
  }

  /**
   * A class whose overloaded constructors take comparators for different type parameters, and which
   * has no {@code comparator()} method.
   */
  public static class PairStore<K, V> {
    public PairStore(java.util.Comparator<? super K> keyOrder) {}

    public PairStore(MyComparator<? super V> valueOrder) {}
  }

  /** A {@code java.util.Comparator} for strings. */
  public static class MyStringOrder implements java.util.Comparator<String> {
    @Override
    public int compare(String o1, String o2) {
      return o1.compareTo(o2);
    }
  }

  /**
   * A naturally ordered set whose constructor takes a covariant comparator, which it does not use
   * to order its elements.
   */
  public static class CovariantComparatorLabelSet<E> extends TreeSet<E> {
    private static final long serialVersionUID = 20261204L;

    public CovariantComparatorLabelSet(java.util.Comparator<? extends E> labels) {}
  }

  /**
   * A class whose constructor takes a comparator that it does not retain, and which has no {@code
   * comparator()} method, so its values do not carry an ordering.
   *
   * @param <T> a type parameter
   */
  public static class Label<T> {
    public Label(java.util.Comparator<T> order) {}
  }

  /** A {@code Label<Thread>}. */
  public static class ThreadLabel extends Label<Thread> {
    public ThreadLabel() {
      super(new MyThreadOrder());
    }
  }

  /** A naturally ordered set whose constructor takes a {@link Label} as metadata. */
  public static class LabelMetadataSet<E> extends TreeSet<E> {
    private static final long serialVersionUID = 20261204L;

    public LabelMetadataSet(Label<E> label) {}
  }

  /**
   * An ordered set whose generic constructor takes a sorted map whose unordered type argument is a
   * bounded type parameter of the constructor.
   */
  public static class BoundedValueCopySet<K> extends TreeSet<K> {
    private static final long serialVersionUID = 20261204L;

    public <X extends Number> BoundedValueCopySet(MySortedMap<X, K> source) {}
  }

  /** A subinterface of {@code Comparator} that implements {@code compare} as a default method. */
  public interface DefaultOrder<T> extends java.util.Comparator<T> {
    @Override
    default int compare(T o1, T o2) {
      return Integer.compare(o1.hashCode(), o2.hashCode());
    }
  }

  /** An ordering of threads that inherits its {@code compare} method. */
  public static class ThreadDefaultOrder implements DefaultOrder<Thread> {}

  /** An ordered set whose constructor takes a {@link DefaultOrder}. */
  public static class DefaultOrderSet<E> extends TreeSet<E> {
    private static final long serialVersionUID = 20261206L;

    public DefaultOrderSet(DefaultOrder<E> order) {
      super(order);
    }
  }

  /** A comparator-like interface whose {@code compare} method has two type parameters. */
  public interface BaseOrder<A, B> {
    int compare(A o1, B o2);
  }

  /** A comparator interface whose {@code compare} method compares two values of its type. */
  public interface SameOrder<T> extends BaseOrder<T, T> {}

  /** An ordering of threads. */
  public static class ThreadSameOrder implements SameOrder<Thread> {
    @Override
    public int compare(Thread o1, Thread o2) {
      return o1.getName().compareTo(o2.getName());
    }
  }

  /** An ordered set whose constructor takes a {@link SameOrder}. */
  public static class SameOrderSet<E> extends TreeSet<E> {
    private static final long serialVersionUID = 20261206L;

    public SameOrderSet(SameOrder<E> order) {
      super(order::compare);
    }
  }

  /** A subinterface of {@code Comparator} that compares its second type parameter. */
  public interface TaggedOrder<L, T> extends java.util.Comparator<T> {}

  /** An ordering of threads, tagged with {@code String}. */
  public static class ThreadTaggedOrder implements TaggedOrder<String, Thread> {
    @Override
    public int compare(Thread o1, Thread o2) {
      return o1.getName().compareTo(o2.getName());
    }
  }

  /** An ordered set whose constructor takes a {@link TaggedOrder}. */
  public static class TaggedOrderSet<E> extends TreeSet<E> {
    private static final long serialVersionUID = 20261206L;

    public TaggedOrderSet(TaggedOrder<String, E> order) {
      super(order);
    }
  }

  /** An ordering of all objects, tagged with {@code Thread}. */
  public static class ObjectTaggedOrder implements TaggedOrder<Thread, Object> {
    @Override
    public int compare(Object o1, Object o2) {
      return Integer.compare(System.identityHashCode(o1), System.identityHashCode(o2));
    }
  }

  /**
   * An ordered set of threads whose constructor takes a {@link TaggedOrder} that is tagged with the
   * element type and that compares a supertype of it.
   */
  public static class ThreadTaggedOrderSet<E extends Thread> extends TreeSet<E> {
    private static final long serialVersionUID = 20261206L;

    public ThreadTaggedOrderSet(TaggedOrder<E, ? super E> order) {
      super(order);
    }
  }

  /** An ordering of threads, tagged with {@code Integer}. */
  public static class IntegerTaggedThreadOrder implements TaggedOrder<Integer, Thread> {
    @Override
    public int compare(Thread o1, Thread o2) {
      return o1.getName().compareTo(o2.getName());
    }
  }

  /** An ordering of {@code BitSet}, which is not comparable, tagged with {@code String}. */
  public static class BitSetTaggedOrder implements TaggedOrder<String, BitSet> {
    @Override
    public int compare(BitSet o1, BitSet o2) {
      return Integer.compare(o1.cardinality(), o2.cardinality());
    }
  }

  /** A comparable class with a subclass. */
  @SuppressWarnings("PMD.OverrideBothEqualsAndHashCodeOnComparable") // test input
  public static class Parent implements Comparable<Parent> {
    @Override
    public int compareTo(Parent other) {
      return 0;
    }
  }

  /** A subclass of a comparable class, so it is comparable too. */
  public static class Child extends Parent {}

  /** A class that a generated test cannot name. */
  @SuppressWarnings("PMD.OverrideBothEqualsAndHashCodeOnComparable") // test input
  private static class Hidden implements Comparable<Hidden> {
    @Override
    public int compareTo(Hidden other) {
      return 0;
    }
  }

  /** An ordering of a type that a generated test cannot name. */
  public static class HiddenOrder implements java.util.Comparator<Hidden> {
    @Override
    public int compare(Hidden o1, Hidden o2) {
      return 0;
    }
  }

  /** A class that is comparable to a type that a generated test cannot name. */
  @SuppressWarnings("PMD.OverrideBothEqualsAndHashCodeOnComparable") // test input
  public static class HiddenComparable implements Comparable<Hidden> {
    @Override
    public int compareTo(Hidden other) {
      return 0;
    }
  }

  /** A field whose type is a comparator with a wildcard type argument. */
  public static java.util.Comparator<? super Thread> superThreadComparator;

  /**
   * Returns the given classes and their supertypes.
   *
   * @param classes classes
   * @return the types of {@code classes} and their supertypes
   */
  private static Set<Type> typesFor(Class<?>... classes) {
    Set<Type> result = new LinkedHashSet<>();
    for (Class<?> c : classes) {
      result.addAll(ClassOrInterfaceType.forClass(c).getSupertypesInclusive());
    }
    return result;
  }

  /** How many times to instantiate each constructor, since instantiation is random. */
  private static final int TRIALS = 50;

  /**
   * Returns input types that contain some types that implement Comparable and some that do not.
   *
   * @return a set of input types, closed under supertypes
   */
  private static Set<Type> inputTypes() {
    Set<Type> result = new LinkedHashSet<>();
    for (Class<?> c :
        new Class<?>[] {
          String.class, Thread.class, BitSet.class, MyStringComparator.class, ThreadStringMap.class
        }) {
      result.addAll(ClassOrInterfaceType.forClass(c).getSupertypesInclusive());
    }
    return result;
  }

  /**
   * Instantiates {@code constructor} {@link #TRIALS} times, from the input types of {@link
   * #inputTypes()}, and asserts that each instantiation succeeds and that its type argument at
   * {@code index} is {@code expected}.
   *
   * @param constructor a constructor of a generic class
   * @param index the index of the ordered type parameter
   * @param expected the only type that can instantiate the ordered type parameter
   */
  private static void checkOrderedTypeArgument(
      TypedClassOperation constructor, int index, Type expected) {
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes());
    for (int i = 0; i < TRIALS; i++) {
      TypedClassOperation instantiated = instantiator.instantiate(constructor);
      assertNotNull("instantiation of " + constructor, instantiated);
      InstantiatedType outputType = (InstantiatedType) instantiated.getOutputType();
      ReferenceArgument typeArgument = (ReferenceArgument) outputType.getTypeArguments().get(index);
      assertEquals(outputType.toString(), expected, typeArgument.getReferenceType());
    }
  }

  @Test
  public void testTreeSet() throws NoSuchMethodException {
    checkOrderedTypeArgument(
        TypedOperation.forConstructor(TreeSet.class.getConstructor()), 0, JavaTypes.STRING_TYPE);
  }

  @Test
  public void testTreeMap() throws NoSuchMethodException {
    checkOrderedTypeArgument(
        TypedOperation.forConstructor(TreeMap.class.getConstructor()), 0, JavaTypes.STRING_TYPE);
  }

  @Test
  public void testUserDefinedComparator() throws NoSuchMethodException {
    checkOrderedTypeArgument(
        TypedOperation.forConstructor(MyOrderedMap.class.getConstructor()),
        1,
        JavaTypes.STRING_TYPE);
    checkOrderedTypeArgument(
        TypedOperation.forConstructor(MyOrderedMap.class.getConstructor(MyComparator.class)),
        1,
        JavaTypes.STRING_TYPE);
  }

  @Test
  public void testSubclassOfOrderedClass() throws NoSuchMethodException {
    checkOrderedTypeArgument(
        TypedOperation.forConstructor(MyTreeSet.class.getConstructor()), 0, JavaTypes.STRING_TYPE);
  }

  @Test
  public void testSortedTypeOrdersSecondParameter() throws NoSuchMethodException {
    checkOrderedTypeArgument(
        TypedOperation.forConstructor(MySortedMap.class.getConstructor(MySortedMap.class)),
        1,
        JavaTypes.STRING_TYPE);
  }

  /**
   * A comparator argument that orders a type parameter other than the ordered one does not
   * determine the ordered type argument, so the ordered type argument is comparable.
   */
  @Test
  public void testComparatorForOtherTypeParameter() throws NoSuchMethodException {
    Set<Type> inputTypes = inputTypes();
    inputTypes.addAll(
        ClassOrInterfaceType.forClass(MyThreadComparator.class).getSupertypesInclusive());
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation constructor =
        TypedOperation.forConstructor(
            MismatchedComparatorSet.class.getConstructor(MyComparator.class, int.class));
    // Instantiation can fail, as when there is no comparator input type for the type chosen for V.
    boolean someInstantiation = false;
    for (int i = 0; i < TRIALS; i++) {
      TypedClassOperation instantiated = instantiator.instantiate(constructor);
      if (instantiated == null) {
        continue;
      }
      someInstantiation = true;
      InstantiatedType outputType = (InstantiatedType) instantiated.getOutputType();
      ReferenceArgument typeArgument = (ReferenceArgument) outputType.getTypeArguments().get(0);
      assertEquals(outputType.toString(), JavaTypes.STRING_TYPE, typeArgument.getReferenceType());
    }
    assertTrue("no instantiation of " + constructor, someInstantiation);
  }

  /**
   * The instantiation of an ordered class satisfies the bound of its ordered type parameter that
   * mentions another type parameter.
   */
  @Test
  public void testOrderedParameterBoundedByOtherParameter() throws NoSuchMethodException {
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes());
    TypedClassOperation constructor =
        TypedOperation.forConstructor(BoundedTreeSet.class.getConstructor());
    boolean someInstantiation = false;
    for (int i = 0; i < TRIALS; i++) {
      TypedClassOperation instantiated = instantiator.instantiate(constructor);
      if (instantiated == null) {
        continue;
      }
      someInstantiation = true;
      InstantiatedType outputType = (InstantiatedType) instantiated.getOutputType();
      Type k = ((ReferenceArgument) outputType.getTypeArguments().get(0)).getReferenceType();
      Type v = ((ReferenceArgument) outputType.getTypeArguments().get(1)).getReferenceType();
      assertTrue(outputType.toString(), k.isSubtypeOfOrEqualTo(v));
    }
    assertTrue("no instantiation of " + constructor, someInstantiation);
  }

  /**
   * Instantiates the given constructor many times with the given input types, and returns the type
   * arguments of the output type of each successful instantiation.
   *
   * @param constructor a constructor of a generic class
   * @param inputTypes the input types
   * @return the type arguments of the output type of each successful instantiation
   */
  private static List<List<Type>> instantiatedTypeArguments(
      TypedClassOperation constructor, Set<Type> inputTypes) {
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    List<List<Type>> result = new ArrayList<>();
    for (int i = 0; i < TRIALS; i++) {
      TypedClassOperation instantiated = instantiator.instantiate(constructor);
      if (instantiated == null) {
        continue;
      }
      List<Type> typeArguments = new ArrayList<>();
      for (TypeArgument argument :
          ((InstantiatedType) instantiated.getOutputType()).getTypeArguments()) {
        typeArguments.add(((ReferenceArgument) argument).getReferenceType());
      }
      result.add(typeArguments);
    }
    return result;
  }

  /**
   * When an input type for a copy constructor's sorted-map parameter supplies the ordered type
   * argument, it also supplies the other type argument, so that the input type can be passed to the
   * constructor.
   */
  @Test
  public void testCopyConstructorKeepsOtherTypeArgument() throws NoSuchMethodException {
    Set<Type> inputTypes = inputTypes();
    inputTypes.addAll(
        ClassOrInterfaceType.forClass(StringThreadMap.class).getSupertypesInclusive());
    TypedClassOperation constructor =
        TypedOperation.forConstructor(CopyingSortedMap.class.getConstructor(MySortedMap.class));
    ReferenceType threadType = ReferenceType.forClass(Thread.class);
    boolean threadKey = false;
    for (List<Type> typeArguments : instantiatedTypeArguments(constructor, inputTypes)) {
      // Thread is not comparable, so it can be the key type only if StringThreadMap supplied it.
      if (typeArguments.get(1).equals(threadType)) {
        threadKey = true;
        assertEquals(typeArguments.toString(), JavaTypes.STRING_TYPE, typeArguments.get(0));
      }
    }
    assertTrue("no instantiation of " + constructor + " with key type Thread", threadKey);
  }

  /**
   * When an input type for a sorted-map parameter supplies the ordered type argument, it also
   * supplies the type parameters within the other type argument: {@code
   * MySortedMap<List<String>,Thread>} supplies {@code Thread} for {@code K} and {@code String} for
   * {@code V} in {@code MySortedMap<List<V>,K>}.
   */
  @Test
  public void testOrderingInputBindsNestedTypeArgument() throws NoSuchMethodException {
    // String is not an input type, so only the nested type argument List<String> can supply it.
    Set<Type> inputTypes = typesFor(BitSet.class, StringListThreadMap.class);
    TypedClassOperation constructor =
        TypedOperation.forConstructor(NestedValueCopySet.class.getConstructor(MySortedMap.class));
    ReferenceType threadType = ReferenceType.forClass(Thread.class);
    boolean threadElement = false;
    for (List<Type> typeArguments : instantiatedTypeArguments(constructor, inputTypes)) {
      // Thread is not comparable, so it can be the element type only if StringListThreadMap
      // supplied it.
      if (typeArguments.get(0).equals(threadType)) {
        threadElement = true;
        assertEquals(typeArguments.toString(), JavaTypes.STRING_TYPE, typeArguments.get(1));
      }
    }
    assertTrue("no instantiation of " + constructor + " with element type Thread", threadElement);
  }

  /** A comparator interface whose type parameter has a bound orders a type parameter. */
  @Test
  public void testBoundedComparatorInterface() throws NoSuchMethodException {
    Set<Type> inputTypes = inputTypes();
    inputTypes.addAll(
        ClassOrInterfaceType.forClass(AtomicIntegerOrder.class).getSupertypesInclusive());
    TypedClassOperation constructor =
        TypedOperation.forConstructor(NumberTreeSet.class.getConstructor(NumberOrder.class));
    // No input type is a comparable Number, so only the comparator can supply the type argument.
    List<List<Type>> instantiations = instantiatedTypeArguments(constructor, inputTypes);
    assertTrue("no instantiation of " + constructor, !instantiations.isEmpty());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(ReferenceType.forClass(AtomicInteger.class), typeArguments.get(0));
    }
  }

  /**
   * A {@code NavigableSet} parameter orders a type parameter, though {@code NavigableSet} inherits
   * its {@code comparator()} method.
   */
  @Test
  public void testInheritedComparatorMethod() throws NoSuchMethodException {
    Set<Type> inputTypes = inputTypes();
    inputTypes.addAll(ClassOrInterfaceType.forClass(ThreadTreeSet.class).getSupertypesInclusive());
    TypedClassOperation constructor =
        TypedOperation.forConstructor(CopyingNavigableSet.class.getConstructor(NavigableSet.class));
    ReferenceType threadType = ReferenceType.forClass(Thread.class);
    boolean threadElement = false;
    for (List<Type> typeArguments : instantiatedTypeArguments(constructor, inputTypes)) {
      // Thread is not comparable, so it can be the element type only if ThreadTreeSet supplied it.
      if (typeArguments.get(0).equals(threadType)) {
        threadElement = true;
      }
    }
    assertTrue("no instantiation of " + constructor + " with element type Thread", threadElement);
  }

  /**
   * A comparator constructor for a different type parameter does not override the type parameter
   * that the superclass orders.
   */
  @Test
  public void testLocalComparatorDoesNotOverrideInheritedOrder() throws NoSuchMethodException {
    checkOrderedTypeArgument(
        TypedOperation.forConstructor(MixedTreeSet.class.getConstructor()),
        0,
        JavaTypes.STRING_TYPE);
  }

  /**
   * An interface whose inherited {@code compare} method compares a type other than its type
   * parameter, such as {@code StringOrder<T> extends Comparator<String>}, does not order its type
   * argument.
   */
  @Test
  public void testComparatorOfOtherTypeIsNotOrdering() throws NoSuchMethodException {
    Set<Type> inputTypes = inputTypes();
    inputTypes.addAll(
        ClassOrInterfaceType.forClass(ThreadStringOrder.class).getSupertypesInclusive());
    TypedClassOperation constructor =
        TypedOperation.forConstructor(LabeledTreeSet.class.getConstructor(StringOrder.class));
    List<List<Type>> instantiations = instantiatedTypeArguments(constructor, inputTypes);
    assertTrue("no instantiation of " + constructor, !instantiations.isEmpty());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(JavaTypes.STRING_TYPE, typeArguments.get(0));
    }
  }

  /**
   * If the substitution from one ordering input type cannot be completed, the instantiation tries
   * the other ordering input types.
   */
  @Test
  public void testRetryOrderingCandidates() throws NoSuchMethodException {
    Set<Type> inputTypes = inputTypes();
    inputTypes.addAll(ClassOrInterfaceType.forClass(MyThreadOrder.class).getSupertypesInclusive());
    inputTypes.addAll(
        ClassOrInterfaceType.forClass(AtomicIntegerComparator.class).getSupertypesInclusive());
    inputTypes.addAll(ClassOrInterfaceType.forClass(AtomicInteger.class).getSupertypesInclusive());
    TypeInstantiator instantiator = new TypeInstantiator(inputTypes);
    TypedClassOperation constructor =
        TypedOperation.forConstructor(
            ChainedBoundTreeSet.class.getConstructor(java.util.Comparator.class));
    for (int i = 0; i < TRIALS; i++) {
      TypedClassOperation instantiated = instantiator.instantiate(constructor);
      assertNotNull("instantiation of " + constructor, instantiated);
      InstantiatedType outputType = (InstantiatedType) instantiated.getOutputType();
      ReferenceArgument typeArgument = (ReferenceArgument) outputType.getTypeArguments().get(0);
      assertEquals(
          outputType.toString(),
          ReferenceType.forClass(AtomicInteger.class),
          typeArgument.getReferenceType());
    }
  }

  /**
   * An ordering input type supplies the ordered type argument only if it matches the fixed type
   * arguments of the formal parameter type {@code MySortedMap<String,K>}: {@code
   * MySortedMap<Thread,BitSet>} is not a {@code MySortedMap<String,BitSet>}, but {@code
   * MySortedMap<String,Thread>} matches {@code MySortedMap<String,K>} with {@code K=Thread}.
   */
  @Test
  public void testOrderingInputMatchesFixedTypeArgument() throws NoSuchMethodException {
    Set<Type> inputTypes = inputTypes();
    inputTypes.addAll(
        ClassOrInterfaceType.forClass(ThreadBitSetMap.class).getSupertypesInclusive());
    inputTypes.addAll(
        ClassOrInterfaceType.forClass(StringThreadMap.class).getSupertypesInclusive());
    TypedClassOperation constructor =
        TypedOperation.forConstructor(FixedValueCopySet.class.getConstructor(MySortedMap.class));
    ReferenceType threadType = ReferenceType.forClass(Thread.class);
    List<List<Type>> instantiations = instantiatedTypeArguments(constructor, inputTypes);
    assertTrue("no instantiation of " + constructor, !instantiations.isEmpty());
    boolean threadElement = false;
    for (List<Type> typeArguments : instantiations) {
      // Thread is not comparable, so it can be the element type only if StringThreadMap supplied
      // it.  ThreadBitSetMap cannot supply BitSet, and ThreadStringMap's String is also the natural
      // choice.
      Type elementType = typeArguments.get(0);
      if (elementType.equals(threadType)) {
        threadElement = true;
      } else {
        assertEquals(JavaTypes.STRING_TYPE, elementType);
      }
    }
    assertTrue("StringThreadMap never supplied the element type", threadElement);
  }

  /**
   * If no input type can be passed for the comparator of the natural choice, the instantiation uses
   * the type that an input comparator orders.
   */
  @Test
  public void testNaturalChoiceWithoutComparatorUsesOrdering() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(
            ComparatorOrderSet.class.getConstructor(java.util.Comparator.class));
    List<List<Type>> instantiations =
        instantiatedTypeArguments(constructor, typesFor(String.class, MyThreadOrder.class));
    assertEquals(TRIALS, instantiations.size());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(ReferenceType.forClass(Thread.class), typeArguments.get(0));
    }
  }

  /**
   * Completing an ordering choice considers the bounds that relate the other type parameters to the
   * ordered one: for {@code <K extends V, V extends Number>} and {@code K=AtomicInteger}, {@code V}
   * is a supertype of {@code AtomicInteger}.
   */
  @Test
  public void testOrderingCompletionRespectsDependentBounds() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(
            ChainedBoundTreeSet.class.getConstructor(java.util.Comparator.class));
    List<List<Type>> instantiations =
        instantiatedTypeArguments(
            constructor,
            typesFor(AtomicIntegerComparator.class, java.util.concurrent.atomic.DoubleAdder.class));
    assertEquals(TRIALS, instantiations.size());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(ReferenceType.forClass(AtomicInteger.class), typeArguments.get(0));
      assertTrue(
          typeArguments.toString(),
          typeArguments.get(0).isSubtypeOfOrEqualTo(typeArguments.get(1)));
    }
  }

  /**
   * A contravariant comparator, such as a {@code Comparator<Number>} for a formal parameter {@code
   * Comparator<? super T>}, can order a subtype of its type argument that satisfies the bound of
   * {@code T}.
   */
  @Test
  public void testContravariantComparatorOrdersSubtype() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(
            RunnableTreeSet.class.getConstructor(java.util.Comparator.class));
    // Number does not satisfy the bound Runnable, and no Runnable input type is comparable.  An
    // instantiation that does not use the comparator could choose Thread, which the comparator
    // cannot order.
    List<List<Type>> instantiations =
        instantiatedTypeArguments(
            constructor,
            typesFor(String.class, Thread.class, RunnableNumber.class, NumberComparator.class));
    assertEquals(TRIALS, instantiations.size());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(ReferenceType.forClass(RunnableNumber.class), typeArguments.get(0));
    }
  }

  /**
   * If no type that satisfies the bound of the ordered type parameter is comparable or has an
   * ordering argument, the instantiation chooses a type as for any other generic class. Here, the
   * only {@code Runnable} input type is {@code Thread}, which is not comparable, and no input type
   * is a comparator.
   */
  @Test
  public void testNoOrderedChoice() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(NaturalRunnableTreeSet.class.getConstructor());
    List<List<Type>> instantiations =
        instantiatedTypeArguments(constructor, typesFor(String.class, Thread.class));
    assertEquals(TRIALS, instantiations.size());
    ReferenceType runnableType = ReferenceType.forClass(Runnable.class);
    for (List<Type> typeArguments : instantiations) {
      assertTrue(typeArguments.toString(), typeArguments.get(0).isSubtypeOfOrEqualTo(runnableType));
    }
  }

  /**
   * If a comparable choice cannot be completed, the instantiation tries other comparable types.
   * Here, {@code String} cannot be completed, because it is not a {@code Number}. {@code Integer}
   * is a comparable choice only as the type argument of the input type {@code Comparable<Integer>}:
   * it is not an input type, so an instantiation that does not retry, but instantiates the class as
   * for any other generic class, chooses {@code Number} instead.
   */
  @Test
  public void testRetryComparableCandidates() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(ChainedBoundNaturalTreeSet.class.getConstructor());
    Set<Type> inputTypes = typesFor(String.class, Number.class);
    inputTypes.add(JavaTypes.COMPARABLE_TYPE.instantiate(ReferenceType.forClass(Integer.class)));
    List<List<Type>> instantiations = instantiatedTypeArguments(constructor, inputTypes);
    assertEquals(TRIALS, instantiations.size());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(ReferenceType.forClass(Integer.class), typeArguments.get(0));
    }
  }

  /**
   * A comparator whose type argument merely contains the ordered type parameter, such as {@code
   * Comparator<? super List<E>>}, does not order it, so the element type is comparable.
   */
  @Test
  public void testComparatorOfContainingTypeIsNotOrdering() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(
            ListComparatorSet.class.getConstructor(java.util.Comparator.class));
    List<List<Type>> instantiations =
        instantiatedTypeArguments(
            constructor, typesFor(String.class, Thread.class, ObjectComparator.class));
    assertTrue("no instantiation of " + constructor, !instantiations.isEmpty());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(JavaTypes.STRING_TYPE, typeArguments.get(0));
    }
  }

  /**
   * An ordering input type supplies the ordered type argument only if it matches a wildcard type
   * argument of the formal parameter type: {@code MySortedMap<String,Thread>} is not a {@code
   * MySortedMap<? extends Number,Thread>}, but {@code MySortedMap<Integer,BitSet>} is a {@code
   * MySortedMap<? extends Number,BitSet>}. No input type can be passed for the formal parameter
   * type of the natural choice, {@code MySortedMap<? extends Number,String>}, so every
   * instantiation uses {@code IntegerBitSetMap}.
   */
  @Test
  public void testOrderingInputMatchesWildcardTypeArgument() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(NumberValueCopySet.class.getConstructor(MySortedMap.class));
    TypeInstantiator instantiator =
        new TypeInstantiator(typesFor(String.class, StringThreadMap.class, IntegerBitSetMap.class));
    Type integerBitSetMap = ClassOrInterfaceType.forClass(IntegerBitSetMap.class);
    for (int i = 0; i < TRIALS; i++) {
      TypedClassOperation instantiated = instantiator.instantiate(constructor);
      assertNotNull("instantiation of " + constructor, instantiated);
      InstantiatedType outputType = (InstantiatedType) instantiated.getOutputType();
      assertEquals(
          outputType.toString(),
          ReferenceType.forClass(BitSet.class),
          ((ReferenceArgument) outputType.getTypeArguments().get(0)).getReferenceType());
      Type formal = instantiated.getInputTypes().get(0);
      assertTrue(formal.toString(), formal.isAssignableFrom(integerBitSetMap));
    }
  }

  /**
   * An ordering input type supplies the ordered type argument only if some input type can be passed
   * for the completed formal parameter type: {@code TaggedOrder<Integer,Thread>} yields {@code
   * E=Thread}, but it cannot be passed for {@code TaggedOrder<String,Thread>}.
   */
  @Test
  public void testOrderingInputMustSupplyCompletedFormal() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(TaggedOrderSet.class.getConstructor(TaggedOrder.class));
    List<List<Type>> instantiations =
        instantiatedTypeArguments(
            constructor,
            typesFor(String.class, IntegerTaggedThreadOrder.class, BitSetTaggedOrder.class));
    assertEquals(TRIALS, instantiations.size());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(ReferenceType.forClass(BitSet.class), typeArguments.get(0));
    }
  }

  /**
   * A comparable choice is one for which an input type can be passed for each formal parameter
   * type, if there is such a choice. {@code Child} and {@code Parent} are both comparable, but only
   * {@code Collection<Parent>} can be passed to {@code TreeSet(Collection<? extends E>)}.
   */
  @Test
  public void testComparableChoiceMustSupplyFormals() throws NoSuchMethodException {
    Set<Type> inputTypes = typesFor(Child.class);
    inputTypes.addAll(
        GenericClassType.forClass(java.util.Collection.class)
            .instantiate(ReferenceType.forClass(Parent.class))
            .getSupertypesInclusive());
    TypedClassOperation constructor =
        TypedOperation.forConstructor(TreeSet.class.getConstructor(java.util.Collection.class));
    List<List<Type>> instantiations = instantiatedTypeArguments(constructor, inputTypes);
    assertEquals(TRIALS, instantiations.size());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(ReferenceType.forClass(Parent.class), typeArguments.get(0));
    }
  }

  /**
   * An ordering input type whose class declares its type parameters in a different order than the
   * class of the formal parameter type supplies the type arguments of its supertype: {@code
   * FlippedSortedMap<Thread,String>} is a {@code MySortedMap<String,Thread>}.
   */
  @Test
  public void testOrderingInputSubclassWithReorderedTypeParameters() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(CopyingSortedMap.class.getConstructor(MySortedMap.class));
    List<List<Type>> instantiations =
        instantiatedTypeArguments(
            constructor, typesFor(String.class, ThreadStringFlippedMap.class));
    assertTrue("no instantiation of " + constructor, !instantiations.isEmpty());
    for (List<Type> typeArguments : instantiations) {
      // CopyingSortedMap<V,K>
      assertEquals(typeArguments.toString(), JavaTypes.STRING_TYPE, typeArguments.get(0));
      assertEquals(
          typeArguments.toString(), ReferenceType.forClass(Thread.class), typeArguments.get(1));
    }
  }

  /**
   * An ordering input type of a member type of a generic class also supplies the type arguments of
   * its enclosing type: {@code Owner<String>.Source<Thread>} supplies {@code Thread} for {@code K}
   * and {@code String} for {@code V} in {@code Owner<V>.Source<K>}.
   */
  @Test
  public void testOrderingInputBindsEnclosingTypeArgument() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(MemberSourceCopySet.class.getConstructor(Owner.Source.class));
    Set<Type> inputTypes =
        typesFor(String.class, BitSet.class, Thread.class, Owner.StringOwner.ThreadSource.class);
    ReferenceType threadType = ReferenceType.forClass(Thread.class);
    boolean threadElement = false;
    for (List<Type> typeArguments : instantiatedTypeArguments(constructor, inputTypes)) {
      // Thread is not comparable, so it can be the element type only if the source supplied it.
      if (typeArguments.get(0).equals(threadType)) {
        threadElement = true;
        assertEquals(typeArguments.toString(), JavaTypes.STRING_TYPE, typeArguments.get(1));
      }
    }
    assertTrue("no instantiation of " + constructor + " with element type Thread", threadElement);
  }

  /**
   * A class that implements {@code SortedSet} but has no comparator constructor orders its element
   * type naturally, even if the element type is not its first type parameter.
   */
  @Test
  public void testSortedSetWithoutComparatorConstructor() throws NoSuchMethodException {
    checkOrderedTypeArgument(
        TypedOperation.forConstructor(DelegatingSortedSet.class.getConstructor()),
        1,
        JavaTypes.STRING_TYPE);
  }

  /**
   * The inherited {@code SortedSet.comparator()} contract determines the ordered type parameter,
   * not a constructor that takes a comparator for a different type parameter.
   */
  @Test
  public void testInheritedOrderingContractOverridesComparatorConstructor()
      throws NoSuchMethodException {
    checkOrderedTypeArgument(
        TypedOperation.forConstructor(LabeledSortedSet.class.getConstructor()),
        0,
        JavaTypes.STRING_TYPE);
  }

  /**
   * If one choice for the value type of a sorted-map argument does not let the map be passed, the
   * instantiation tries another: for {@code TreeMap(SortedMap<K, ? extends V>)} and a {@code
   * SortedMap<Thread,Integer>}, {@code V} cannot be {@code Thread} but can be {@code Object}.
   */
  @Test
  public void testOrderingInputRetriesValueType() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(TreeMap.class.getConstructor(java.util.SortedMap.class));
    // No input type is comparable, so only the map can supply the key type.
    List<List<Type>> instantiations =
        instantiatedTypeArguments(constructor, typesFor(Thread.class, ThreadIntegerTreeMap.class));
    assertEquals(TRIALS, instantiations.size());
    ReferenceType integerType = ReferenceType.forClass(Integer.class);
    for (List<Type> typeArguments : instantiations) {
      assertEquals(
          typeArguments.toString(), ReferenceType.forClass(Thread.class), typeArguments.get(0));
      assertTrue(typeArguments.toString(), integerType.isSubtypeOfOrEqualTo(typeArguments.get(1)));
    }
  }

  /**
   * The inherited {@code SortedSet.comparator()} contract determines the ordered type parameter,
   * even if the class overrides {@code comparator()} with a return type that is a class.
   */
  @Test
  public void testCovariantComparatorMethod() throws NoSuchMethodException {
    checkOrderedTypeArgument(
        TypedOperation.forConstructor(CovariantComparatorSortedSet.class.getConstructor()),
        1,
        JavaTypes.STRING_TYPE);
  }

  /**
   * Overloaded constructors that take comparators for different type parameters order the type
   * parameter that the selected constructor's comparator compares.
   */
  @Test
  public void testOverloadedComparatorConstructors() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(PairStore.class.getConstructor(MyComparator.class));
    List<List<Type>> instantiations =
        instantiatedTypeArguments(constructor, typesFor(Thread.class, MyThreadComparator.class));
    assertEquals(TRIALS, instantiations.size());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(ReferenceType.forClass(Thread.class), typeArguments.get(1));
    }
  }

  /**
   * A covariant comparator, {@code Comparator<? extends E>}, does not order {@code E}, so the
   * element type is comparable.
   */
  @Test
  public void testCovariantComparatorIsNotOrdering() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(
            CovariantComparatorLabelSet.class.getConstructor(java.util.Comparator.class));
    List<List<Type>> instantiations =
        instantiatedTypeArguments(
            constructor,
            typesFor(String.class, Thread.class, MyThreadOrder.class, MyStringOrder.class));
    assertTrue("no instantiation of " + constructor, !instantiations.isEmpty());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(JavaTypes.STRING_TYPE, typeArguments.get(0));
    }
  }

  /**
   * An input type whose class merely has a constructor that takes a comparator, but no {@code
   * comparator()} method, does not supply the ordered type argument.
   */
  @Test
  public void testComparatorConstructorOfInputIsNotOrdering() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(LabelMetadataSet.class.getConstructor(Label.class));
    List<List<Type>> instantiations =
        instantiatedTypeArguments(constructor, typesFor(String.class, ThreadLabel.class));
    assertTrue("no instantiation of " + constructor, !instantiations.isEmpty());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(JavaTypes.STRING_TYPE, typeArguments.get(0));
    }
  }

  /**
   * An ordering input type supplies the ordered type argument only if it also satisfies the bounds
   * of the constructor's type parameters: {@code MySortedMap<String,Thread>} cannot be passed for
   * {@code MySortedMap<X,K>} where {@code X extends Number}, but {@code
   * MySortedMap<Integer,BitSet>} can.
   */
  @Test
  public void testOrderingInputSatisfiesConstructorBounds() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(BoundedValueCopySet.class.getConstructor(MySortedMap.class));
    List<List<Type>> instantiations =
        instantiatedTypeArguments(
            constructor, typesFor(StringThreadMap.class, IntegerBitSetMap.class));
    assertEquals(TRIALS, instantiations.size());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(ReferenceType.forClass(BitSet.class), typeArguments.get(0));
    }
  }

  /**
   * The type argument of an input type {@code Comparable<T>} is a comparable choice for the ordered
   * type parameter, even if {@code T} itself is not an input type.
   */
  @Test
  public void testComparableTypeArgumentIsCandidate() throws NoSuchMethodException {
    Set<Type> inputTypes = new LinkedHashSet<>();
    inputTypes.add(JavaTypes.OBJECT_TYPE);
    inputTypes.add(JavaTypes.COMPARABLE_TYPE.instantiate(JavaTypes.STRING_TYPE));
    inputTypes.addAll(
        GenericClassType.forClass(java.util.Collection.class)
            .instantiate(JavaTypes.STRING_TYPE)
            .getSupertypesInclusive());
    TypedClassOperation constructor =
        TypedOperation.forConstructor(TreeSet.class.getConstructor(java.util.Collection.class));
    List<List<Type>> instantiations = instantiatedTypeArguments(constructor, inputTypes);
    assertTrue("no instantiation of " + constructor, !instantiations.isEmpty());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(JavaTypes.STRING_TYPE, typeArguments.get(0));
    }
  }

  /**
   * Returns true if some instantiation of the given constructor, with the given input types,
   * instantiates the type parameter at the given index with the given type.
   *
   * @param constructor a constructor of a generic class
   * @param inputTypes the input types
   * @param index the index of a type parameter of the class
   * @param expected a type
   * @return true if some instantiation instantiates the type parameter at {@code index} with {@code
   *     expected}
   */
  private static boolean someInstantiationHas(
      TypedClassOperation constructor, Set<Type> inputTypes, int index, Type expected) {
    for (List<Type> typeArguments : instantiatedTypeArguments(constructor, inputTypes)) {
      if (typeArguments.get(index).equals(expected)) {
        return true;
      }
    }
    return false;
  }

  /**
   * The instantiation of a constructor of an ordered class sometimes reuses an input type that
   * instantiates the class, as the instantiation of a constructor of any other generic class does,
   * so that the new object can be passed wherever that input type is needed. Here, {@code Thread}
   * is not an input type, so only reuse of the input type {@code TreeMap<String,Thread>} chooses
   * {@code Thread} for the value type.
   */
  @Test
  public void testReuseOrderableInputType() throws NoSuchMethodException {
    Set<Type> inputTypes = typesFor(String.class);
    inputTypes.addAll(
        GenericClassType.forClass(TreeMap.class)
            .instantiate(JavaTypes.STRING_TYPE, ReferenceType.forClass(Thread.class))
            .getSupertypesInclusive());
    TypedClassOperation constructor = TypedOperation.forConstructor(TreeMap.class.getConstructor());
    assertTrue(
        "no reuse of TreeMap<String,Thread>",
        someInstantiationHas(constructor, inputTypes, 1, ReferenceType.forClass(Thread.class)));
  }

  /**
   * The instantiation of a constructor of an ordered class does not reuse an input type whose
   * ordered type argument has no ordering. Here, {@code Thread} is not comparable, and the
   * constructor takes no comparator.
   */
  @Test
  public void testNoReuseOfUnorderableInputType() throws NoSuchMethodException {
    Set<Type> inputTypes = typesFor(String.class);
    inputTypes.addAll(
        GenericClassType.forClass(TreeMap.class)
            .instantiate(ReferenceType.forClass(Thread.class), JavaTypes.STRING_TYPE)
            .getSupertypesInclusive());
    TypedClassOperation constructor = TypedOperation.forConstructor(TreeMap.class.getConstructor());
    List<List<Type>> instantiations = instantiatedTypeArguments(constructor, inputTypes);
    assertEquals(TRIALS, instantiations.size());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(JavaTypes.STRING_TYPE, typeArguments.get(0));
    }
  }

  /**
   * A member class can order a type parameter of its enclosing class, either as a subclass of an
   * ordered class or with a method {@code comparator()}.
   */
  @Test
  public void testMemberClassOrdersEnclosingTypeParameter() throws NoSuchMethodException {
    for (Class<?> c : new Class<?>[] {Owner.SortedView.class, Owner.OrderedView.class}) {
      TypedClassOperation constructor =
          TypedOperation.forConstructor(c.getConstructor(Owner.class));
      TypeInstantiator instantiator = new TypeInstantiator(inputTypes());
      for (int i = 0; i < TRIALS; i++) {
        TypedClassOperation instantiated = instantiator.instantiate(constructor);
        assertNotNull("instantiation of " + constructor, instantiated);
        ClassOrInterfaceType outputType = (ClassOrInterfaceType) instantiated.getOutputType();
        ClassOrInterfaceType enclosingType = outputType.getEnclosingType();
        assertNotNull(outputType.toString(), enclosingType);
        // String is the only comparable input type.
        assertEquals(
            outputType.toString(),
            JavaTypes.STRING_TYPE,
            ((ReferenceArgument) enclosingType.getTypeArguments().get(0)).getReferenceType());
      }
    }
  }

  /** A subinterface of {@code Comparator} with a default {@code compare} method is an ordering. */
  @Test
  public void testComparatorSubinterfaceWithDefaultCompare() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(DefaultOrderSet.class.getConstructor(DefaultOrder.class));
    assertTrue(
        someInstantiationHas(
            constructor,
            typesFor(String.class, ThreadDefaultOrder.class),
            0,
            ReferenceType.forClass(Thread.class)));
  }

  /**
   * An interface whose inherited {@code compare} method declares two type variables, both of which
   * the interface instantiates with its own type parameter, is an ordering.
   */
  @Test
  public void testInheritedCompareWithTwoTypeVariables() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(SameOrderSet.class.getConstructor(SameOrder.class));
    assertTrue(
        someInstantiationHas(
            constructor,
            typesFor(String.class, ThreadSameOrder.class),
            0,
            ReferenceType.forClass(Thread.class)));
  }

  /**
   * A comparator interface whose compared type parameter is not its first, {@code TaggedOrder<L,T>
   * extends Comparator<T>}, is an ordering.
   */
  @Test
  public void testComparatorSubinterfaceWithTwoTypeParameters() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(TaggedOrderSet.class.getConstructor(TaggedOrder.class));
    assertTrue(
        someInstantiationHas(
            constructor,
            typesFor(String.class, ThreadTaggedOrder.class),
            0,
            ReferenceType.forClass(Thread.class)));
  }

  /**
   * A type argument of an ordering formal parameter type other than the ordered one binds the
   * ordered type parameter, if the ordered type argument of the input type can compare it. For the
   * formal parameter type {@code TaggedOrder<E, ? super E>}, an input type {@code
   * TaggedOrder<Thread,Object>} binds {@code E} to {@code Thread}, even though {@code Thread} is
   * not an input type.
   */
  @Test
  public void testComparatorSubinterfaceBindsOrderedTypeElsewhere() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(ThreadTaggedOrderSet.class.getConstructor(TaggedOrder.class));
    Set<Type> inputTypes = typesFor(String.class, ObjectTaggedOrder.class);
    assertFalse(inputTypes.contains(ReferenceType.forClass(Thread.class)));
    assertTrue(
        someInstantiationHas(constructor, inputTypes, 0, ReferenceType.forClass(Thread.class)));
  }

  /**
   * An ordering input type whose type argument is a contravariant wildcard, {@code Comparator<?
   * super Thread>}, supplies the ordered type argument for a formal parameter type {@code
   * Comparator<? super K>}.
   */
  @Test
  public void testWildcardOrderingInput() throws NoSuchMethodException, NoSuchFieldException {
    Set<Type> inputTypes = typesFor(String.class);
    inputTypes.add(
        ClassOrInterfaceType.forType(
            OrderedTypeInstantiationTest.class.getField("superThreadComparator").getGenericType()));
    TypedClassOperation constructor =
        TypedOperation.forConstructor(TreeMap.class.getConstructor(java.util.Comparator.class));
    assertTrue(
        someInstantiationHas(constructor, inputTypes, 0, ReferenceType.forClass(Thread.class)));
  }

  /** An ordering input type does not supply a type argument that a generated test cannot name. */
  @Test
  public void testOrderingInputOfUnnameableType() throws NoSuchMethodException {
    TypedClassOperation constructor =
        TypedOperation.forConstructor(
            ComparatorOrderSet.class.getConstructor(java.util.Comparator.class));
    List<List<Type>> instantiations =
        instantiatedTypeArguments(constructor, typesFor(String.class, HiddenOrder.class));
    assertTrue("no instantiation of " + constructor, !instantiations.isEmpty());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(JavaTypes.STRING_TYPE, typeArguments.get(0));
    }
  }

  /**
   * The type argument of an input type {@code Comparable<T>} is not a comparable choice if a
   * generated test cannot name it.
   */
  @Test
  public void testComparableTypeArgumentOfUnnameableType() throws NoSuchMethodException {
    TypedClassOperation constructor = TypedOperation.forConstructor(TreeSet.class.getConstructor());
    List<List<Type>> instantiations =
        instantiatedTypeArguments(constructor, typesFor(String.class, HiddenComparable.class));
    assertTrue("no instantiation of " + constructor, !instantiations.isEmpty());
    for (List<Type> typeArguments : instantiations) {
      assertEquals(JavaTypes.STRING_TYPE, typeArguments.get(0));
    }
  }

  /** A constructor whose unordered type parameter is already instantiated can be instantiated. */
  @Test
  public void testPartiallyInstantiatedConstructor() throws NoSuchMethodException {
    TypeVariable valueParameter =
        GenericClassType.forClass(TreeMap.class).getTypeParameters().get(1);
    TypedClassOperation constructor =
        TypedOperation.forConstructor(TreeMap.class.getConstructor())
            .substitute(new Substitution(valueParameter, JavaTypes.STRING_TYPE));
    checkOrderedTypeArgument(constructor, 0, JavaTypes.STRING_TYPE);
  }
}
