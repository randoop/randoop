package randoop.field;

import java.lang.reflect.Field;
import org.checkerframework.checker.signature.qual.ClassGetName;
import randoop.operation.OperationParseException;
import randoop.types.ClassOrInterfaceType;
import randoop.types.Substitution;
import randoop.types.Type;

/**
 * Recognizes a string representation of a field as part of parsing an {@link
 * randoop.operation.Operation} that is a {@link randoop.operation.FieldGet} or {@link
 * randoop.operation.FieldSet} operation.
 */
public final class FieldParser {

  /** Do not instantiate. */
  private FieldParser() {
    throw new UnsupportedOperationException("Do not instantiate");
  }

  /**
   * Recognizes a field from a string description, using class and field name tokens, and returns a
   * {@link AccessibleField} object.
   *
   * @param descr the full string description
   * @param classname the name of the class through which the field is accessed; it is the declaring
   *     type of the result
   * @param fieldname the name of the field, as returned by {@link AccessibleField#getParsableName}.
   *     If a supertype of {@code classname} declares the field, then the field name is qualified by
   *     the name of that supertype.
   * @return the {@link AccessibleField} for the given class and field name
   * @throws OperationParseException if either name is malformed or incorrect
   */
  @SuppressWarnings("signature") // parsing
  public static AccessibleField parse(
      String descr, @ClassGetName String classname, String fieldname)
      throws OperationParseException {
    String errorPrefix = "Error when parsing field " + descr + ".";
    ClassOrInterfaceType classType;
    try {
      classType = (ClassOrInterfaceType) Type.forName(classname);
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      String msg = errorPrefix + " Class for field " + descr + " not found: " + e.getMessage();
      throw new OperationParseException(msg, e);
    }

    String whitespacePattern = ".*\\s+.*";
    if (fieldname.matches(whitespacePattern)) {
      String msg =
          errorPrefix + " The field name " + fieldname + " has unexpected whitespace characters.";
      throw new OperationParseException(msg);
    }

    Class<?> declaringClass = classType.getRuntimeClass();
    String simpleName = fieldname;
    int lastDotPos = fieldname.lastIndexOf('.');
    if (lastDotPos >= 0) {
      String supertypeName = fieldname.substring(0, lastDotPos);
      simpleName = fieldname.substring(lastDotPos + 1);
      Class<?> supertype;
      try {
        supertype = Class.forName(supertypeName, false, declaringClass.getClassLoader());
      } catch (ClassNotFoundException | NoClassDefFoundError e) {
        String msg = errorPrefix + " Class for field " + descr + " not found: " + e.getMessage();
        throw new OperationParseException(msg, e);
      }
      if (!supertype.isAssignableFrom(declaringClass)) {
        String msg =
            errorPrefix + " " + supertypeName + " is not a supertype of " + classname + ".";
        throw new OperationParseException(msg);
      }
      declaringClass = supertype;
    }

    Field field = fieldForName(declaringClass, simpleName);
    if (field == null) {
      String msg =
          errorPrefix
              + " The field name \""
              + fieldname
              + "\" is not a field of the class "
              + "\""
              + classname
              + "\".";
      throw new OperationParseException(msg);
    }

    return new AccessibleField(field, classType);
  }

  /**
   * Returns the type of a field, as a member of {@link AccessibleField#getDeclaringType()}. If that
   * type inherits the field from a generic class, then the result is instantiated by the type
   * arguments of the generic class, or is erased if that type extends the raw class.
   *
   * @param accessibleField a field
   * @return the type of the field
   */
  public static Type getFieldType(AccessibleField accessibleField) {
    Field field = accessibleField.getRawField();
    Type fieldType = Type.forType(field.getGenericType());
    ClassOrInterfaceType accessType = accessibleField.getDeclaringType();
    if (accessibleField.isStatic() || accessType.runtimeClassIs(field.getDeclaringClass())) {
      return fieldType;
    }
    ClassOrInterfaceType declaringType = ClassOrInterfaceType.forClass(field.getDeclaringClass());
    if (!declaringType.isGeneric()) {
      return fieldType;
    }
    Substitution substitution = accessType.getInstantiatingSubstitution(declaringType);
    return substitution == null
        ? Type.forType(field.getType())
        : fieldType.substitute(substitution);
  }

  /**
   * Searches the field list of a class for a field that has the given name.
   *
   * @param type class object
   * @param fieldName field name for which to search the class
   * @return field of the class with the given name
   */
  private static Field fieldForName(Class<?> type, String fieldName) {
    for (Field f : type.getDeclaredFields()) {
      if (fieldName.equals(f.getName())) {
        return f;
      }
    }
    return null;
  }
}
