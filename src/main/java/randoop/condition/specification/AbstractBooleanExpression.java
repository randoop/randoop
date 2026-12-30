package randoop.condition.specification;

import com.google.gson.annotations.SerializedName;
import java.util.Objects;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Abstract class representing boolean expressions that occur in {@link SpecificationClause}
 * objects.
 *
 * @see Guard
 * @see Property
 */
@SuppressWarnings("PMD.AbstractClassWithoutAbstractMethod")
public abstract class AbstractBooleanExpression {

  // NOTE: changing field names or @SerializedName annotations could affect integration with other
  // tools.

  // The fields that Gson sets are not `final`, because Java 26 and later issue a warning when
  // reflection sets a final field.

  /** The text of the Java code for this expression. */
  @SerializedName("condition")
  private String conditionSource;

  /** The description of the expression. Used as the descriptive text in test assertions. */
  private String description;

  /** Gson serialization requires a default constructor. */
  @SuppressWarnings("unused") // dummy constructor for Gson serialization
  private AbstractBooleanExpression() {
    this.conditionSource = "";
    this.description = "";
  }

  /**
   * Creates a {@link AbstractBooleanExpression} with the given description and condition source
   * code.
   *
   * @param description the description of this boolean condition
   * @param conditionSource the text of the Java code for the created condition
   */
  /*package*/ AbstractBooleanExpression(String description, String conditionSource) {
    this.description = description;
    this.conditionSource = conditionSource;
  }

  /**
   * Returns the description of this {@link AbstractBooleanExpression}.
   *
   * @return the description of this condition
   */
  public String getDescription() {
    return description;
  }

  /**
   * Returns the condition text for this {@link AbstractBooleanExpression}.
   *
   * @return the Java source code for this condition
   */
  public String getConditionSource() {
    return conditionSource;
  }

  @Override
  public boolean equals(@Nullable Object object) {
    if (this == object) {
      return true;
    }
    if (!(object instanceof AbstractBooleanExpression)) {
      return false;
    }
    AbstractBooleanExpression other = (AbstractBooleanExpression) object;
    return this.description.equals(other.description)
        && this.conditionSource.equals(other.conditionSource);
  }

  @Override
  public int hashCode() {
    return Objects.hash(this.description, this.conditionSource);
  }

  @Override
  public String toString() {
    return "{ \"description\": \""
        + description
        + "\", \"conditionSource\": \""
        + conditionSource
        + "\" }";
  }
}
