package randoop.field;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.main.RandoopBug;
import randoop.operation.ReceiverCaster;
import randoop.reflection.ReflectionPredicate;
import randoop.sequence.SequenceExecutionException;
import randoop.sequence.Variable;
import randoop.types.ClassOrInterfaceType;
import randoop.types.Type;
import randoop.types.TypeTuple;

/**
 * AccessibleField represents an accessible field of a class object, which can be an instance field,
 * a static field, or a static final field. Meant to be adapted by either {@link
 * randoop.operation.FieldSet FieldSet} or {@link randoop.operation.FieldGet FieldGet} for use as a
 * {@link randoop.operation.Operation Operation}.
 */
public class AccessibleField {

  /** The reflective field, which has been made accessible. */
  private final Field field;

  /** The type of the class that declares the field. */
  private final ClassOrInterfaceType declaringType;

  /** True if the field is final. */
  private final boolean isFinal;

  /** True if the field is static. */
  private final boolean isStatic;

  /**
   * Create the public field object for the given {@code Field}.
   *
   * @param field the field
   * @param declaringType the type for the declaring class of this field
   */
  public AccessibleField(Field field, ClassOrInterfaceType declaringType) {
    this.field = field;
    this.field.setAccessible(true);
    int mods = field.getModifiers() & Modifier.fieldModifiers();
    this.isFinal = Modifier.isFinal(mods);
    this.isStatic = Modifier.isStatic(mods);
    this.declaringType = declaringType;
  }

  /**
   * Returns the declared name of the field.
   *
   * @return unqualified name of the field
   */
  public String getName() {
    return field.getName();
  }

  /**
   * Returns source code that denotes this field, such as {@code pkg.MyClass.f}, {@code x.f}, or
   * {@code ((pkg.MyClass) x).f}.
   *
   * @param declaringType the declaring type for this field
   * @param inputTypes the input types of the operation that accesses this field; if this field is
   *     not static, the first one is the type of the receiver
   * @param outputType the output type of the operation that accesses this field; it is void if the
   *     operation sets this field
   * @param inputVars the input variables of the operation; if this field is not static, the first
   *     one is the receiver
   * @return source code that denotes this field
   */
  public String toCode(
      Type declaringType, TypeTuple inputTypes, Type outputType, List<Variable> inputVars) {
    StringBuilder sb = new StringBuilder();
    if (isStatic) {
      sb.append(declaringType.getCanonicalName());
    } else {
      sb.append(ReceiverCaster.toCode(field, inputTypes.get(0), outputType, inputVars.get(0)));
    }
    return sb.append('.').append(getName()).toString();
  }

  /**
   * Returns a string descriptor of a field that can be parsed by {@link FieldParser#parse(String,
   * String, String)}.
   *
   * @param declaringType the declaring class type for this field
   * @return a String for type-field pair describing field
   */
  public String toParsableString(Type declaringType) {
    return declaringType.getBinaryName() + "." + field.getName();
  }

  /**
   * Returns the name of this field, for use in the parsable string of an operation. The name is
   * qualified by the binary name of the class that declares the field, if that is not the class of
   * {@code declaringType}. A simple name would not suffice, because in {@code declaringType} it can
   * be ambiguous or can denote a different field.
   *
   * @param declaringType the declaring type of the operation that accesses this field
   * @return a field name that {@link FieldParser#parse(String, String, String)} can parse
   */
  public String getParsableName(Type declaringType) {
    Class<?> declaringClass = field.getDeclaringClass();
    return declaringType.runtimeClassIs(declaringClass)
        ? getName()
        : declaringClass.getName() + "." + getName();
  }

  /** Returns string representation of underlying {@link java.lang.reflect.Field} object. */
  @Override
  public String toString() {
    return field.toString();
  }

  @Override
  public boolean equals(@Nullable Object obj) {
    if (this == obj) {
      return true;
    }
    if (!(obj instanceof AccessibleField)) {
      return false;
    }
    AccessibleField f = (AccessibleField) obj;
    return this.field.equals(f.field);
  }

  @Override
  public int hashCode() {
    return field.hashCode();
  }

  /**
   * Uses reflection to return the value of the field for the given object. Suppresses exceptions
   * that occur because PublicField was not correctly initialized.
   *
   * @param object instance to which field belongs, or null if field is static
   * @return reference to value of field
   * @throws RandoopBug if field access throws {@link IllegalArgumentException} or {@link
   *     IllegalAccessException}.
   */
  public Object getValue(Object object) {
    Object ret;
    try {
      ret = field.get(object);
    } catch (IllegalArgumentException e) {
      throw new SequenceExecutionException("Field access to object of wrong type: ", e);
    } catch (IllegalAccessException e) {
      throw new RandoopBug("Access control violation for field: " + field.getName(), e);
    }
    return ret;
  }

  /**
   * Uses reflection to set the value of the field for the given object. Suppresses exceptions that
   * occur because setup was incorrect.
   *
   * @param object instance to which field belongs, or null if static
   * @param value new value to assign to field
   * @throws RandoopBug if field access throws {@link IllegalArgumentException} or {@link
   *     IllegalAccessException}.
   */
  public void setValue(Object object, Object value) {
    assert !isFinal : "cannot set a final field";
    try {
      field.set(object, value);
    } catch (IllegalArgumentException e) {
      throw new SequenceExecutionException("Field set to object of wrong type", e);
    } catch (IllegalAccessException e) {
      throw new RandoopBug("Access control violation for field: ", e);
    }
  }

  /**
   * isStatic returns the default that a field is not static.
   *
   * @return false (default for a field)
   */
  public boolean isStatic() {
    return isStatic;
  }

  /**
   * Returns true if the field is final.
   *
   * @return true if the field is final
   */
  public boolean isFinal() {
    return isFinal;
  }

  /**
   * satisfies checks whether the enclosed {@link Field} object satisfies the given predicate.
   *
   * @param reflectionPredicate the {@link ReflectionPredicate} to check this.field against
   * @return true if this.field satisfies predicate.canUse(field)
   */
  public boolean satisfies(ReflectionPredicate reflectionPredicate) {
    return reflectionPredicate.test(field);
  }

  /**
   * Returns the underlying reflective {@link Field} object.
   *
   * @return the reflective field
   */
  public Field getRawField() {
    return field;
  }

  public ClassOrInterfaceType getDeclaringType() {
    return declaringType;
  }
}
