package randoop.test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.Globals;
import randoop.condition.ExecutableBooleanExpression;
import randoop.main.GenInputsAbstract;
import randoop.reflection.AccessibilityPredicate;
import randoop.reflection.AccessibilityPredicate.PackageAccessibilityPredicate;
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
      String conditionString = toCodeString(postCondition);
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
   * Returns source code for {@code postCondition}, in terms of the input variables. Casts a
   * variable if its type differs from the type that Randoop used when it evaluated the
   * post-condition. The types differ if, for example, the post-condition is inherited from an
   * overridden method.
   *
   * <p>Without the cast, the source code might have a different meaning: {@code x.f} might denote a
   * field of a subclass that hides the field of the superclass.
   *
   * <p>Does not cast a variable to a type that the generated test cannot name.
   *
   * @param postCondition a post-condition
   * @return source code for {@code postCondition}
   */
  private String toCodeString(ExecutableBooleanExpression postCondition) {
    String testPackage = GenInputsAbstract.junit_package_name;
    AccessibilityPredicate accessibility =
        new PackageAccessibilityPredicate(testPackage == null ? "" : testPackage);
    Class<?>[] evaluationTypes = postCondition.getParameterTypes();
    Map<String, String> replacements = new HashMap<>();
    for (int i = 0; i < inputVariables.length; i++) {
      Variable variable = inputVariables[i];
      Class<?> evaluationType = evaluationTypes[i];
      String code = variable.getName();
      if (!variable.equals(DummyVariable.DUMMY)
          && !variable.getType().runtimeClassIs(evaluationType)
          && evaluationType.getCanonicalName() != null
          && accessibility.isAccessible(evaluationType)) {
        code = "((" + evaluationType.getCanonicalName() + ") " + code + ")";
      }
      replacements.put("x" + i, code);
    }
    return Util.replaceWords(postCondition.getContractSource(), replacements);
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
