package randoop.types;

import java.lang.reflect.MalformedParameterizedTypeException;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Determines whether reflection can read the declarations on which a type depends.
 *
 * <p>For example, suppose that {@code Absent} is not on the classpath. The JVM can load {@code
 * class C implements Tag<Absent>} and {@code class D<T extends Absent>}. However, reflection throws
 * {@link TypeNotPresentException} when it reads the generic interfaces of {@code C} or the bound of
 * {@code T}. Randoop reads the supertypes of a type whenever it tests assignability, so using such
 * a type would make Randoop abort.
 */
public final class UnreadableTypes {

  /** Do not instantiate. */
  private UnreadableTypes() {
    throw new Error("Do not instantiate");
  }

  /**
   * Returns a description of the failure if reflection cannot read the type parameters or the
   * supertypes of a type that {@code type} mentions. The types that a type mentions are the type
   * itself, an array element type, a type argument, and a wildcard bound. All of them matter: to
   * test whether {@code C[]} is assignable to {@code Comparable<String>[]}, or {@code List<C>} to
   * {@code List<? extends Comparable<String>>}, Randoop reads the supertypes of {@code C}.
   *
   * <p>This method does not examine the bound of a type variable that {@code type} mentions,
   * because Randoop uses only a type that instantiates the type variable.
   *
   * @param type a type
   * @return a description of why reflection cannot read a type that {@code type} mentions, such as
   *     "java.lang.TypeNotPresentException: Type Absent not present"; or null if reflection can
   *     read them all
   */
  public static @Nullable String findReadError(Type type) {
    if (type.isArray()) {
      return findReadError(((ArrayType) type).getComponentType());
    }
    if (!(type instanceof ClassOrInterfaceType)) {
      return null;
    }
    ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
    try {
      readDeclaration(classType);
      for (TypeArgument argument : classType.getTypeArgumentsWithEnclosing()) {
        ReferenceType argumentType =
            argument instanceof WildcardArgument
                ? ReferenceBound.asReferenceType(((WildcardArgument) argument).getTypeBound())
                : ((ReferenceArgument) argument).getReferenceType();
        String error = argumentType == null ? null : findReadError(argumentType);
        if (error != null) {
          return error;
        }
      }
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      return e.toString();
    }
    return null;
  }

  /**
   * Reads the type parameters and all the supertypes of {@code type}. Throws an exception if
   * reflection cannot read them.
   *
   * @param type a type
   * @throws TypeNotPresentException if a declaration mentions a type that is not on the classpath
   * @throws MalformedParameterizedTypeException if a declaration gives a generic class the wrong
   *     number of type arguments
   * @throws LinkageError if a class that is needed to read a declaration cannot be loaded
   */
  private static void readDeclaration(ClassOrInterfaceType type) {
    type.getTypeParameters();
    if (type instanceof GenericClassType) {
      // The methods of GenericClassType that have no formal parameter return erased supertypes.
      GenericClassType genericType = (GenericClassType) type;
      for (ClassOrInterfaceType superinterface : genericType.getInterfaces(Substitution.EMPTY)) {
        superinterface.getSupertypesInclusive();
      }
      ClassOrInterfaceType superclass = genericType.getSuperclass(Substitution.EMPTY);
      if (superclass != null) {
        superclass.getSupertypesInclusive();
      }
    } else {
      type.getSupertypesInclusive();
    }
  }
}
