package randoop.types;

import java.lang.reflect.Modifier;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Determines whether Randoop can use a type, given that the declaration of a class can mention a
 * type that is not on the classpath.
 *
 * <p>For example, suppose that {@code Absent} is not on the classpath. The JVM can load {@code
 * class C implements Tag<Absent>} and {@code class D<T extends Absent>}. However, reflection throws
 * {@link TypeNotPresentException} when it reads the generic interfaces of {@code C} or the bound of
 * {@code T}. Randoop reads them for the type of each value that it creates, so Randoop cannot use
 * {@code C} or {@code D}.
 */
public final class AbsentTypes {

  /** Do not instantiate. */
  private AbsentTypes() {
    throw new Error("Do not instantiate");
  }

  /**
   * Returns the name of a type that is not on the classpath and that makes {@code type} unusable.
   * It is mentioned by the declaration of a class that {@code type} mentions, or by the declaration
   * of a supertype or an enclosing class of such a class. The classes that a type mentions include
   * those in an array element type, a type argument, a wildcard bound, and an enclosing type.
   *
   * <p>This method does not examine the bound of a type variable that {@code type} mentions,
   * because Randoop uses only a type that instantiates the type variable.
   *
   * @param type a type
   * @return the name of an absent type that makes {@code type} unusable, or null if there is none
   */
  public static @Nullable String findAbsentType(Type type) {
    if (type.isArray()) {
      return findAbsentType(((ArrayType) type).getComponentType());
    }
    if (!(type instanceof ClassOrInterfaceType)) {
      return null;
    }
    // Examine the class first, because reading the type arguments of a generic class reads the
    // bounds of its type parameters.
    try {
      readDeclaration(type.getRuntimeClass());
    } catch (TypeNotPresentException e) {
      return e.typeName();
    }
    for (TypeArgument argument : ((ClassOrInterfaceType) type).getTypeArgumentsWithEnclosing()) {
      ReferenceType argumentType =
          argument instanceof WildcardArgument
              ? ReferenceBound.asReferenceType(((WildcardArgument) argument).getTypeBound())
              : ((ReferenceArgument) argument).getReferenceType();
      String absentType = argumentType == null ? null : findAbsentType(argumentType);
      if (absentType != null) {
        return absentType;
      }
    }
    return null;
  }

  /**
   * Reads the type parameters and the generic supertypes of a class, of each of its supertypes, and
   * of each class that encloses it as an inner class.
   *
   * @param c a class
   * @throws TypeNotPresentException if one of the declarations mentions a type that is not on the
   *     classpath
   */
  private static void readDeclaration(Class<?> c) {
    for (java.lang.reflect.TypeVariable<?> typeParameter : c.getTypeParameters()) {
      typeParameter.getBounds();
    }
    c.getGenericSuperclass();
    c.getGenericInterfaces();

    Class<?> superclass = c.getSuperclass();
    if (superclass != null) {
      readDeclaration(superclass);
    }
    for (Class<?> superinterface : c.getInterfaces()) {
      readDeclaration(superinterface);
    }
    if (c.isMemberClass() && !Modifier.isStatic(c.getModifiers())) {
      readDeclaration(c.getDeclaringClass());
    }
  }
}
