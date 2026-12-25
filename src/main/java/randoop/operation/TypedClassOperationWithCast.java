package randoop.operation;

import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.ExceptionalExecution;
import randoop.ExecutionOutcome;
import randoop.NormalExecution;
import randoop.condition.ExecutableSpecification;
import randoop.types.ClassOrInterfaceType;
import randoop.types.ParameterType;
import randoop.types.ReferenceType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.types.TypeTuple;

/**
 * Represents a method with a return type that is a type variable that must be instantiated, and for
 * which execution performs a cast to the instantiating type to emulate handling of casts that are
 * not done in reflection.
 */
public class TypedClassOperationWithCast extends TypedClassOperation {
  /**
   * Creates a TypedClassOperationWithCast with no specification.
   *
   * @param op the operation
   * @param declaringType the declaring type of the operation
   * @param inputTypes the input types of the operation
   * @param outputType the output type of the operation
   */
  /*package*/ TypedClassOperationWithCast(
      CallableOperation op,
      ClassOrInterfaceType declaringType,
      TypeTuple inputTypes,
      Type outputType) {
    this(op, declaringType, inputTypes, outputType, null);
  }

  /**
   * Creates a TypedClassOperationWithCast.
   *
   * @param op the operation
   * @param declaringType the declaring type of the operation
   * @param inputTypes the input types of the operation
   * @param outputType the output type of the operation
   * @param execSpec the specification of the operation, or null
   */
  /*package*/ TypedClassOperationWithCast(
      CallableOperation op,
      ClassOrInterfaceType declaringType,
      TypeTuple inputTypes,
      Type outputType,
      @Nullable ExecutableSpecification execSpec) {
    super(op, declaringType, inputTypes, outputType, execSpec);
  }

  /**
   * Creates a TypedClassOperationWithCast with the given type arguments for the method.
   *
   * @param op the operation
   * @param declaringType the declaring type of the operation
   * @param inputTypes the input types of the operation
   * @param outputType the output type of the operation
   * @param execSpec the specification of the operation, or null
   * @param methodTypeArguments the type arguments for the type parameters of the method, in which a
   *     type parameter that is not instantiated is represented by itself
   */
  private TypedClassOperationWithCast(
      CallableOperation op,
      ClassOrInterfaceType declaringType,
      TypeTuple inputTypes,
      Type outputType,
      @Nullable ExecutableSpecification execSpec,
      List<ReferenceType> methodTypeArguments) {
    super(op, declaringType, inputTypes, outputType, execSpec, methodTypeArguments);
  }

  @Override
  public TypedClassOperationWithCast substitute(Substitution substitution) {
    if (substitution.isEmpty()) {
      return this;
    }
    ClassOrInterfaceType declaringType = getDeclaringType().substitute(substitution);
    TypeTuple inputTypes = this.getInputTypes().substitute(substitution);
    Type outputType = this.getOutputType().substitute(substitution);
    return new TypedClassOperationWithCast(
        this.getOperation(),
        declaringType,
        inputTypes,
        outputType,
        this.getExecutableSpecification(),
        substituteMethodTypeArguments(substitution));
  }

  @Override
  public TypedClassOperationWithCast withInputTypes(TypeTuple inputTypes) {
    return new TypedClassOperationWithCast(
        this.getOperation(),
        this.getDeclaringType(),
        inputTypes,
        this.getOutputType(),
        this.getExecutableSpecification(),
        getPartialMethodTypeArguments());
  }

  @Override
  public TypedClassOperationWithCast getOperationForType(ClassOrInterfaceType type) {
    return new TypedClassOperationWithCast(
        this.getOperation(),
        type,
        this.getInputTypes(),
        this.getOutputType(),
        this.getExecutableSpecification(),
        getPartialMethodTypeArguments());
  }

  @Override
  public TypedClassOperationWithCast getOperationForType(ClassOrInterfaceType type) {
    return new TypedClassOperationWithCast(
        this.getOperation(),
        type,
        this.getInputTypes(),
        this.getOutputType(),
        this.getExecutableSpecification());
  }

  @Override
  public TypedClassOperationWithCast applyCaptureConversion() {
    return new TypedClassOperationWithCast(
        this.getOperation(),
        this.getDeclaringType(),
        this.getInputTypes().applyCaptureConversion(),
        this.getOutputType(),
        this.getExecutableSpecification(),
        getPartialMethodTypeArguments());
  }

  /**
   * {@inheritDoc}
   *
   * <p>Performs cast to output type of this operation to ensure that any {@code ClassCastException}
   * that would be thrown in JVM execution is also thrown.
   */
  @Override
  public ExecutionOutcome execute(Object[] input) {
    ExecutionOutcome outcome = super.execute(input);
    if (outcome instanceof NormalExecution) {
      NormalExecution execution = (NormalExecution) outcome;
      // If the output type is an uninstantiated type variable, getRuntimeClass() would throw.
      // In that case, skip the cast and return the value as-is.
      if (getOutputType() instanceof ParameterType) {
        return outcome;
      }
      Object result;
      try {
        result = getOutputType().getRuntimeClass().cast(execution.getRuntimeValue());
      } catch (ClassCastException e) {
        return new ExceptionalExecution(e, 0);
      }
      if (result != null) {
        return new NormalExecution(result, execution.getExecutionTimeNanos());
      }
    }
    return outcome;
  }
}
