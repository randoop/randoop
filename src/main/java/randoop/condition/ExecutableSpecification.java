package randoop.condition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * The executable version of an {@link randoop.condition.specification.OperationSpecification}. It
 * allows the underlying Boolean expressions to be evaluated.
 *
 * <p>It is represented as four collections: two collections of {@link ExecutableBooleanExpression}
 * for the {@link randoop.condition.specification.Precondition}, a collection of {@link
 * GuardPropertyPair} for the {@link randoop.condition.specification.Postcondition}, and a
 * collection of {@link GuardThrowsPair} for the {@link
 * randoop.condition.specification.ThrowsCondition} in a specification.
 *
 * <p>It includes specifications inherited from supertypes.
 */
public class ExecutableSpecification {

  /**
   * Preconditions that every call must satisfy. A call that violates one of them is invalid, even
   * if the call satisfies an inherited precondition or the guard of a {@link GuardThrowsPair}. If a
   * call violates one of them, then no other expression in this specification is evaluated. This is
   * non-empty only if this is the result of {@link #merge}.
   */
  private final List<ExecutableBooleanExpression> requiredPreExpressions = new ArrayList<>(0);

  /**
   * The {@link ExecutableBooleanExpression} objects for the {@link
   * randoop.condition.specification.Precondition}s of the operation.
   */
  private final List<ExecutableBooleanExpression> preExpressions;

  /**
   * The {@link GuardPropertyPair} objects for the {@link
   * randoop.condition.specification.Postcondition}s of the operation. A call must satisfy the
   * property of the first pair whose guard is satisfied.
   */
  private final List<GuardPropertyPair> guardPropertyPairs;

  /**
   * The {@link GuardThrowsPair} objects for the {@link
   * randoop.condition.specification.ThrowsCondition}s of the operation.
   */
  private final List<GuardThrowsPair> guardThrowsPairs;

  /**
   * Other specifications of the operation, each of which is checked separately. If this
   * ExecutableSpecification is the local specification for method declaration m, this list contains
   * one element for each method that m overrides or implements (and has specifications). If this is
   * the result of {@link #merge}, this list also contains the second argument to {@link #merge}.
   */
  private final List<ExecutableSpecification> additionalSpecs = new ArrayList<>();

  /** Creates an empty {@link ExecutableSpecification} object. */
  public ExecutableSpecification() {
    this(new ArrayList<>(0), new ArrayList<>(0), new ArrayList<>(0));
  }

  /**
   * Creates an {@link ExecutableSpecification} object for the lists of guard expressions for
   * pre-specifications, {@link GuardPropertyPair} objects for post-specifications, and {@link
   * GuardThrowsPair} objects for throws-specifications.
   *
   * @param preExpressions the operation pre-specifications
   * @param guardPropertyPairs the operation post-specifications
   * @param guardThrowsPairs the operation throws-specifications
   */
  public ExecutableSpecification(
      List<ExecutableBooleanExpression> preExpressions,
      List<GuardPropertyPair> guardPropertyPairs,
      List<GuardThrowsPair> guardThrowsPairs) {
    this.preExpressions = preExpressions;
    this.guardPropertyPairs = guardPropertyPairs;
    this.guardThrowsPairs = guardThrowsPairs;
  }

  /**
   * Check all guard expressions of the method's full specification, which includes this {@link
   * ExecutableSpecification} and those of any overridden/implemented method. If the arguments
   * violate any of the {@link #requiredPreExpressions}, returns a table for an invalid call,
   * without evaluating any other guard expression.
   *
   * @param args the argument values to test the guard expressions; always includes a receiver (null
   *     for static methods)
   * @return the table with entries for this operation
   * @throws RandoopSpecificationError if a guard expression cannot be evaluated
   * @see #checkPrestate(Object[], ExpectedOutcomeTable)
   */
  public ExpectedOutcomeTable checkPrestate(@Nullable Object[] args)
      throws RandoopSpecificationError {
    ExpectedOutcomeTable table = new ExpectedOutcomeTable();
    if (!checkPreExpressions(requiredPreExpressions, args)) {
      table.add(true, false, Collections.emptyList(), Collections.emptyList());
      return table;
    }
    this.checkPrestate(args, table);
    for (ExecutableSpecification execSpec : additionalSpecs) {
      execSpec.checkPrestate(args, table);
    }
    return table;
  }

  /**
   * Modifies the given table, adding an {@link ExpectedOutcomeTable} entry for the guard
   * expressions of this method's local specification recording the following:
   *
   * <ol>
   *   <li>Whether the {@link #preExpressions} fail or are satisfied. See {@link
   *       randoop.condition.ExecutableSpecification#checkPreExpressions(List, Object[])}.
   *   <li>A set of {@link ThrowsClause} objects for expected exceptions. See {@link
   *       randoop.condition.ExecutableSpecification#checkGuardThrowsPairs(Object[], boolean)}.
   *   <li>The expected {@link ExecutableBooleanExpression}s, if any. See {@link
   *       randoop.condition.ExecutableSpecification#checkGuardPropertyPairs(java.lang.Object[])}.
   * </ol>
   *
   * <p>A guard can depend on the precondition. Therefore, if the {@link #preExpressions} fail, this
   * method does not evaluate the guards of the postconditions, and it treats a throws guard whose
   * evaluation throws an exception as unsatisfied.
   *
   * @param args the argument values; always includes a receiver (null for static methods)
   * @param table the table to which the created entry is to be added
   * @throws RandoopSpecificationError if a guard expression cannot be evaluated
   */
  private void checkPrestate(@Nullable Object[] args, ExpectedOutcomeTable table)
      throws RandoopSpecificationError {
    boolean preconditionCheck = checkPreExpressions(preExpressions, args);
    List<ThrowsClause> throwsClauses = checkGuardThrowsPairs(args, preconditionCheck);
    List<ExecutableBooleanExpression> postConditions =
        preconditionCheck ? checkGuardPropertyPairs(args) : Collections.emptyList();
    table.add(!preExpressions.isEmpty(), preconditionCheck, postConditions, throwsClauses);
  }

  /**
   * Returns true if the given argument values satisfy all of the given preconditions.
   *
   * @param preconditions some preconditions of an operation
   * @param args the argument values
   * @return false if any precondition fails on the argument values, true if all succeed
   * @throws RandoopSpecificationError if a precondition cannot be evaluated
   */
  private static boolean checkPreExpressions(
      List<ExecutableBooleanExpression> preconditions, @Nullable Object[] args)
      throws RandoopSpecificationError {
    for (ExecutableBooleanExpression preCondition : preconditions) {
      if (!preCondition.check(args)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Evaluate the guard of each local {@link GuardThrowsPair}, and for each one satisfied, add the
   * {@link ThrowsClause} to the set of expected exceptions.
   *
   * @param args the argument values
   * @param preconditionIsSatisfied true if {@code args} satisfy the {@link #preExpressions}. If
   *     false, a guard expression that cannot be evaluated is treated as unsatisfied.
   * @return the list of exceptions for which the guard expression evaluated to true
   * @throws RandoopSpecificationError if {@code preconditionIsSatisfied} is true and a guard
   *     expression cannot be evaluated
   */
  private List<ThrowsClause> checkGuardThrowsPairs(
      @Nullable Object[] args, boolean preconditionIsSatisfied) throws RandoopSpecificationError {
    List<ThrowsClause> throwsClauses = new ArrayList<>();
    for (GuardThrowsPair pair : guardThrowsPairs) {
      boolean guardIsSatisfied;
      try {
        guardIsSatisfied = pair.guard.check(args);
      } catch (RandoopSpecificationError e) {
        if (preconditionIsSatisfied) {
          throw e;
        }
        guardIsSatisfied = false;
      }
      if (guardIsSatisfied) {
        throwsClauses.add(pair.throwsClause);
      }
    }
    return throwsClauses;
  }

  /**
   * Tests the given argument values against the guards of local postconditions, which are the
   * {@link GuardPropertyPair} objects in this {@link ExecutableSpecification}. Returns the
   * properties that the call must satisfy.
   *
   * @param args the argument values
   * @return a list that contains the property for the first {@link GuardPropertyPair} for which the
   *     guard expression evaluates to true, or an empty list if there is none
   * @throws RandoopSpecificationError if a guard expression cannot be evaluated
   */
  private List<ExecutableBooleanExpression> checkGuardPropertyPairs(@Nullable Object[] args)
      throws RandoopSpecificationError {
    for (GuardPropertyPair gpPair : guardPropertyPairs) {
      if (gpPair.guard.check(args)) {
        return Collections.singletonList(gpPair.property.addPrestate(args));
      }
    }
    return Collections.emptyList();
  }

  /**
   * Returns a specification that a call satisfies if the call satisfies both {@code requiredSpec}
   * and {@code otherSpec}, which specify the same operation.
   *
   * <p>A call that violates a precondition of {@code requiredSpec} (other than an inherited one) is
   * invalid, no matter what {@code otherSpec} says, and no expression in {@code otherSpec} is
   * evaluated for such a call. Therefore, an expression in {@code otherSpec} can depend on the
   * preconditions of {@code requiredSpec}. By contrast, a call that violates a precondition of
   * {@code otherSpec} is not invalid if the call satisfies an inherited precondition or is expected
   * to throw an exception.
   *
   * <p>A call must satisfy the postconditions of both specifications. Those of {@code requiredSpec}
   * come first.
   *
   * @param requiredSpec a specification of an operation
   * @param otherSpec another specification of the same operation
   * @return a new specification that combines {@code requiredSpec} and {@code otherSpec}, including
   *     the specifications that they inherit from supertypes
   */
  public static ExecutableSpecification merge(
      ExecutableSpecification requiredSpec, ExecutableSpecification otherSpec) {
    ExecutableSpecification result =
        new ExecutableSpecification(
            new ArrayList<>(0), requiredSpec.guardPropertyPairs, requiredSpec.guardThrowsPairs);
    result.requiredPreExpressions.addAll(requiredSpec.requiredPreExpressions);
    result.requiredPreExpressions.addAll(requiredSpec.preExpressions);
    result.requiredPreExpressions.addAll(otherSpec.requiredPreExpressions);
    result.additionalSpecs.addAll(requiredSpec.additionalSpecs);
    result.additionalSpecs.add(otherSpec);
    result.additionalSpecs.addAll(otherSpec.additionalSpecs);
    return result;
  }

  /**
   * Add the parent {@link ExecutableSpecification} for this collection.
   *
   * @param parentExecSpec the {@link ExecutableSpecification} to which to link
   */
  /*package*/ void addParent(ExecutableSpecification parentExecSpec) {
    additionalSpecs.add(parentExecSpec);
  }

  /**
   * Returns true if the full specification is empty: this {@link ExecutableSpecification}, and each
   * member of {@link #additionalSpecs}, has no preconditions, no property pairs, and no throws
   * pairs.
   *
   * @return true if there are no preconditions, property pairs, or throws pairs in this or in
   *     {@link #additionalSpecs}, false otherwise
   */
  public boolean isEmpty() {
    if (!isLocallyEmpty()) {
      return false;
    }
    // Do not call `isEmpty()` on the elements of `additionalSpecs`.  Each element's own
    // `additionalSpecs` list repeats other elements, so the running time would be exponential in
    // the depth of the type hierarchy.
    for (ExecutableSpecification execSpec : additionalSpecs) {
      if (!execSpec.isLocallyEmpty()) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns true if this specification, without {@link #additionalSpecs}, is empty.
   *
   * @return true if there are no preconditions, property pairs, or throws pairs in this, ignoring
   *     {@link #additionalSpecs}
   */
  private boolean isLocallyEmpty() {
    return requiredPreExpressions.isEmpty()
        && preExpressions.isEmpty()
        && guardPropertyPairs.isEmpty()
        && guardThrowsPairs.isEmpty();
  }

  @Override
  public String toString() {
    // Do not call `toString()` on the elements of `additionalSpecs`.  Each element's own
    // `additionalSpecs` list repeats other elements, so the length of the result would be
    // exponential in the depth of the type hierarchy.
    List<String> additionalStrings = new ArrayList<>(additionalSpecs.size());
    for (ExecutableSpecification execSpec : additionalSpecs) {
      additionalStrings.add(execSpec.localToString());
    }
    return String.format(
        "ExecutableSpecification:  %s  additionalSpecs=%s", localToString(), additionalStrings);
  }

  /**
   * Returns a string representation of this specification, without {@link #additionalSpecs}.
   *
   * @return a string representation of this specification, without {@link #additionalSpecs}
   */
  private String localToString() {
    return String.format(
        "requiredPreExpressions=%s  preExpressions=%s  guardPropertyPairs=%s  guardThrowsPairs=%s",
        requiredPreExpressions, preExpressions, guardPropertyPairs, guardThrowsPairs);
  }
}
