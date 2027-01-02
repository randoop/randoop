package randoop.condition;

import java.util.ArrayList;
import java.util.List;
import org.plumelib.util.StringsPlume;
import randoop.test.ExpectedExceptionGenerator;
import randoop.test.ExtendGenerator;
import randoop.test.InvalidCheckGenerator;
import randoop.test.PostConditionCheckGenerator;
import randoop.test.TestCheckGenerator;

/**
 * An ExpectedOutcomeTable collects all the permitted outcomes for a set of methods (where the
 * methods are all in an overriding relationship) and a set of prestate values. The set of expected
 * or permitted outcomes is those whose preconditions or conditions are satisfied.
 *
 * <p>A method implementation must satisfy not only the specification written on it, but also any
 * written on method declarations that it overrides or implements.
 *
 * <p>One possible implementation would be to record a collection of single-method outcomes, where
 * each single-method outcome represents checks of the prestate {@link
 * ExecutableBooleanExpression}s: for the {@link randoop.condition.specification.Precondition}, the
 * {@link GuardPropertyPair}, and {@link GuardThrowsPair} for an operation call.
 * ExpectedOutcomeTable is not implemented that way: it does some pre-processing and throws away
 * certain of the information as it is added. (It's unclear whether this is the best choice, or
 * whether the more straightforward implementation would enable simpler and more understandable code
 * at the cost of a bit of extra processing to be done later.)
 *
 * <p>This implementation records:
 *
 * <ol>
 *   <li>Whether any guard expression for the {@link randoop.condition.specification.Precondition}
 *       fails, or all are satisfied.
 *   <li>The set of {@link randoop.condition.specification.ThrowsCondition} objects for expected
 *       exceptions. An exception is expected if the guard of a {@link GuardThrowsPair} is
 *       satisfied, unless the call violates the preconditions of the specification that contains
 *       the pair and satisfies those of another specification. In that case, an overriding method
 *       has weakened the precondition, so the call need not throw the exception.
 *   <li>The expected postconditions (each an {@link ExecutableBooleanExpression}), if any.
 * </ol>
 *
 * <p>To create an ExpectedOutcomeTable, call {@link
 * ExecutableSpecification#checkPrestate(Object[])}. To use an ExpectedOutcomeTable, call {@link
 * #addPostCheckGenerator(TestCheckGenerator)} to create a {@link TestCheckGenerator} that
 * classifies a method call as follows:
 *
 * <ol>
 *   <li>For each table entry with a non-empty expected exception set
 *       <ul>
 *         <li>If an exception is thrown by the call and the thrown exception is a member of the
 *             set, then classify as {@link randoop.main.GenInputsAbstract.BehaviorType#EXPECTED}.
 *         <li>If an exception is thrown by the call and the thrown exception is not a member of the
 *             set, classify as {@link randoop.main.GenInputsAbstract.BehaviorType#ERROR} (because
 *             the specification required an exception to be thrown, but it was not thrown).
 *         <li>If no exception is thrown, then classify as {@link
 *             randoop.main.GenInputsAbstract.BehaviorType#ERROR}.
 *       </ul>
 *   <li>If some table entry's preconditions failed, and no table entry has preconditions that were
 *       all satisfied, classify as {@link randoop.main.GenInputsAbstract.BehaviorType#INVALID}. A
 *       table entry that has no preconditions does not affect whether the call is invalid.
 *   <li>For each table entry where no precondition failed, check the corresponding normal
 *       post-condition property, if one exists. If any such property fails, then classify as {@link
 *       randoop.main.GenInputsAbstract.BehaviorType#ERROR}.
 *   <li>Otherwise, don't classify (let classification fall through).
 * </ol>
 */
public class ExpectedOutcomeTable {

  /** True if this table is empty. */
  private boolean isEmpty = true;

  /**
   * True if at least one row of the table has preconditions, all of which were satisfied. A row
   * that has no preconditions does not affect this field.
   */
  private boolean hasSatisfiedPrecondition = false;

  /** True if a precondition failed for at least one row of the table. */
  private boolean hasFailedPrecondition = false;

  /** The list of post-conditions whose guard expression was satisfied. */
  private final List<ExecutableBooleanExpression> postConditions = new ArrayList<>();

  /**
   * The list of lists of throws clauses for which the guard expression was satisfied. Each list of
   * throwsclauses represents one specification whose preconditions did not fail, and each such list
   * must be satisfied.
   */
  private final List<List<ThrowsClause>> exceptionSets = new ArrayList<>();

  /**
   * Like {@link #exceptionSets}, but each list represents one specification whose preconditions
   * failed. These lists have no effect if {@link #hasSatisfiedPrecondition} is true.
   */
  private final List<List<ThrowsClause>> violatedExceptionSets = new ArrayList<>();

  /** Creates an empty {@link ExpectedOutcomeTable}. */
  public ExpectedOutcomeTable() {}

  /**
   * Adds one operation to this table.
   *
   * @param hasPrecondition true if the operation's specification contains a precondition
   * @param guardIsSatisfied boolean value indicating whether all guard expressions are satisfied
   * @param newPostConditions property expressions, all of which must be true in post-state if no
   *     exception is thrown
   * @param throwsClauses set of {@code <exception type, comment>} pairs for exceptions expected in
   *     post-state
   */
  /*package*/ void add(
      boolean hasPrecondition,
      boolean guardIsSatisfied,
      List<ExecutableBooleanExpression> newPostConditions,
      List<ThrowsClause> throwsClauses) {
    // An empty table cannot represent a pre-state for which the call is invalid, so setting isEmpty
    // to false is necessary even if the entry has !guardIsSatisfied and no postconditions or
    // throwsClauses.
    isEmpty = false;
    if (guardIsSatisfied) {
      hasSatisfiedPrecondition |= hasPrecondition;
      postConditions.addAll(newPostConditions);
    } else {
      hasFailedPrecondition = true;
    }
    if (!throwsClauses.isEmpty()) {
      (guardIsSatisfied ? exceptionSets : violatedExceptionSets).add(throwsClauses);
    }
  }

  /**
   * Returns the throws clauses that the call must satisfy.
   *
   * <p>This method should be called after all entries are added.
   *
   * @return a list of lists of throws clauses, each of which must be satisfied
   */
  private List<List<ThrowsClause>> expectedExceptionSets() {
    if (hasSatisfiedPrecondition) {
      return exceptionSets;
    }
    List<List<ThrowsClause>> result = new ArrayList<>(exceptionSets);
    result.addAll(violatedExceptionSets);
    return result;
  }

  /**
   * Returns true if the call should be classified as {@link
   * randoop.main.GenInputsAbstract.BehaviorType#INVALID}.)
   *
   * <p>Occurs when the preconditions of some specification fail, no specification has preconditions
   * that are all satisfied, and there are no expected exceptions.
   *
   * <p>This method should be called after all entries are added; that is, no more entries should be
   * added after it is called.
   *
   * @return true iff the call violates the preconditions of every specification that has
   *     preconditions, there is at least one such specification, and there are no expected
   *     exceptions
   */
  public boolean isInvalidCall() {
    return violatesPreconditions() && expectedExceptionSets().isEmpty();
  }

  /**
   * Returns true if the call violates the preconditions of every specification that has
   * preconditions, and there is at least one such specification.
   *
   * @return true if the call violates the preconditions of every specification that has
   *     preconditions, and there is at least one such specification
   */
  private boolean violatesPreconditions() {
    return hasFailedPrecondition && !hasSatisfiedPrecondition;
  }

  /**
   * Constructs the {@link TestCheckGenerator} that will test for expected {@link ThrowsClause}s or
   * postconditions as follows:
   *
   * <ul>
   *   <li>If this table is empty, returns the given generator.
   *   <li>If this table has expected exceptions, then returns a {@link ExpectedExceptionGenerator}
   *       to check for those exceptions.
   *   <li>If the call violates the preconditions of every specification that has preconditions,
   *       then returns an {@link InvalidCheckGenerator}.
   *   <li>if any {@link GuardPropertyPair} has a satisfied guard expression, then extend the given
   *       generator with a {@link PostConditionCheckGenerator}.
   * </ul>
   *
   * @param gen the generator to extend
   * @return the {@link TestCheckGenerator} to check for expected outcomes in this table
   */
  public TestCheckGenerator addPostCheckGenerator(TestCheckGenerator gen) {
    if (isEmpty) {
      return gen;
    }

    // If there are expected exceptions, then don't check guard expressions.
    List<List<ThrowsClause>> expectedExceptionSets = expectedExceptionSets();
    if (!expectedExceptionSets.isEmpty()) {
      return new ExpectedExceptionGenerator(expectedExceptionSets);
    }

    // had conflict with throws guard expressions
    if (violatesPreconditions()) {
      return new InvalidCheckGenerator();
    }

    if (!postConditions.isEmpty()) {
      return new ExtendGenerator(new PostConditionCheckGenerator(postConditions), gen);
    }

    return gen;
  }

  @Override
  public String toString() {
    if (isEmpty) {
      return "ExpectedOutcomeTable(empty)";
    }
    return String.format(
        "ExpectedOutcomeTable(hasSatisfiedPrecondition=%s, hasFailedPrecondition=%s,%n"
            + "  postConditions=%s, exceptionSets=%s, violatedExceptionSets=%s)",
        hasSatisfiedPrecondition,
        hasFailedPrecondition,
        StringsPlume.joinLines(postConditions),
        StringsPlume.joinLines(exceptionSets),
        StringsPlume.joinLines(violatedExceptionSets));
  }
}
