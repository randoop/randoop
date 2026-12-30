package randoop.test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.ExecutionOutcome;
import randoop.NormalExecution;
import randoop.NotExecuted;
import randoop.condition.ExecutableBooleanExpression;
import randoop.condition.RandoopSpecificationError;
import randoop.sequence.DummyVariable;
import randoop.sequence.ExecutableSequence;
import randoop.sequence.Variable;

/** Checks the given post-conditions after the last statement of a sequence. */
public class PostConditionCheckGenerator extends TestCheckGenerator {

  /** The post-conditions. */
  private final List<ExecutableBooleanExpression> postConditions;

  /**
   * Create a {@link TestCheckGenerator} to test the given post-condition.
   *
   * @param postConditions the post-condition to be tested in generated {@link TestChecks}
   */
  public PostConditionCheckGenerator(List<ExecutableBooleanExpression> postConditions) {
    super();
    this.postConditions = postConditions;
  }

  /**
   * Tests the post-conditions, in order, against the values in the given {@link
   * ExecutableSequence}. If a post-condition is not satisfied, returns a {@link
   * ErrorRevealingChecks} for that post-condition, without evaluating any later one. A later
   * post-condition might be impossible to evaluate when an earlier one is not satisfied, as for
   * {@code result != null} and {@code result.length() > 0}.
   *
   * <p>Note that the operation input values passed to the post-condition are the values
   * post-execution.
   *
   * @param eseq the sequence for which checks are generated
   * @return an {@link ErrorRevealingChecks} for the first post-condition that fails, a {@link
   *     RegressionChecks} for all the post-conditions if none fails, or an empty {@link
   *     ErrorRevealingChecks} if the last statement throws an exception
   */
  @Override
  public TestChecks<?> generateTestChecks(ExecutableSequence eseq)
      throws RandoopSpecificationError {
    int finalIndex = eseq.sequence.size() - 1;
    ExecutionOutcome result = eseq.getResult(finalIndex);
    if (result instanceof NotExecuted) {
      throw new Error("Abnormal execution in sequence: " + eseq);
    } else if (result instanceof NormalExecution) {
      List<Variable> inputs = new ArrayList<>(eseq.sequence.getInputs(finalIndex));
      if (!eseq.sequence.getStatement(finalIndex).getOutputType().isVoid()) {
        inputs.add(eseq.sequence.getVariable(finalIndex));
      }
      @Nullable Object[] inputValues = eseq.getRuntimeInputs(inputs);
      if (eseq.sequence.getStatement(finalIndex).getOperation().isStatic()) {
        inputValues = addNullReceiver(inputValues);
        inputs.add(0, DummyVariable.DUMMY);
      }

      eseq.sequence.doNotInlineLiterals();
      for (ExecutableBooleanExpression postCondition : postConditions) {
        if (!postCondition.check(inputValues)) {
          return new ErrorRevealingChecks(
              new PostConditionCheck(Collections.singletonList(postCondition), inputs));
        }
      }
      return new RegressionChecks(new PostConditionCheck(postConditions, inputs));
    } else { // if execution was exceptional, return empty checks
      return ErrorRevealingChecks.EMPTY;
    }
  }

  /**
   * Returns a new array that is {@code values} with null prepended, which represents the absent
   * receiver of a static method.
   *
   * @param values the argument values
   * @return a new array whose first element is null and whose remaining elements are {@code values}
   */
  private @Nullable Object[] addNullReceiver(@Nullable Object[] values) {
    @Nullable Object[] args = new Object[values.length + 1];
    args[0] = null;
    System.arraycopy(values, 0, args, 1, values.length);
    return args;
  }
}
