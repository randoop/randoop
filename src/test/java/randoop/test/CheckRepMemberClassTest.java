package randoop.test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import randoop.CheckRep;
import randoop.DummyVisitor;
import randoop.Globals;
import randoop.condition.RandoopSpecificationError;
import randoop.contract.CheckRepContract;
import randoop.operation.TypedOperation;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.ReferenceValue;
import randoop.sequence.Sequence;
import randoop.types.TypeTuple;

/**
 * Tests that {@link ContractCheckingGenerator} checks a {@link CheckRepContract} whose input type
 * is a non-generic member class of a generic class, such as {@code Outer<T>.Inner}.
 */
public class CheckRepMemberClassTest {

  /**
   * A generic class that has a non-generic inner class.
   *
   * @param <T> a type parameter that the inner class does not use
   */
  public static class Outer<T> {
    /** An inner class whose representation invariant never holds. */
    public class Inner {
      /**
       * Returns false, as if the representation invariant of this object did not hold.
       *
       * @return false
       */
      @CheckRep
      public boolean repOk() {
        return false;
      }
    }
  }

  /** Methods whose results are values for the contract to check. */
  public static class Producers {

    /**
     * Returns an inner object of an {@code Outer<String>}.
     *
     * @return an inner object of an {@code Outer<String>}
     */
    public static Outer<String>.Inner stringInner() {
      return new Outer<String>().new Inner();
    }

    /**
     * Returns an inner object of an {@code Outer<Integer>}.
     *
     * @return an inner object of an {@code Outer<Integer>}
     */
    public static Outer<Integer>.Inner integerInner() {
      return new Outer<Integer>().new Inner();
    }

    /**
     * Returns an inner object of a raw {@code Outer}.
     *
     * @return an inner object of a raw {@code Outer}
     */
    @SuppressWarnings("rawtypes") // tests a raw type
    public static Outer.Inner rawInner() {
      return new Outer().new Inner();
    }

    /**
     * Returns an inner object of an {@code Outer<?>}.
     *
     * @return an inner object of an {@code Outer<?>}
     */
    public static Outer<?>.Inner wildcardInner() {
      return stringInner();
    }

    /**
     * Returns an inner object of an {@code Outer<List<?>>}. The wildcard is nested within a type
     * argument, so {@code T} is {@code List<?>}.
     *
     * @return an inner object of an {@code Outer<List<?>>}
     */
    public static Outer<List<?>>.Inner nestedWildcardInner() {
      return new Outer<List<?>>().new Inner();
    }

    /**
     * Returns an {@code Outer<String>}, which is not an inner object.
     *
     * @return an {@code Outer<String>}
     */
    public static Outer<String> outer() {
      return new Outer<>();
    }
  }

  /**
   * Returns a sequence that calls each method of {@link Producers} that {@code methodNames} names,
   * in order.
   *
   * @param methodNames names of methods of {@link Producers}
   * @return a sequence that calls the methods
   */
  private static Sequence sequence(String... methodNames)
      throws NoSuchMethodException, RandoopSpecificationError {
    Sequence sequence = new Sequence();
    for (String methodName : methodNames) {
      TypedOperation op = TypedOperation.forMethod(Producers.class.getMethod(methodName));
      sequence = sequence.extend(op, new ArrayList<>());
    }
    return sequence;
  }

  /**
   * Returns a new {@link ExecutableSequence} for {@code sequence}, after executing it.
   *
   * @param sequence a sequence
   * @return a new {@link ExecutableSequence} for {@code sequence}, after executing it
   */
  private static ExecutableSequence execute(Sequence sequence) throws RandoopSpecificationError {
    ExecutableSequence eseq = new ExecutableSequence(sequence);
    eseq.execute(new DummyVisitor(), new DummyCheckGenerator());
    return eseq;
  }

  /**
   * Returns the contract that checks the representation invariant of {@link Outer.Inner}.
   *
   * @return the contract that checks the representation invariant of {@link Outer.Inner}
   */
  private static CheckRepContract innerContract()
      throws NoSuchMethodException, RandoopSpecificationError {
    return new CheckRepContract(Outer.Inner.class.getMethod("repOk"));
  }

  /**
   * Tests that {@link ContractCheckingGenerator#typesMatch} matches an instantiation of {@code
   * Outer<T>.Inner}, for any type argument, including {@code List<?>}. Also tests that it does not
   * match a value of type {@code Outer<String>}, nor a value of the raw type {@code Outer.Inner},
   * nor a value of type {@code Outer<?>.Inner}, which {@link ContractCheckingGenerator#typesMatch}
   * also does not match for a generic class.
   */
  @Test
  public void testTypesMatch() throws NoSuchMethodException, RandoopSpecificationError {
    TypeTuple inputTypes = innerContract().getInputTypes();
    assertTrue(inputTypes.get(0).isGeneric());
    List<ReferenceValue> values =
        execute(
                sequence(
                    "stringInner",
                    "integerInner",
                    "outer",
                    "rawInner",
                    "wildcardInner",
                    "nestedWildcardInner"))
            .getAllValues();
    assertEquals(6, values.size());
    assertTrue(
        ContractCheckingGenerator.typesMatch(inputTypes, Collections.singletonList(values.get(0))));
    assertTrue(
        ContractCheckingGenerator.typesMatch(inputTypes, Collections.singletonList(values.get(1))));
    assertFalse(
        ContractCheckingGenerator.typesMatch(inputTypes, Collections.singletonList(values.get(2))));
    assertFalse(
        ContractCheckingGenerator.typesMatch(inputTypes, Collections.singletonList(values.get(3))));
    assertFalse(
        ContractCheckingGenerator.typesMatch(inputTypes, Collections.singletonList(values.get(4))));
    assertTrue(
        ContractCheckingGenerator.typesMatch(inputTypes, Collections.singletonList(values.get(5))));
  }

  /**
   * Tests that {@link ContractCheckingGenerator} yields a check for a value whose representation
   * invariant does not hold.
   */
  @Test
  public void testCheckRepFails() throws NoSuchMethodException, RandoopSpecificationError {
    ContractSet contracts = new ContractSet();
    contracts.add(innerContract());
    ContractCheckingGenerator gen = new ContractCheckingGenerator(contracts);
    List<String> code = new ArrayList<>();
    for (Check check : gen.generateTestChecks(execute(sequence("stringInner"))).checks()) {
      code.add(check.toCodeStringPostStatement());
    }
    assertEquals(
        Collections.singletonList(
            Globals.lineSep
                + "// Check representation invariant."
                + Globals.lineSep
                + "org.junit.Assert.assertTrue(\"Representation invariant failed: Check rep invariant"
                + " (method repOk) for inner0\", inner0.repOk());"),
        code);
  }
}
