package randoop.test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.Globals;
import randoop.condition.ExecutableBooleanExpression;
import randoop.contract.ObjectContractUtils;
import randoop.reflection.AccessibilityPredicate;
import randoop.sequence.DummyVariable;
import randoop.sequence.Variable;
import randoop.util.Util;

/** Represents the observed failure of a post-condition. */
public class PostConditionCheck implements Check {

  /** The post-condition. */
  private final List<ExecutableBooleanExpression> postConditions;

  /** The input variables for the condition. */
  private final Variable[] inputVariables;

  /**
   * Creates a {@link PostConditionCheck}
   *
   * @param postConditions the post-condition for this check
   * @param inputVariables the input variables for this condition check
   */
  public PostConditionCheck(
      List<ExecutableBooleanExpression> postConditions, List<Variable> inputVariables) {
    this.postConditions = postConditions;
    this.inputVariables = inputVariables.toArray(new Variable[0]);
  }

  @Override
  public boolean equals(@Nullable Object object) {
    if (this == object) {
      return true;
    }
    if (!(object instanceof PostConditionCheck)) {
      return false;
    }
    PostConditionCheck other = (PostConditionCheck) object;
    if (!this.postConditions.equals(other.postConditions)) {
      return false;
    }
    if (this.inputVariables.length != other.inputVariables.length) {
      return false;
    }
    for (int i = 0; i < this.inputVariables.length; i++) {
      if (!this.inputVariables[i].equals(other.inputVariables[i])) {
        return false;
      }
    }
    return true;
  }

  @Override
  public int hashCode() {
    return Objects.hash(postConditions, Arrays.hashCode(inputVariables));
  }

  @Override
  public String toString() {
    StringJoiner sj = new StringJoiner(" && ");
    for (ExecutableBooleanExpression condition : postConditions) {
      sj.add(condition.getContractSource());
    }
    return sj.toString();
  }

  @Override
  public String toCodeStringPreStatement() {
    return ""; // TODO should be comment with precondition
  }

  @Override
  public String toCodeStringPostStatement() {
    StringBuilder builder = new StringBuilder(128);
    for (ExecutableBooleanExpression postCondition : postConditions) {
      String conditionString =
          ObjectContractUtils.localizeContractCode(castVariables(postCondition), inputVariables);
      builder
          .append("// Checks the post-condition: ")
          .append(postCondition.getComment())
          .append(Globals.lineSep);
      // TODO output whether postcondition failed or succeeded
      builder
          .append("org.junit.Assert.assertTrue(\"Post-condition: ")
          .append(postCondition.getComment())
          .append("\", ")
          .append(conditionString)
          .append(");")
          .append(Globals.lineSep);
    }
    return builder.toString();
  }

  /**
   * Returns the source code of {@code postCondition}, with a cast of each dummy variable whose
   * input variable has a different class than the one with which Randoop compiled and evaluated
   * {@code postCondition}. Without the cast, the source code might have a different meaning in the
   * test. For example, if {@code postCondition} is inherited from an overridden method, then {@code
   * x0.f} might denote a field of the subclass that hides the field of the superclass.
   *
   * <p>Does not cast to a class that the test cannot name.
   *
   * @param postCondition a post-condition
   * @return the source code of {@code postCondition}, in terms of dummy variables such as "x0"
   */
  private String castVariables(ExecutableBooleanExpression postCondition) {
    String result = postCondition.getContractSource();
    Class<?>[] parameterTypes = postCondition.getParameterTypes();
    AccessibilityPredicate accessibility = AccessibilityPredicate.forGeneratedTests();
    for (int i = 0; i < inputVariables.length; i++) {
      Variable variable = inputVariables[i];
      Class<?> parameterType = parameterTypes[i];
      // The dummy variable represents the absent receiver of a static method.
      if (variable.equals(DummyVariable.DUMMY)
          || variable.getType().runtimeClassIs(parameterType)) {
        continue;
      }
      String typeName = parameterType.getCanonicalName();
      if (typeName == null || !accessibility.isAccessible(parameterType)) {
        continue;
      }
      String dummyName = "x" + i;
      result =
          Util.replaceWords(
              result,
              Collections.singletonMap(dummyName, "((" + typeName + ") " + dummyName + ")"));
    }
    return result;
  }

  /**
   * Returns the list of {@link ExecutableBooleanExpression} objects for this {@link
   * PostConditionCheck}.
   *
   * @return the {@link ExecutableBooleanExpression} list for this check
   */
  public List<ExecutableBooleanExpression> getPostConditions() {
    return postConditions;
  }
}
