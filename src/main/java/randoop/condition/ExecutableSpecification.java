package randoop.condition;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * The executable version of an {@link randoop.condition.specification.OperationSpecification}. It
 * allows the underlying Boolean expressions to be evaluated.
 *
 * <p>It is represented as four collections: two collections of {@link ExecutableBooleanExpression}
 * for the {@link randoop.condition.specification.Precondition}, a collection of lists of {@link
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
   * randoop.condition.specification.Postcondition}s of the operation. For each list, a call must
   * satisfy the property of the first pair whose guard is satisfied. There is more than one list
   * only if this is the result of {@link #merge}.
   */
  private final List<List<GuardPropertyPair>> guardPropertyPairLists = new ArrayList<>(1);

  /**
   * The {@link GuardThrowsPair} objects for the {@link
   * randoop.condition.specification.ThrowsCondition}s of the operation.
   */
  private final List<GuardThrowsPair> guardThrowsPairs;

  /**
   * Mirrors the overrides/implements relation among methods. If this ExecutableSpecification is the
   * local specification for method declaration m, the {@code parentList} contains one element for
   * each method that m overrides or implements (and has specifications).
   */
  private final List<ExecutableSpecification> parentList = new ArrayList<>();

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
    if (!guardPropertyPairs.isEmpty()) {
      this.guardPropertyPairLists.add(guardPropertyPairs);
    }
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
    for (ExecutableSpecification execSpec : parentList) {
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
   *       randoop.condition.ExecutableSpecification#checkGuardThrowsPairs(java.lang.Object[])}.
   *   <li>The expected {@link ExecutableBooleanExpression}s, if any. See {@link
   *       randoop.condition.ExecutableSpecification#checkGuardPropertyPairs(java.lang.Object[])}.
   * </ol>
   *
   * @param args the argument values; always includes a receiver (null for static methods)
   * @param table the table to which the created entry is to be added
   * @throws RandoopSpecificationError if a guard expression cannot be evaluated
   */
  private void checkPrestate(@Nullable Object[] args, ExpectedOutcomeTable table)
      throws RandoopSpecificationError {
    boolean preconditionCheck = checkPreExpressions(preExpressions, args);
    List<ThrowsClause> throwsClauses = checkGuardThrowsPairs(args);
    List<ExecutableBooleanExpression> postConditions = checkGuardPropertyPairs(args);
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
   * @return the list of exceptions for which the guard expression evaluated to true
   * @throws RandoopSpecificationError if a guard expression cannot be evaluated
   */
  private List<ThrowsClause> checkGuardThrowsPairs(@Nullable Object[] args)
      throws RandoopSpecificationError {
    List<ThrowsClause> throwsClauses = new ArrayList<>();
    for (GuardThrowsPair pair : guardThrowsPairs) {
      ExecutableBooleanExpression guard = pair.guard;
      if (guard.check(args)) {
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
   * @return for each list in {@link #guardPropertyPairLists}, the property for the first {@link
   *     GuardPropertyPair} for which the guard expression evaluates to true, if there is one
   * @throws RandoopSpecificationError if a guard expression cannot be evaluated
   */
  private List<ExecutableBooleanExpression> checkGuardPropertyPairs(@Nullable Object[] args)
      throws RandoopSpecificationError {
    List<ExecutableBooleanExpression> properties = new ArrayList<>(guardPropertyPairLists.size());
    for (List<GuardPropertyPair> guardPropertyPairs : guardPropertyPairLists) {
      for (GuardPropertyPair gpPair : guardPropertyPairs) {
        if (gpPair.guard.check(args)) {
          properties.add(gpPair.property.addPrestate(args));
          break;
        }
      }
    }
    return properties;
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
    ExecutableSpecification result = new ExecutableSpecification();
    result.requiredPreExpressions.addAll(requiredSpec.requiredPreExpressions);
    result.requiredPreExpressions.addAll(requiredSpec.preExpressions);
    result.requiredPreExpressions.addAll(otherSpec.requiredPreExpressions);
    result.preExpressions.addAll(otherSpec.preExpressions);
    for (ExecutableSpecification spec : Arrays.asList(requiredSpec, otherSpec)) {
      result.guardPropertyPairLists.addAll(spec.guardPropertyPairLists);
      result.guardThrowsPairs.addAll(spec.guardThrowsPairs);
      result.parentList.addAll(spec.parentList);
    }
    return result;
  }

  /**
   * Add the parent {@link ExecutableSpecification} for this collection.
   *
   * @param parentExecSpec the {@link ExecutableSpecification} to which to link
   */
  /*package*/ void addParent(ExecutableSpecification parentExecSpec) {
    parentList.add(parentExecSpec);
  }

  /**
   * Returns true if the full specification is empty: this {@link ExecutableSpecification}, and any
   * member of the parent list, has no guard expressions, no property pairs, and no throws pairs.
   *
   * @return true if there are no guard expressions, or property or throws pairs in this or the
   *     parent list, false otherwise
   */
  public boolean isEmpty() {
    if (!(requiredPreExpressions.isEmpty()
        && preExpressions.isEmpty()
        && guardPropertyPairLists.isEmpty()
        && guardThrowsPairs.isEmpty())) {
      return false;
    }
    for (ExecutableSpecification execSpec : parentList) {
      if (!execSpec.isEmpty()) {
        return false;
      }
    }
    return true;
  }

  @Override
  public String toString() {
    return String.format(
        "ExecutableSpecification:  requiredPreExpressions=%s  preExpressions=%s"
            + "  guardPropertyPairLists=%s  guardThrowsPairs=%s",
        requiredPreExpressions, preExpressions, guardPropertyPairLists, guardThrowsPairs);
  }
}
