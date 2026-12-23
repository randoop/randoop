package randoop.types;

import java.lang.reflect.MalformedParameterizedTypeException;
import java.util.HashSet;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Determines whether reflection can read the declarations on which a type depends.
 *
 * <p>For example, suppose that {@code Absent} is not on the classpath. The JVM can load {@code
 * class C implements Tag<Absent>} and {@code class D<T extends Absent>}. However, reflection throws
 * {@link TypeNotPresentException} when it reads the generic interfaces of {@code C} or the bound of
 * {@code T}. Randoop reads the supertypes of a type whenever it tests assignability, and it reads
 * the bounds of the type parameters of a generic class even to print the type. Therefore, using
 * {@code C} or {@code D} would make Randoop abort.
 */
public final class UnreadableTypes {

  /** Do not instantiate. */
  private UnreadableTypes() {
    throw new Error("Do not instantiate");
  }

  /**
   * Returns a description of the failure if reflection cannot read the type parameters or the
   * supertypes of a type that {@code type} mentions. The types that a type mentions are the type
   * itself, an array element type, a type argument (including one of an enclosing type), a wildcard
   * bound, and each type that a supertype mentions. All of them matter: to test whether {@code C[]}
   * is assignable to {@code Comparable<String>[]}, or whether {@code List<C>} or a subclass of
   * {@code List<C>} is assignable to {@code List<? extends Comparable<String>>}, Randoop reads the
   * supertypes of {@code C}.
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
    try {
      readDeclarations(type, new HashSet<>());
      return null;
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      return e.toString();
    }
  }

  /**
   * Reads the type parameters and the supertypes of each type that {@code type} mentions. Throws an
   * exception if reflection cannot read them.
   *
   * @param type a type
   * @param visited the classes whose supertypes this method has read; is side-effected. It contains
   *     classes rather than types because a class can mention infinitely many types, as in {@code
   *     class C<T> implements Tag<C<C<T>>>}.
   * @throws TypeNotPresentException if a declaration mentions a type that is not on the classpath
   * @throws MalformedParameterizedTypeException if a declaration gives a generic class the wrong
   *     number of type arguments
   * @throws LinkageError if a class that is needed to read a declaration cannot be loaded
   */
  private static void readDeclarations(Type type, Set<Class<?>> visited) {
    if (type.isArray()) {
      readDeclarations(((ArrayType) type).getComponentType(), visited);
      return;
    }
    if (!(type instanceof ClassOrInterfaceType)) {
      return;
    }
    ClassOrInterfaceType classType = (ClassOrInterfaceType) type;
    classType.getTypeParameters();
    readTypeArguments(classType, visited);
    // The supertypes of a raw type are erased, so reading them does not read those of its class.
    if (classType.isRawtype() || visited.add(classType.getRuntimeClass())) {
      // The supertypes of a GenericClassType are erased, but those of an InstantiatedType are not.
      ClassOrInterfaceType unerased =
          classType instanceof GenericClassType
              ? ((GenericClassType) classType).toInstantiatedType()
              : classType;
      for (ClassOrInterfaceType supertype : unerased.getSupertypesInclusive()) {
        readTypeArguments(supertype, visited);
      }
    }
  }

  /**
   * Calls {@link #readDeclarations} on each type argument of {@code type} and of its enclosing
   * types. For a wildcard, uses the bound of the wildcard.
   *
   * @param type a type
   * @param visited the classes whose supertypes {@link #readDeclarations} has read; is
   *     side-effected
   */
  private static void readTypeArguments(ClassOrInterfaceType type, Set<Class<?>> visited) {
    for (TypeArgument argument : type.getTypeArgumentsWithEnclosing()) {
      ReferenceType argumentType =
          argument instanceof WildcardArgument
              ? ReferenceBound.asReferenceType(((WildcardArgument) argument).getTypeBound())
              : ((ReferenceArgument) argument).getReferenceType();
      if (argumentType != null) {
        readDeclarations(argumentType, visited);
      }
    }
  }
}
