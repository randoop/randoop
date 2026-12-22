package randoop.operation;

import java.lang.reflect.Executable;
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
    if (variableType.equals(formalType)
        || !(variableType instanceof ClassOrInterfaceType)
        || !(formalType instanceof ClassOrInterfaceType)) {
      return name;
    }
    ClassOrInterfaceType castType;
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
    return castType == null ? name : "((" + castType.getFqName() + ") " + name + ")";
  }

  /**
   * Returns the type to which generated code must cast a receiver, or null if it needs no cast.
   * Also returns null if a cast is needed, but generated code cannot name any suitable type.
   *
   * @param member a non-static method or field
   * @param formalType the type of the receiver in the operation that accesses {@code member}
   * @param outputType the output type of the operation
   * @param variableType the type of the receiver variable, which is assignable to {@code
   *     formalType}
   * @return the type to which to cast the receiver, or null
   */
  private static @Nullable ClassOrInterfaceType getCastType(
      Member member,
      ClassOrInterfaceType formalType,
      Type outputType,
      ClassOrInterfaceType variableType) {
    if (denotes(variableType, member, formalType, outputType)) {
      return null;
    }
    String testPackage = GenInputsAbstract.junit_package_name;
    AccessibilityPredicate accessibility =
        new PackageAccessibilityPredicate(testPackage == null ? "" : testPackage);
    if (accessibility.isAccessible(formalType.getRuntimeClass())) {
      return formalType;
    }
    // The class that declares the member is not accessible.  For example, an accessible abstract
    // class inherits the member from a package-private interface.
    for (ClassOrInterfaceType supertype : variableType.getSupertypesStrict()) {
      if (accessibility.isAccessible(supertype.getRuntimeClass())
          && supertype.isSubtypeOfOrEqualTo(formalType)
          && denotes(supertype, member, formalType, outputType)) {
        return supertype;
      }
    }
    return null;
  }

  /**
   * Returns true if, for an expression {@code x} of type {@code receiverType}, the source code
   * {@code x.name} denotes {@code member} (or a method that overrides it) and its value can be
   * assigned to a variable of type {@code outputType}.
   *
   * @param receiverType the static type of a receiver
   * @param member a non-static method or field
   * @param formalType the type of the receiver in the operation that accesses {@code member}
   * @param outputType the output type of the operation
   * @return true if a receiver of type {@code receiverType} needs no cast
   */
  private static boolean denotes(
      ClassOrInterfaceType receiverType,
      Member member,
      ClassOrInterfaceType formalType,
      Type outputType) {
    Class<?> receiverClass = receiverType.getRuntimeClass();
    if (receiverType.isRawtype()
        && formalType.runtimeClassIs(receiverClass)
        && !outputType.isVoid()
        && !outputType.isGeneric()) {
      // The type of a member of a raw type is the erasure of its declared type.  An unchecked
      // conversion makes the erasure assignable to a type that has the same class.
      Class<?> erasure =
          member instanceof Method ? ((Method) member).getReturnType() : ((Field) member).getType();
      if (!erasure.equals(outputType.getRuntimeClass())) {
        return false;
      }
    }

    if (!isInherited(member, receiverClass)) {
      return false;
    }
    return member instanceof Method
        ? denotesMethod(receiverType, (Method) member, outputType)
        : findFields(receiverClass, member.getName()).equals(Collections.singleton(member));
  }

  /**
   * Returns true if {@code c} inherits (or declares) {@code member}, supposing that no class hides
   * or overrides it. A package-private member is not inherited by a class in another package, nor
   * by any subclass of such a class.
   *
   * @param member a non-private member of a superclass or superinterface of {@code c}, or of {@code
   *     c} itself
   * @param c a class
   * @return true if {@code c} inherits {@code member}
   */
  private static boolean isInherited(Member member, Class<?> c) {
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
   * Returns each field that {@code x.name} might denote, where the type of {@code x} is {@code c}.
   * If the result contains more than one field, then {@code x.name} is ambiguous.
   *
   * <p>A field hides each field of the same name in a supertype, even if it is not accessible or
   * has a different type.
   *
   * @param c a class
   * @param name the name of a field
   * @return each field that {@code name} denotes in {@code c}
   */
  private static Set<Field> findFields(Class<?> c, String name) {
    for (Field field : c.getDeclaredFields()) {
      if (field.getName().equals(name) && !field.isSynthetic()) {
        return Collections.singleton(field);
      }
    }
    Set<Field> result = new HashSet<>();
    for (Class<?> supertype : getDirectSupertypes(c)) {
      result.addAll(findFields(supertype, name));
    }
    return result;
  }

  /**
   * Returns true if a call to {@code method} on a receiver of type {@code receiverType} compiles,
   * and its result can be assigned to a variable of type {@code outputType}. Assumes that {@code
   * receiverType} inherits {@code method} if it does not override it.
   *
   * <p>If a method overrides {@code method}, the call can denote the overriding method. That is
   * harmless unless a test cannot access the overriding method, or the overriding method has a
   * return type that is not assignable to {@code outputType}.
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
    // Each class whose declaration of the method overrides the declarations in its supertypes.
    List<Class<?>> overriders = new ArrayList<>();
    overriders.add(declaringClass);
    for (Class<?> c : getSupertypesInclusive(receiverClass)) {
      boolean isOverridden = overriders.stream().anyMatch(c::isAssignableFrom);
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
        if (isErasedOverride(m, method) && !isResultAssignable(receiverType, m, outputType)) {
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
   * Returns true if the signature of {@code overrider} is the erasure of the signature of {@code
   * method} but is not the same as it. For example, {@code Object m(Object)} can override {@code
   * <T> T m(T)}. Only for such an override does Java permit a return type that is not assignable to
   * the return type of the overridden method.
   *
   * @param overrider a method that overrides {@code method} and has the same erased parameter types
   * @param method a method
   * @return true if the signature of {@code overrider} is the erasure of that of {@code method}
   */
  private static boolean isErasedOverride(Method overrider, Method method) {
    return !hasGenericSignature(overrider) && hasGenericSignature(method);
  }

  /**
   * Returns true if the signature of the given method or constructor (its type parameters and
   * formal parameter types, but not its return type) differs from its erasure.
   *
   * @param executable a method or constructor
   * @return true if the signature of {@code executable} differs from its erasure
   */
  private static boolean hasGenericSignature(Executable executable) {
    return executable.getTypeParameters().length > 0
        || !Arrays.equals(executable.getGenericParameterTypes(), executable.getParameterTypes());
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
