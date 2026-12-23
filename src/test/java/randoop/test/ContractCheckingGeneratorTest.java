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
import randoop.contract.CompareToEquals;
import randoop.contract.CompareToReflexive;
import randoop.contract.CompareToReturnsNormally;
import randoop.contract.CompareToSubs;
import randoop.contract.CompareToTransitive;
import randoop.contract.EqualsReflexive;
import randoop.contract.EqualsToNullRetFalse;
import randoop.contract.ObjectContract;
import randoop.contract.SizeToArrayLength;
import randoop.operation.NonreceiverTerm;
import randoop.operation.TypedOperation;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.ReferenceValue;
import randoop.sequence.Sequence;
import randoop.sequence.Variable;
import randoop.types.Type;
import randoop.types.TypeVariable;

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

  /**
   * A class for which the compiler rejects each call to equals and compareTo as ambiguous, unless
   * the call has a cast.
   */
  public static class Overloaded implements Comparable<Object>, java.io.Serializable, Cloneable {
    private static final long serialVersionUID = 1L;

    /**
     * Returns true.
     *
     * @param other a value, which is ignored
     * @return true
     */
    public boolean equals(java.io.Serializable other) {
      return true;
    }

    /**
     * Returns true.
     *
     * @param other a value, which is ignored
     * @return true
     */
    public boolean equals(Cloneable other) {
      return true;
    }

    @Override
    public int compareTo(Object other) {
      return 0;
    }

    /**
     * Returns 0.
     *
     * @param other a value, which is ignored
     * @return 0
     */
    public int compareTo(java.io.Serializable other) {
      return 0;
    }

    /**
     * Returns 0.
     *
     * @param other a value, which is ignored
     * @return 0
     */
    public int compareTo(Cloneable other) {
      return 0;
    }
  }

  /** A class whose overload of equals does not accept an argument of the class. */
  public static class EqualsInt {
    /**
     * Returns true.
     *
     * @param other a value, which is ignored
     * @return true
     */
    public boolean equals(int other) {
      return true;
    }
  }

  /** A class that is comparable to strings but not to itself. */
  public static class ComparableToString implements Comparable<String> {
    @Override
    public int compareTo(String other) {
      return 0;
    }
  }

  /** A class that is comparable to every object. */
  public static class ComparableToObject implements Comparable<Object> {
    @Override
    public int compareTo(Object other) {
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
     * Returns a value that is comparable to strings but not to itself, as a wildcard-parameterized
     * type.
     *
     * @return a value that is comparable to strings but not to itself
     */
    public static Comparable<?> comparableToStringWildcard() {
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

    /**
     * Returns its argument, as an {@code Object}.
     *
     * @param value a value whose compareTo method is not reflexive
     * @return {@code value}
     */
    public static Object notReflexiveAsObject(NotReflexive value) {
      return value;
    }

    /**
     * Returns its argument, as a {@code Comparable<NotReflexive>}.
     *
     * @param value a value whose compareTo method is not reflexive
     * @return {@code value}
     */
    public static Comparable<NotReflexive> notReflexiveAsComparable(NotReflexive value) {
      return value;
    }

    /**
     * Returns a value that is comparable to every object.
     *
     * @return a value that is comparable to every object
     */
    public static ComparableToObject comparableToObject() {
      return new ComparableToObject();
    }

    /**
     * Returns its argument, as an {@code Object}.
     *
     * @param value a value that is comparable to every object
     * @return {@code value}
     */
    public static Object comparableToObjectAsObject(ComparableToObject value) {
      return value;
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

  /** Tests the code of contracts for a class that has overloads of equals and compareTo. */
  @Test
  public void testOverloadedEqualsAndCompareTo()
      throws NoSuchMethodException, RandoopSpecificationError {
    Sequence sequence =
        new Sequence()
            .extend(
                TypedOperation.forConstructor(Overloaded.class.getConstructor()),
                new ArrayList<>());
    Variable v = sequence.getVariable(0);
    String name = v.getName();
    String receiver = "((java.lang.Object) " + name + ")";
    String equals = receiver + ".equals(" + name + ")";
    String compareTo = "((java.lang.Comparable) " + name + ").compareTo(" + name + ")";
    String code = EqualsReflexive.getInstance().toCodeString(v);
    assertTrue(code, code.contains(equals));
    code = EqualsToNullRetFalse.getInstance().toCodeString(v);
    assertTrue(code, code.contains("!" + name + ".equals((java.lang.Object) null))"));
    code = CompareToEquals.getInstance().toCodeString(v, v);
    assertTrue(code, code.contains(equals));
    assertTrue(code, code.contains(compareTo));
  }

  /** Tests the code of a contract for a class whose overload of equals is not applicable. */
  @Test
  public void testInapplicableEquals() throws NoSuchMethodException, RandoopSpecificationError {
    Variable v =
        new Sequence()
            .extend(
                TypedOperation.forConstructor(EqualsInt.class.getConstructor()), new ArrayList<>())
            .getVariable(0);
    String code = EqualsReflexive.getInstance().toCodeString(v);
    assertTrue(code, code.contains(" " + v.getName() + ".equals(" + v.getName() + "))"));
  }

  /** Tests the code of a contract for a variable whose type is a type variable. */
  @Test
  public void testTypeVariable() {
    Type type = TypeVariable.forType(ArrayList.class.getTypeParameters()[0]);
    Variable v =
        new Sequence()
            .extend(TypedOperation.createNonreceiverInitialization(new NonreceiverTerm(type, null)))
            .getVariable(0);
    String code = EqualsReflexive.getInstance().toCodeString(v);
    assertTrue(code, code.contains(" " + v.getName() + ".equals(" + v.getName() + "))"));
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
   * Tests that a compareTo contract does not report a failure for a value whose declared type is
   * {@code Comparable<?>} but whose run-time class implements {@code Comparable<String>}. The
   * declared type does not rule out the value, but passing the value to its own compareTo method
   * throws a {@code ClassCastException}, which reveals no defect.
   */
  @Test
  public void testCompareToWildcardNotComparableToItself()
      throws NoSuchMethodException, RandoopSpecificationError {
    assertEquals(
        "", checkCode(CompareToReturnsNormally.getInstance(), "comparableToStringWildcard"));
    assertEquals("", checkCode(CompareToReflexive.getInstance(), "comparableToStringWildcard"));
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
   * Returns a sequence that calls {@code notReflexive()} and then passes the result to {@code
   * notReflexiveAsObject}, so that its second variable is an alias of type {@code Object} of its
   * first.
   *
   * @return a sequence whose second variable, of type {@code Object}, holds the value of its first
   */
  private static Sequence notReflexiveWithObjectAlias()
      throws NoSuchMethodException, RandoopSpecificationError {
    Sequence sequence =
        new Sequence()
            .extend(
                TypedOperation.forMethod(Producers.class.getMethod("notReflexive")),
                new ArrayList<>());
    return sequence.extend(
        TypedOperation.forMethod(
            Producers.class.getMethod("notReflexiveAsObject", NotReflexive.class)),
        Collections.singletonList(sequence.getLastVariable()));
  }

  /**
   * Tests that the code of the binary contract {@link CompareToAntiSymmetric} casts the receivers
   * of compareTo to the raw type if the variable that holds the value is an alias whose declared
   * type, {@code Object}, does not declare compareTo.
   */
  @Test
  public void testCompareToAntiSymmetricObjectAlias()
      throws NoSuchMethodException, RandoopSpecificationError {
    Sequence sequence = notReflexiveWithObjectAlias();
    String o = sequence.getLastVariable().getName();
    String castO = "((java.lang.Comparable) " + o + ")";
    assertEquals(
        "org.junit.Assert.assertTrue(\"Contract failed: compareTo-anti-symmetric on "
            + o
            + " and "
            + o
            + "\", Math.signum("
            + castO
            + ".compareTo("
            + o
            + ")) == -Math.signum("
            + castO
            + ".compareTo("
            + o
            + ")));",
        checkCode(CompareToAntiSymmetric.getInstance(), sequence));
  }

  /**
   * Tests that the code of each binary and ternary compareTo contract casts every receiver of
   * compareTo to the raw type if one of its variables is an alias of type {@code Object}. The
   * receiver whose declared type implements {@code Comparable} also needs the cast, because its
   * compareTo method does not accept an argument of type {@code Object}.
   */
  @Test
  public void testCompareToContractsObjectAlias()
      throws NoSuchMethodException, RandoopSpecificationError {
    Sequence sequence = notReflexiveWithObjectAlias();
    Variable c = sequence.getVariable(0);
    Variable o = sequence.getVariable(1);
    String cName = c.getName();
    String oName = o.getName();
    String castC = "((java.lang.Comparable) " + cName + ")";
    String castO = "((java.lang.Comparable) " + oName + ")";

    assertEquals(
        "org.junit.Assert.assertTrue(\"Contract failed: compareTo-anti-symmetric on "
            + cName
            + " and "
            + oName
            + "\", Math.signum("
            + castC
            + ".compareTo("
            + oName
            + ")) == -Math.signum("
            + castO
            + ".compareTo("
            + cName
            + ")));",
        CompareToAntiSymmetric.getInstance().toCodeString(c, o));
    assertEquals(
        "org.junit.Assert.assertTrue(\"Contract failed: compareTo-equals on "
            + cName
            + " and "
            + oName
            + "\", ("
            + castC
            + ".compareTo("
            + oName
            + ") == 0) == "
            + cName
            + ".equals("
            + oName
            + "));",
        CompareToEquals.getInstance().toCodeString(c, o));
    assertEquals(
        "org.junit.Assert.assertTrue(\"Contract failed: compareTo-transitive on "
            + cName
            + ", "
            + oName
            + ", and "
            + cName
            + "\", !("
            + castC
            + ".compareTo("
            + oName
            + ")>0 && "
            + castO
            + ".compareTo("
            + cName
            + ")>0) || "
            + castC
            + ".compareTo("
            + cName
            + ")>0);",
        CompareToTransitive.getInstance().toCodeString(c, o, c));
    assertEquals(
        "org.junit.Assert.assertTrue(\"Contract failed: compareTo-substitutability on "
            + cName
            + ", "
            + oName
            + ", and "
            + cName
            + "\", !("
            + castC
            + ".compareTo("
            + oName
            + ") == 0) || (Math.signum("
            + castC
            + ".compareTo("
            + cName
            + ")) == Math.signum("
            + castO
            + ".compareTo("
            + cName
            + "))));",
        CompareToSubs.getInstance().toCodeString(c, o, c));
  }

  /**
   * Tests that the code of each ternary compareTo contract casts every receiver of compareTo to the
   * raw type if only its third variable, which is never a receiver, is an alias of type {@code
   * Object}.
   */
  @Test
  public void testCompareToContractsObjectAliasLast()
      throws NoSuchMethodException, RandoopSpecificationError {
    Sequence sequence = notReflexiveWithObjectAlias();
    Variable c = sequence.getVariable(0);
    Variable o = sequence.getVariable(1);
    String cName = c.getName();
    String oName = o.getName();
    String castC = "((java.lang.Comparable) " + cName + ")";

    assertEquals(
        "org.junit.Assert.assertTrue(\"Contract failed: compareTo-transitive on "
            + cName
            + ", "
            + cName
            + ", and "
            + oName
            + "\", !("
            + castC
            + ".compareTo("
            + cName
            + ")>0 && "
            + castC
            + ".compareTo("
            + oName
            + ")>0) || "
            + castC
            + ".compareTo("
            + oName
            + ")>0);",
        CompareToTransitive.getInstance().toCodeString(c, c, o));
    assertEquals(
        "org.junit.Assert.assertTrue(\"Contract failed: compareTo-substitutability on "
            + cName
            + ", "
            + cName
            + ", and "
            + oName
            + "\", !("
            + castC
            + ".compareTo("
            + cName
            + ") == 0) || (Math.signum("
            + castC
            + ".compareTo("
            + oName
            + ")) == Math.signum("
            + castC
            + ".compareTo("
            + oName
            + "))));",
        CompareToSubs.getInstance().toCodeString(c, c, o));
  }

  /**
   * Tests that the code of the compareTo contracts casts every receiver of compareTo to the raw
   * type if one of its variables is an alias of type {@code Comparable<NotReflexive>}, which
   * implements {@code Comparable} but is not assignable to {@code NotReflexive}. Without the casts,
   * neither {@code k.compareTo(k)} nor {@code c.compareTo(k)} compiles, for {@code k} of type
   * {@code Comparable<NotReflexive>} and {@code c} of type {@code NotReflexive}.
   */
  @Test
  public void testCompareToContractsComparableAlias()
      throws NoSuchMethodException, RandoopSpecificationError {
    Sequence sequence =
        new Sequence()
            .extend(
                TypedOperation.forMethod(Producers.class.getMethod("notReflexive")),
                new ArrayList<>());
    sequence =
        sequence.extend(
            TypedOperation.forMethod(
                Producers.class.getMethod("notReflexiveAsComparable", NotReflexive.class)),
            Collections.singletonList(sequence.getLastVariable()));
    Variable c = sequence.getVariable(0);
    Variable k = sequence.getVariable(1);
    String cName = c.getName();
    String kName = k.getName();
    String castC = "((java.lang.Comparable) " + cName + ")";
    String castK = "((java.lang.Comparable) " + kName + ")";

    assertEquals(
        "org.junit.Assert.assertTrue(\"Contract failed: compareTo-reflexive on "
            + kName
            + "\", "
            + castK
            + ".compareTo("
            + kName
            + ") == 0);",
        CompareToReflexive.getInstance().toCodeString(k));
    assertEquals(
        castK + ".compareTo(" + kName + ");",
        CompareToReturnsNormally.getInstance().toCodeString(k));
    assertEquals(
        "org.junit.Assert.assertTrue(\"Contract failed: compareTo-anti-symmetric on "
            + cName
            + " and "
            + kName
            + "\", Math.signum("
            + castC
            + ".compareTo("
            + kName
            + ")) == -Math.signum("
            + castK
            + ".compareTo("
            + cName
            + ")));",
        CompareToAntiSymmetric.getInstance().toCodeString(c, k));
  }

  /**
   * Tests that the code of the compareTo contracts casts only the receivers of compareTo that need
   * the cast. One variable has type {@code ComparableToObject}, which implements {@code
   * Comparable<Object>}, so its compareTo method accepts every variable and it needs no cast. The
   * other variable is an alias of type {@code Object}, which does not declare compareTo, so it
   * needs the cast.
   */
  @Test
  public void testCompareToContractsCastSomeReceivers()
      throws NoSuchMethodException, RandoopSpecificationError {
    Sequence sequence =
        new Sequence()
            .extend(
                TypedOperation.forMethod(Producers.class.getMethod("comparableToObject")),
                new ArrayList<>());
    sequence =
        sequence.extend(
            TypedOperation.forMethod(
                Producers.class.getMethod("comparableToObjectAsObject", ComparableToObject.class)),
            Collections.singletonList(sequence.getLastVariable()));
    Variable c = sequence.getVariable(0);
    Variable o = sequence.getVariable(1);
    String cName = c.getName();
    String oName = o.getName();
    String castO = "((java.lang.Comparable) " + oName + ")";

    assertEquals(
        "org.junit.Assert.assertTrue(\"Contract failed: compareTo-anti-symmetric on "
            + cName
            + " and "
            + oName
            + "\", Math.signum("
            + cName
            + ".compareTo("
            + oName
            + ")) == -Math.signum("
            + castO
            + ".compareTo("
            + cName
            + ")));",
        CompareToAntiSymmetric.getInstance().toCodeString(c, o));
    assertEquals(
        "org.junit.Assert.assertTrue(\"Contract failed: compareTo-transitive on "
            + cName
            + ", "
            + oName
            + ", and "
            + cName
            + "\", !("
            + cName
            + ".compareTo("
            + oName
            + ")>0 && "
            + castO
            + ".compareTo("
            + cName
            + ")>0) || "
            + cName
            + ".compareTo("
            + cName
            + ")>0);",
        CompareToTransitive.getInstance().toCodeString(c, o, c));
  }

  /**
   * Tests that the code of the binary and ternary compareTo contracts does not cast the receivers
   * of compareTo if the declared type of every variable implements {@code Comparable} and has no
   * wildcard type argument.
   */
  @Test
  public void testCompareToContractsNoCast()
      throws NoSuchMethodException, RandoopSpecificationError {
    Variable c = notReflexiveWithObjectAlias().getVariable(0);
    String cName = c.getName();
    assertEquals(
        "org.junit.Assert.assertTrue(\"Contract failed: compareTo-anti-symmetric on "
            + cName
            + " and "
            + cName
            + "\", Math.signum("
            + cName
            + ".compareTo("
            + cName
            + ")) == -Math.signum("
            + cName
            + ".compareTo("
            + cName
            + ")));",
        CompareToAntiSymmetric.getInstance().toCodeString(c, c));
    assertFalse(CompareToEquals.getInstance().toCodeString(c, c).contains("java.lang.Comparable"));
    assertFalse(
        CompareToTransitive.getInstance().toCodeString(c, c, c).contains("java.lang.Comparable"));
    assertFalse(CompareToSubs.getInstance().toCodeString(c, c, c).contains("java.lang.Comparable"));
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
