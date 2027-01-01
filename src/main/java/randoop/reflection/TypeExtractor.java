package randoop.reflection;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.MalformedParameterizedTypeException;
import java.lang.reflect.Method;
import java.util.Set;
import randoop.condition.RandoopSpecificationError;
import randoop.types.ClassOrInterfaceType;
import randoop.types.PrimitiveType;
import randoop.types.Type;
import randoop.types.UnreadableTypes;
import randoop.util.Log;

/**
 * {@code TypeExtractor} is a {@link ClassVisitor} that extracts both the class type, and concrete
 * types that are used in a class as either a parameter, a return type, or a field type.
 */
class TypeExtractor extends DefaultClassVisitor {

  /** The set of concrete types. */
  private final Set<Type> inputTypes;

  /** The accessibility predicate for checking whether a type is accessible in generated tests. */
  private final AccessibilityPredicate predicate;

  /**
   * Creates a visitor that adds discovered concrete types to the given set if they satisfy the
   * accessibility predicate.
   *
   * @param inputTypes the set of concrete types. A client passes a (typically empty) set, this
   *     class populates the set, and the client reads the set it passed in.
   * @param predicate the accessibility predicate
   */
  /*package*/ TypeExtractor(Set<Type> inputTypes, AccessibilityPredicate predicate) {
    super();
    this.inputTypes = inputTypes;
    this.predicate = predicate;
  }

  @Override
  public void visit(Class<?> c, ReflectionManager reflectionManager)
      throws RandoopSpecificationError {
    ClassOrInterfaceType type = ClassOrInterfaceType.forClass(c);
    if (UnreadableTypes.findReadError(type) == null) {
      addIfConcrete(type);
      reflectionManager.apply(this, c);
    } else {
      reflectionManager.applyToUnreadable(this, c);
    }
  }

  /**
   * {@inheritDoc}
   *
   * <p>Adds all concrete parameter types from the constructor to the input types set of this
   * object. For the constructor of an inner class, also adds the raw type of the outer instance,
   * which stands for every instantiation of the outer class.
   */
  @Override
  public void visit(Constructor<?> c) {
    // getGenericParameterTypes() omits the outer instance if the class file has a generic signature
    // for the constructor.
    ClassOrInterfaceType enclosingType =
        ClassOrInterfaceType.forClass(c.getDeclaringClass()).getEnclosingType();
    if (enclosingType != null) {
      addIfConcrete(enclosingType.getRawtype());
    }
    for (java.lang.reflect.Type paramType : c.getGenericParameterTypes()) {
      addIfConcrete(Type.forType(paramType));
    }
  }

  /**
   * {@inheritDoc}
   *
   * <p>Adds any concrete type among parameter and return types to the input types set of this
   * object. Avoids bridge methods, because may have rawtypes not useful in building tests.
   *
   * <p>Ignores a type that reflection cannot read, because Randoop might use {@code m} nonetheless.
   * For example, suppose that {@code Absent} is not on the classpath, and that a method in the body
   * of an enum constant overrides {@code List<?> get()} with {@code List<Absent> get()}. {@link
   * OperationExtractor} creates an operation that calls the enum's method.
   */
  @Override
  public void visit(Method m) {
    if (m.isBridge()) {
      return;
    }
    try {
      for (java.lang.reflect.Type paramType : m.getGenericParameterTypes()) {
        addIfConcrete(Type.forType(paramType));
      }
      java.lang.reflect.Type returnType = m.getGenericReturnType();
      addIfConcrete(Type.forType(returnType));
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      Log.logPrintf("Will not use types of method whose types Randoop cannot read: %s: %s%n", m, e);
    }
  }

  /**
   * {@inheritDoc}
   *
   * <p>Adds a concrete field type to the input types set of this object.
   */
  @Override
  public void visit(Field f) {
    java.lang.reflect.Type fieldType = f.getGenericType();
    addIfConcrete(Type.forType(fieldType));
  }

  /**
   * Returns true if the given general type is not generic, and, if so, adds the concrete type to
   * the input types of this object.
   *
   * @param type the general type
   */
  private void addIfConcrete(Type type) {
    if (!type.isVoid() && !type.isGeneric() && !(type.isParameterized() && type.hasWildcard())) {
      if (!predicate.isAccessible(type)) {
        return;
      }
      if (type.isPrimitive()) {
        type = ((PrimitiveType) type).toBoxedPrimitive();
      }
      Log.logPrintf("Adding %s [%s] as candidate parameter type%n", type, type.getClass());
      inputTypes.add(type);
    }
  }

  /**
   * {@inheritDoc}
   *
   * <p>Adds the class if it is concrete.
   */
  @Override
  public void visitBefore(Class<?> c) {
    if (c.getTypeParameters().length == 0) {
      inputTypes.add(ClassOrInterfaceType.forClass(c));
    }
  }
}
