package randoop.operation;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.stream.Collectors;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.main.GenInputsAbstract;
import randoop.reflection.AccessibilityPredicate;
import randoop.reflection.AccessibilityPredicate.PackageAccessibilityPredicate;
import randoop.reflection.RawSignature;
import randoop.sequence.Variable;
import randoop.types.ClassOrInterfaceType;
import randoop.types.GenericClassType;
import randoop.types.InstantiatedType;
import randoop.types.Substitution;
import randoop.types.Type;
import randoop.types.TypeArgument;

/**
 * Creates the source code for the receiver of a method call or a field access.
 *
 * <p>An operation names a specific member, such as the field {@code Base.f}, and the output type of
 * that member. In source code, the static type of the receiver determines which member {@code x.f}
 * denotes, and the type of that member. If {@code x} has type {@code Derived}, then {@code x.f}
 * might be the field {@code Derived.f}. In such a case, the source code must be {@code ((Base)
 * x).f}.
 */
public final class ReceiverCaster {

  /** Do not instantiate. */
  private ReceiverCaster() {
    throw new Error("Do not instantiate");
  }

  /**
   * Returns source code for the receiver of an access to {@code member}: the name of {@code
   * receiver}, preceded by a cast only if the cast is needed.
   *
   * @param member a non-static method or field
   * @param formalType the type of the receiver in the operation that accesses {@code member}
   * @param outputType the type of the variable to which the generated code assigns the result, or
   *     void if the generated code does not use a result
   * @param receiver the variable whose value is the receiver
   * @return source code for the receiver, such as {@code "x"} or {@code "((Base) x)"}
   */
  public static String toCode(Member member, Type formalType, Type outputType, Variable receiver) {
    String name = receiver.getName();
    Type variableType = receiver.getType();
    // If the class of the receiver does not declare a field, then it might hide the field.
    boolean mightHide =
        member instanceof Field && !variableType.runtimeClassIs(member.getDeclaringClass());
    if ((variableType.equals(formalType) && !mightHide)
        || !(variableType instanceof ClassOrInterfaceType)
        || !(formalType instanceof ClassOrInterfaceType)) {
      return name;
    }
    String castType;
    try {
      castType =
          getCastType(
              member,
              (ClassOrInterfaceType) formalType,
              outputType,
              (ClassOrInterfaceType) variableType);
    } catch (LinkageError | TypeNotPresentException e) {
      // A class that the receiver's class mentions is absent at run time, so reflection cannot
      // determine whether a cast is needed.
      return name;
    }
    return castType == null ? name : "((" + castType + ") " + name + ")";
  }

  /**
   * Returns source code for the type to which generated code must cast a receiver, or null if it
   * needs no cast. Also returns null if a cast is needed, but generated code cannot name the class
   * of any suitable type.
   *
   * @param member a non-static method or field
   * @param formalType the type of the receiver in the operation that accesses {@code member}
   * @param outputType the output type of the operation
   * @param variableType the type of the receiver variable, which is assignable to {@code
   *     formalType}
   * @return source code for the type to which to cast the receiver, or null
   */
  private static @Nullable String getCastType(
      Member member,
      ClassOrInterfaceType formalType,
      Type outputType,
      ClassOrInterfaceType variableType) {
    if (denotes(variableType, member, outputType)) {
      return null;
    }
    String testPackage = GenInputsAbstract.junit_package_name;
    AccessibilityPredicate accessibility =
        new PackageAccessibilityPredicate(testPackage == null ? "" : testPackage);
    // True if formalType is not the class that declares the field, and formalType hides the field
    // or might hide it.
    boolean formalTypeHides =
        member instanceof Field && !denotesField(formalType.getRuntimeClass(), (Field) member);
    if (!formalTypeHides && accessibility.isAccessible(formalType.getRuntimeClass())) {
      return toAccessibleName(formalType, accessibility);
    }
    // Generated code cannot use formalType.  For example, an accessible abstract class inherits the
    // member from a package-private interface.
    for (ClassOrInterfaceType supertype : variableType.getSupertypesStrict()) {
      if (accessibility.isAccessible(supertype.getRuntimeClass())
          && (formalTypeHides || supertype.isSubtypeOfOrEqualTo(formalType))
          && denotes(supertype, member, outputType)) {
        return toAccessibleName(supertype, accessibility);
      }
    }
    return null;
  }

  /**
   * Returns source code for {@code type}, but with a wildcard in place of each type argument that a
   * test cannot name. For example, returns {@code "Map<?,java.lang.String>"} for {@code Map<Hidden,
   * String>}, if {@code Hidden} is inaccessible.
   *
   * <p>A cast to the result gives the same type as a cast to {@code type} to each member that an
   * operation uses, because the types in an operation do not mention an inaccessible class. By
   * contrast, a cast to a raw type would erase the type of every member.
   *
   * @param type a type whose class is accessible
   * @param accessibility determines which classes a test can name
   * @return source code for {@code type} or for a supertype of it that has the same class, or null
   *     if source code cannot name the class, such as a local class
   */
  private static @Nullable String toAccessibleName(
      ClassOrInterfaceType type, AccessibilityPredicate accessibility) {
    if (type.getCanonicalName() == null) {
      return null;
    }
    if (accessibility.isAccessible(type)) {
      return type.getFqName();
    }
    ClassOrInterfaceType enclosingType = type.getEnclosingType();
    String className =
        enclosingType == null
            ? type.getCanonicalName()
            : toAccessibleName(enclosingType, accessibility) + "." + type.getSimpleName();
    List<TypeArgument> arguments = type.getTypeArguments();
    if (arguments.isEmpty()) {
      return className;
    }
    return arguments.stream()
        .map(argument -> accessibility.isAccessible(argument) ? argument.getFqName() : "?")
        .collect(Collectors.joining(",", className + "<", ">"));
  }

  /**
   * Returns true if, for an expression {@code x} of type {@code receiverType}, the source code
   * {@code x.name} denotes {@code member} (or a method that overrides it) and its value can be
   * assigned to a variable of type {@code outputType}.
   *
   * @param receiverType the static type of a receiver
   * @param member a non-static method or field
   * @param outputType the output type of the operation that accesses {@code member}
   * @return true if a receiver of type {@code receiverType} needs no cast
   */
  private static boolean denotes(
      ClassOrInterfaceType receiverType, Member member, Type outputType) {
    Class<?> receiverClass = receiverType.getRuntimeClass();
    if (!isInherited(member, receiverClass)) {
      return false;
    }
    if (member instanceof Method) {
      return denotesMethod(receiverType, (Method) member, outputType);
    }
    Field field = (Field) member;
    return denotesField(receiverClass, field)
        && (isErasureAssignable(field.getType(), outputType)
            || !isRawSupertype(field.getDeclaringClass(), receiverType));
  }

  /**
   * Returns true if {@code c} inherits (or declares) {@code member}, supposing that no class hides
   * or overrides it. A class in another package does not inherit a package-private member, nor does
   * any subclass of such a class.
   *
   * @param member a non-private member of a superclass or superinterface of {@code c}, or of {@code
   *     c} itself
   * @param c a class
   * @return true if {@code c} inherits {@code member}
   */
  public static boolean isInherited(Member member, Class<?> c) {
    int modifiers = member.getModifiers();
    if (Modifier.isPublic(modifiers) || Modifier.isProtected(modifiers)) {
      return true;
    }
    Class<?> declaringClass = member.getDeclaringClass();
    for (Class<?> superclass = c;
        superclass != null && !superclass.equals(declaringClass);
        superclass = superclass.getSuperclass()) {
      if (!isSamePackage(superclass, declaringClass)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns true if {@code x.name} denotes {@code field}, where the type of {@code x} is {@code c}
   * and {@code name} is the name of {@code field}. Returns false if {@code c} hides the field, or
   * if {@code x.name} is ambiguous. Also returns false if reflection cannot determine what {@code
   * x.name} denotes, because the type of some field is absent at run time. Then, a cast of {@code
   * x} to a supertype might help.
   *
   * @param c a class
   * @param field a field of {@code c} or of a supertype of it
   * @return true if {@code x.name} is known to denote {@code field}
   */
  private static boolean denotesField(Class<?> c, Field field) {
    try {
      return findFields(c, field.getName()).equals(Collections.singleton(field));
    } catch (LinkageError e) {
      return false;
    }
  }

  /**
   * Returns each field that {@code x.name} might denote, where the type of {@code x} is {@code c}.
   * If the result contains more than one field, then {@code x.name} is ambiguous.
   *
   * <p>A field hides each field of the same name in a supertype, even if it is not accessible or
   * has a different type.
   *
   * @param c a class
   * @param name the name of a field
   * @return each field that {@code name} might denote in {@code c}, as a new, modifiable set
   * @throws LinkageError if a type is absent at run time, so whether {@code c} or a supertype of it
   *     declares the field is unknown
   */
  public static Set<Field> findFields(Class<?> c, String name) {
    Set<Field> result = new HashSet<>();
    Set<Class<?>> visited = new HashSet<>();
    Queue<Class<?>> worklist = new ArrayDeque<>();
    worklist.add(c);
    while (!worklist.isEmpty()) {
      Class<?> current = worklist.remove();
      if (!visited.add(current)) {
        continue;
      }
      Field declared = findDeclaredField(current, name);
      if (declared == null) {
        worklist.addAll(getDirectSupertypes(current));
      } else {
        result.add(declared);
      }
    }
    return result;
  }

  /**
   * Returns the field named {@code name} that {@code c} declares, or null if there is none. If
   * reflection cannot list the fields of {@code c}, because the type of some field is absent at run
   * time, then this method finds only a public field, and otherwise throws an exception, because
   * {@code c} might declare a non-public field named {@code name}.
   *
   * <p>Ignores a synthetic field, such as {@code this$0} in an inner class. Source code cannot name
   * it, and it does not hide a field of a supertype.
   *
   * @param c a class
   * @param name the name of a field
   * @return the field named {@code name} that {@code c} declares, or null
   * @throws LinkageError if a type is absent at run time, so whether {@code c} declares the field
   *     is unknown
   */
  private static @Nullable Field findDeclaredField(Class<?> c, String name) {
    try {
      for (Field field : c.getDeclaredFields()) {
        if (field.getName().equals(name) && !field.isSynthetic()) {
          return field;
        }
      }
      return null;
    } catch (LinkageError e) {
      try {
        // getField reads only public fields, so it succeeds if only the type of a non-public field
        // is absent. It searches c before the supertypes of c.
        Field field = c.getField(name);
        if (field.getDeclaringClass().equals(c) && !field.isSynthetic()) {
          return field;
        }
      } catch (NoSuchFieldException e2) {
        // Fall through: a non-public field might exist.
      }
      throw e;
    }
  }

  /**
   * Returns true if a test can access {@code field} as a member of {@code c}. Returns false if the
   * declaring class of the field is inaccessible and every accessible class through which the test
   * could access the field hides it. Then {@code x.name} would denote a different field, and no
   * cast of {@code x} would help.
   *
   * @param field a non-static field of {@code c} or of a supertype of it
   * @param c an accessible class
   * @param accessibility determines which classes a test can name
   * @return true if source code in a test can denote {@code field}
   */
  public static boolean canDenoteField(
      Field field, Class<?> c, AccessibilityPredicate accessibility) {
    if (accessibility.isAccessible(field.getDeclaringClass())) {
      return true;
    }
    try {
      // A test can cast the receiver to a supertype.
      for (Class<?> qualifier : getSupertypesInclusive(c)) {
        if (accessibility.isAccessible(qualifier)
            && isInherited(field, qualifier)
            && denotesField(qualifier, field)) {
          return true;
        }
      }
    } catch (LinkageError e) {
      // A class that is needed to determine accessibility is absent at run time.
      return false;
    }
    return false;
  }

  /**
   * Returns true if a call to {@code method} on a receiver of type {@code receiverType} compiles,
   * and its result can be assigned to a variable of type {@code outputType}. Assumes that {@code
   * receiverType} inherits {@code method} if it does not override it.
   *
   * <p>If a method overrides {@code method}, the call can denote the overriding method. That is
   * harmless unless a test cannot access the overriding method, or the type of the call is not
   * assignable to {@code outputType}.
   *
   * @param receiverType the static type of a receiver
   * @param method a non-static method
   * @param outputType the output type of the operation that calls {@code method}
   * @return true if a call on a receiver of type {@code receiverType} needs no cast
   */
  private static boolean denotesMethod(
      ClassOrInterfaceType receiverType, Method method, Type outputType) {
    Class<?> receiverClass = receiverType.getRuntimeClass();
    Class<?> declaringClass = method.getDeclaringClass();
    boolean isImplemented = false;
    // Each class whose declaration of the method overrides the declarations in its strict
    // supertypes.
    List<Class<?>> overriders = new ArrayList<>();
    overriders.add(declaringClass);
    for (Class<?> c : getSupertypesInclusive(receiverClass)) {
      boolean isOverridden =
          overriders.stream().anyMatch(o -> !o.equals(c) && c.isAssignableFrom(o));
      for (Method m : c.getDeclaredMethods()) {
        if (!m.getName().equals(method.getName())
            || !Arrays.equals(m.getParameterTypes(), method.getParameterTypes())) {
          continue;
        }
        if (!Modifier.isAbstract(m.getModifiers())) {
          isImplemented = true;
        }
        // The compiler ignores a synthetic method, such as a bridge method.
        if (isOverridden || m.isSynthetic()) {
          continue;
        }
        overriders.add(c);
        if (!Modifier.isPublic(m.getModifiers()) && !isSamePackage(c, declaringClass)) {
          // `method` is not public either, so the test is in the package of `declaringClass`.
          return false;
        }
        boolean isAssignable =
            isRawSupertype(c, receiverType)
                ? isErasureAssignable(m.getReturnType(), outputType)
                : !isErasedOverride(m, method) || isResultAssignable(receiverType, m, outputType);
        if (!isAssignable) {
          return false;
        }
      }
    }

    // If a class is not abstract, then javac does not search its superinterfaces for an abstract
    // method.  Such a class lacks an implementation of a method if the class was compiled with a
    // version of the interface that did not contain the method.
    return isImplemented
        || !declaringClass.isInterface()
        || Modifier.isAbstract(receiverClass.getModifiers());
  }

  /**
   * Returns true if the supertype of {@code type} whose class is {@code c} is a raw type. Then, for
   * a receiver of type {@code type}, the type of each member that {@code c} declares is the erasure
   * of its declared type. For example, for {@code class Sub extends Box}, where {@code Box} is
   * generic, this returns true if {@code c} is {@code Box} and {@code type} is {@code Sub}.
   *
   * @param c the class of {@code type}, or a superclass or superinterface of it
   * @param type a type
   * @return true if the supertype of {@code type} whose class is {@code c} is a raw type
   */
  private static boolean isRawSupertype(Class<?> c, ClassOrInterfaceType type) {
    // For an inner class of a generic class, `isGeneric()` returns true.
    if (!ClassOrInterfaceType.forClass(c).isGeneric()) {
      return false;
    }
    // Every supertype of a raw type is erased, even a supertype of a non-generic supertype.
    // `getSupertypesInclusive()` erases only up to the first non-generic supertype.
    for (ClassOrInterfaceType supertype : type.getSupertypesInclusive()) {
      if (supertype.isRawtype() && c.isAssignableFrom(supertype.getRuntimeClass())) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns true if the erased type of a member is assignable to a variable of type {@code
   * outputType}, possibly by an unchecked conversion.
   *
   * @param erasure the erasure of the declared type of a member
   * @param outputType a type
   * @return true if {@code erasure} is assignable to {@code outputType}
   */
  private static boolean isErasureAssignable(Class<?> erasure, Type outputType) {
    return outputType.isVoid()
        || outputType.isGeneric()
        || outputType.getRuntimeClass().isAssignableFrom(erasure);
  }

  /**
   * Returns true if {@code overrider} overrides the erasure of {@code method} rather than {@code
   * method} itself. Only for such an override does Java permit a return type that is not assignable
   * to the return type of the overridden method. There are two cases:
   *
   * <ul>
   *   <li>The signature of {@code overrider} is the erasure of the signature of {@code method} but
   *       is not the same as it. For example, {@code Object m(Object)} can override {@code <T> T
   *       m(T)}.
   *   <li>The class that declares {@code overrider} extends or implements a raw type. For example,
   *       in {@code class C implements Supplier}, {@code Object get()} can override {@code T
   *       get()}, even though the signatures (which do not include the return type) are the same.
   * </ul>
   *
   * @param overrider a method that overrides {@code method} and has the same erased parameter types
   * @param method a method
   * @return true if {@code overrider} overrides the erasure of {@code method}
   */
  private static boolean isErasedOverride(Method overrider, Method method) {
    return (!hasGenericSignature(overrider) && hasGenericSignature(method))
        || isRawSupertype(
            method.getDeclaringClass(),
            ClassOrInterfaceType.forClass(overrider.getDeclaringClass()));
  }

  /**
   * Returns true if the signature of {@code method} (its type parameters and formal parameter
   * types, but not its return type) differs from its erasure.
   *
   * @param method a method
   * @return true if the signature of {@code method} differs from its erasure
   */
  private static boolean hasGenericSignature(Method method) {
    return method.getTypeParameters().length > 0
        || !Arrays.equals(method.getGenericParameterTypes(), method.getParameterTypes());
  }

  /**
   * Returns true if the result of a call to {@code method} on a receiver of type {@code
   * receiverType} can be assigned to a variable of type {@code outputType}.
   *
   * @param receiverType the static type of a receiver
   * @param method a method that has no type parameters and that {@code receiverType} inherits or
   *     declares
   * @param outputType a type
   * @return true if the result of a call to {@code method} is assignable to {@code outputType}
   */
  private static boolean isResultAssignable(
      ClassOrInterfaceType receiverType, Method method, Type outputType) {
    if (outputType.isVoid() || outputType.isGeneric()) {
      return true;
    }
    Type returnType = Type.forType(method.getGenericReturnType());
    if (returnType.isRawtype()) {
      // An unchecked conversion makes a raw type assignable to any instantiation of a supertype.
      return outputType.getRuntimeClass().isAssignableFrom(method.getReturnType());
    }
    if (returnType.isGeneric()) {
      ClassOrInterfaceType declaringType =
          ClassOrInterfaceType.forClass(method.getDeclaringClass());
      InstantiatedType supertype =
          declaringType instanceof GenericClassType
              ? receiverType.getMatchingSupertype((GenericClassType) declaringType)
              : null;
      Substitution substitution = supertype == null ? null : supertype.getTypeSubstitution();
      if (substitution == null) {
        return false;
      }
      returnType = returnType.substitute(substitution);
    }
    return outputType.isAssignableFrom(returnType);
  }

  /**
   * Returns {@code c} and each of its superclasses and superinterfaces.
   *
   * @param c a class
   * @return {@code c} and each of its supertypes, in breadth-first order
   */
  private static Set<Class<?>> getSupertypesInclusive(Class<?> c) {
    Set<Class<?>> result = new LinkedHashSet<>();
    Queue<Class<?>> worklist = new ArrayDeque<>();
    worklist.add(c);
    while (!worklist.isEmpty()) {
      Class<?> current = worklist.remove();
      if (result.add(current)) {
        worklist.addAll(getDirectSupertypes(current));
      }
    }
    return result;
  }

  /**
   * Returns the superclass of {@code c}, if any, and each direct superinterface of {@code c}.
   *
   * @param c a class
   * @return the direct supertypes of {@code c}
   */
  private static List<Class<?>> getDirectSupertypes(Class<?> c) {
    List<Class<?>> result = new ArrayList<>();
    Class<?> superclass = c.getSuperclass();
    if (superclass != null) {
      result.add(superclass);
    }
    Collections.addAll(result, c.getInterfaces());
    return result;
  }

  /**
   * Returns true if the two classes are in the same package.
   *
   * @param c1 a class
   * @param c2 a class
   * @return true if {@code c1} and {@code c2} are in the same package
   */
  private static boolean isSamePackage(Class<?> c1, Class<?> c2) {
    return Objects.equals(
        RawSignature.getPackageName(c1.getPackage()), RawSignature.getPackageName(c2.getPackage()));
  }
}
