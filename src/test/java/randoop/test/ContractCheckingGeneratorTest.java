package randoop.test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import randoop.DummyVisitor;
import randoop.condition.RandoopSpecificationError;
import randoop.contract.CompareToAntiSymmetric;
import randoop.contract.CompareToReflexive;
import randoop.contract.CompareToReturnsNormally;
import randoop.contract.ObjectContract;
import randoop.contract.SizeToArrayLength;
import randoop.operation.TypedOperation;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.ReferenceValue;
import randoop.sequence.Sequence;

/** Tests for {@link ContractCheckingGenerator}. */
public class ContractCheckingGeneratorTest {

  /** A class whose compareTo method is not reflexive and throws an exception for null. */
  public static class NotReflexive implements Comparable<NotReflexive> {
    @Override
    public int compareTo(NotReflexive other) {
      if (other == null) {
        throw new NullPointerException();
      }
      return 1;
    }
  }

  /** A class whose compareTo method throws an exception. */
  public static class CompareToThrows implements Comparable<CompareToThrows> {
    @Override
    public int compareTo(CompareToThrows other) {
      throw new IllegalStateException();
    }
  }

  /** A class that is comparable to strings but not to itself. */
  public static class ComparableToString implements Comparable<String> {
    @Override
    public int compareTo(String other) {
      return 0;
    }
  }

  /**
   * A class whose compareTo method is not reflexive. An instance of {@code
   * GenericComparable<String>} is comparable to strings but not to itself.
   *
   * @param <T> the type of the values that an instance is comparable to
   */
  public static class GenericComparable<T> implements Comparable<T> {
    @Override
    public int compareTo(T other) {
      return 1;
    }
  }

  /** Methods whose results violate a compareTo contract. */
  public static class Producers {

    /**
     * Returns a value whose compareTo method is not reflexive, as its class type.
     *
     * @return a value whose compareTo method is not reflexive
     */
    public static NotReflexive notReflexive() {
      return new NotReflexive();
    }

    /**
     * Returns a value whose compareTo method is not reflexive, as a wildcard-parameterized type.
     *
     * @return a value whose compareTo method is not reflexive
     */
    public static Comparable<?> notReflexiveWildcard() {
      return new NotReflexive();
    }

    /**
     * Returns a value whose compareTo method throws an exception, as its class type.
     *
     * @return a value whose compareTo method throws an exception
     */
    public static CompareToThrows compareToThrows() {
      return new CompareToThrows();
    }

    /**
     * Returns a value whose compareTo method throws an exception, as a wildcard-parameterized type.
     *
     * @return a value whose compareTo method throws an exception
     */
    public static Comparable<?> compareToThrowsWildcard() {
      return new CompareToThrows();
    }

    /**
     * Returns a value that is comparable to strings but not to itself.
     *
     * @return a value that is comparable to strings but not to itself
     */
    public static ComparableToString comparableToString() {
      return new ComparableToString();
    }

    /**
     * Returns a value of a generic class that is comparable to strings but not to itself.
     *
     * @return a value that is comparable to strings but not to itself
     */
    public static GenericComparable<String> genericComparableToString() {
      return new GenericComparable<>();
    }

    /**
     * Returns an empty collection, as a wildcard-parameterized type.
     *
     * @return an empty collection
     */
    public static Collection<?> wildcardCollection() {
      return new ArrayList<>();
    }

    /**
     * Returns its argument, as an {@code Object}.
     *
     * @param c a value
     * @return {@code c}
     */
    public static Object identity(Comparable<?> c) {
      return c;
    }
  }

  /**
   * Returns the values that a sequence computes, where the sequence calls each method of {@link
   * Producers} that {@code methodNames} names, in order.
   *
   * @param methodNames the names of methods of {@link Producers}
   * @return the values that the sequence computes, one per call
   */
  private static List<ReferenceValue> values(String... methodNames)
      throws NoSuchMethodException, RandoopSpecificationError {
    Sequence sequence = new Sequence();
    for (String methodName : methodNames) {
      TypedOperation op = TypedOperation.forMethod(Producers.class.getMethod(methodName));
      sequence = sequence.extend(op, new ArrayList<>());
    }
    ExecutableSequence eseq = new ExecutableSequence(sequence);
    eseq.execute(new DummyVisitor(), new DummyCheckGenerator());
    List<ReferenceValue> result = eseq.getAllValues();
    assertEquals(methodNames.length, result.size());
    return result;
  }

  /**
   * Returns the code of the checks that {@code contract} yields for a sequence that calls the
   * method of {@link Producers} named {@code methodName}.
   *
   * @param contract a contract to check
   * @param methodName the name of a method of {@link Producers}
   * @return the code of the checks, one per line
   */
  private static String checkCode(ObjectContract contract, String methodName)
      throws NoSuchMethodException, RandoopSpecificationError {
    TypedOperation op = TypedOperation.forMethod(Producers.class.getMethod(methodName));
    return checkCode(contract, new Sequence().extend(op, new ArrayList<>()));
  }

  /**
   * Returns the code of the checks that {@code contract} yields for the given sequence.
   *
   * @param contract a contract to check
   * @param sequence a sequence
   * @return the code of the checks, one per line
   */
  private static String checkCode(ObjectContract contract, Sequence sequence)
      throws RandoopSpecificationError {
    ExecutableSequence eseq = new ExecutableSequence(sequence);
    eseq.execute(new DummyVisitor(), new DummyCheckGenerator());
    ContractSet contracts = new ContractSet();
    contracts.add(contract);
    ContractCheckingGenerator gen = new ContractCheckingGenerator(contracts);
    List<String> code = new ArrayList<>();
    for (Check check : gen.generateTestChecks(eseq).checks()) {
      code.add(check.toCodeStringPostStatement());
    }
    return String.join(System.lineSeparator(), code);
  }

  /**
   * Tests that {@link ContractCheckingGenerator} checks the compareTo-reflexive contract on a value
   * whose declared type is {@code Comparable<?>}, and that the generated code casts the receiver to
   * the raw type only for such a value.
   */
  @Test
  public void testCompareToReflexive() throws NoSuchMethodException, RandoopSpecificationError {
    assertEquals(
        "org.junit.Assert.assertTrue(\"Contract failed: compareTo-reflexive on notReflexive0\","
            + " notReflexive0.compareTo(notReflexive0) == 0);",
        checkCode(CompareToReflexive.getInstance(), "notReflexive"));
    assertEquals(
        "org.junit.Assert.assertTrue(\"Contract failed: compareTo-reflexive on"
            + " wildcardComparable0\", ((java.lang.Comparable) wildcardComparable0)"
            + ".compareTo(wildcardComparable0) == 0);",
        checkCode(CompareToReflexive.getInstance(), "notReflexiveWildcard"));
  }

  /**
   * Tests that {@link ContractCheckingGenerator} checks the compareTo-returns-normally contract on
   * a value whose declared type is {@code Comparable<?>}, and that the generated code casts the
   * receiver to the raw type only for such a value.
   */
  @Test
  public void testCompareToReturnsNormally()
      throws NoSuchMethodException, RandoopSpecificationError {
    assertEquals(
        "compareToThrows0.compareTo(compareToThrows0);",
        checkCode(CompareToReturnsNormally.getInstance(), "compareToThrows"));
    assertEquals(
        "((java.lang.Comparable) wildcardComparable0).compareTo(wildcardComparable0);",
        checkCode(CompareToReturnsNormally.getInstance(), "compareToThrowsWildcard"));
  }

  /**
   * Tests that {@link ContractCheckingGenerator} does not check a compareTo contract on a value
   * that is not an instance of the type argument of its Comparable supertype. For such a value, the
   * contract code {@code x0.compareTo(x0)} would not compile.
   */
  @Test
  public void testCompareToNotComparableToItself()
      throws NoSuchMethodException, RandoopSpecificationError {
    assertEquals("", checkCode(CompareToReturnsNormally.getInstance(), "comparableToString"));
    assertEquals("", checkCode(CompareToReflexive.getInstance(), "comparableToString"));
  }

  /**
   * Tests that {@link ContractCheckingGenerator} does not check a compareTo contract on a value of
   * type {@code GenericComparable<String>}, whose Comparable supertype {@code Comparable<String>}
   * comes from a type argument of the value's type. The compareTo method of the value is not
   * reflexive, and evaluating the compareTo-reflexive contract does not throw an exception, because
   * the erasure of the parameter of compareTo is Object. The contract code {@code x0.compareTo(x0)}
   * would not compile.
   */
  @Test
  public void testCompareToGenericNotComparableToItself()
      throws NoSuchMethodException, RandoopSpecificationError {
    assertEquals("", checkCode(CompareToReflexive.getInstance(), "genericComparableToString"));
  }

  /**
   * Tests that the generated code casts the receiver of compareTo to the raw type if the variable
   * that holds the value is an alias whose declared type, {@code Object}, does not declare
   * compareTo, though the contract was checked on an alias of type {@code Comparable<?>}.
   */
  @Test
  public void testCompareToReflexiveObjectAlias()
      throws NoSuchMethodException, RandoopSpecificationError {
    Sequence sequence =
        new Sequence()
            .extend(
                TypedOperation.forMethod(Producers.class.getMethod("notReflexiveWildcard")),
                new ArrayList<>());
    sequence =
        sequence.extend(
            TypedOperation.forMethod(Producers.class.getMethod("identity", Comparable.class)),
            Collections.singletonList(sequence.getLastVariable()));
    String objName = sequence.getLastVariable().getName();
    assertEquals(
        "org.junit.Assert.assertTrue(\"Contract failed: compareTo-reflexive on "
            + objName
            + "\", ((java.lang.Comparable) "
            + objName
            + ").compareTo("
            + objName
            + ") == 0);",
        checkCode(CompareToReflexive.getInstance(), sequence));
  }

  /**
   * Tests that {@link ContractCheckingGenerator#typesMatch} rejects two values of declared type
   * {@code Comparable<?>} for a binary compareTo contract, because capture conversion binds the
   * type parameter of {@code Comparable} to a different capture variable for each value, and that
   * it accepts two values of the same class type.
   */
  @Test
  public void testTypesMatchTwoWildcardComparables()
      throws NoSuchMethodException, RandoopSpecificationError {
    assertFalse(
        ContractCheckingGenerator.typesMatch(
            CompareToAntiSymmetric.getInstance().getInputTypes(),
            values("notReflexiveWildcard", "compareToThrowsWildcard")));
    assertTrue(
        ContractCheckingGenerator.typesMatch(
            CompareToAntiSymmetric.getInstance().getInputTypes(),
            values("notReflexive", "notReflexive")));
  }

  /**
   * Tests that {@link ContractCheckingGenerator#typesMatch} accepts a value of declared type {@code
   * Collection<?>} for the contract {@link SizeToArrayLength}, whose input type is {@code
   * Collection<T>}.
   */
  @Test
  public void testTypesMatchWildcardCollection()
      throws NoSuchMethodException, RandoopSpecificationError {
    assertTrue(
        ContractCheckingGenerator.typesMatch(
            SizeToArrayLength.getInstance().getInputTypes(), values("wildcardCollection")));
  }
}
