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
import randoop.reflection.AccessibilityPredicate;
import randoop.sequence.DummyVariable;
import randoop.sequence.Variable;
import randoop.types.ArrayType;
import randoop.types.Type;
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
      String conditionString = localize(postCondition);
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
   * Returns source code for {@code postCondition}, with each dummy variable such as "x0" replaced
   * by its input variable. Casts an input variable if its type differs from the type that Randoop
   * used when it compiled and evaluated the post-condition. The types differ if, for example, the
   * post-condition is inherited from an overridden method. The types also differ if the type of the
   * input variable has type arguments, because Randoop uses erased types.
   *
   * <p>Without the cast, the source code might have a different meaning: {@code x.f} might denote a
   * field of a subclass that hides the field of the superclass, and {@code m(x.get(0))} might call
   * a different overload of {@code m} if {@code x} is a {@code List<String>} than if it is a {@code
   * List}.
   *
   * <p>Does not cast a variable to a type that the generated test cannot name.
   *
   * @param postCondition a post-condition
   * @return source code for {@code postCondition}, in terms of the input variables
   */
  private String localize(ExecutableBooleanExpression postCondition) {
    Class<?>[] parameterTypes = postCondition.getParameterTypes();
    AccessibilityPredicate accessibility = AccessibilityPredicate.forGeneratedTests();
    // Maps from a dummy variable name to the expression that replaces it.
    Map<String, String> replacements = new HashMap<>();
    for (int i = 0; i < inputVariables.length; i++) {
      Variable variable = inputVariables[i];
      Class<?> parameterType = parameterTypes[i];
      String replacement = variable.getName();
      // A DummyVariable represents the absent receiver of a static method, and has no type. Do not
      // test for it using Variable.equals, which compares only indices.
      if (!(variable instanceof DummyVariable)
          && (!variable.getType().runtimeClassIs(parameterType)
              || hasTypeArguments(variable.getType()))) {
        String typeName = parameterType.getCanonicalName();
        if (typeName != null && accessibility.isAccessible(parameterType)) {
          replacement = "((" + typeName + ") " + replacement + ")";
        }
      }
      replacements.put("x" + i, replacement);
    }
    // Replace all the dummy variables in one pass, because a replacement might contain the name of
    // a dummy variable, as in the type name "x1.Parent".
    return Util.replaceWords(postCondition.getContractSource(), replacements);
  }

  /**
   * Returns true if the given type is a parameterized type or an array of a parameterized type.
   *
   * @param type a type
   * @return true if the given type differs from its erasure because it has type arguments
   */
  private static boolean hasTypeArguments(Type type) {
    return type.isParameterized()
        || (type.isArray() && ((ArrayType) type).hasParameterizedElementType());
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
