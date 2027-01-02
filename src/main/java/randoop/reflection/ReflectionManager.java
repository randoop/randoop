package randoop.reflection;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.MalformedParameterizedTypeException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.plumelib.util.ClassDeterministic;
import org.plumelib.util.MapsP;
import randoop.condition.RandoopSpecificationError;
import randoop.types.ClassOrInterfaceType;
import randoop.util.Log;

/**
 * ReflectionManager contains a set of visitors and an accessibility predicate. It applies each
 * visitor to each declaration (class, method, field) that satisfies the predicate.
 *
 * <p>If the class does not satisfy the predicate, then source code cannot name the class, so the
 * only visits are calls of {@link ClassVisitor#visitInaccessible} on its methods. Source code can
 * use a member of such a class through an accessible subclass that inherits the member; visiting
 * the subclass visits the member.
 *
 * <p>For a non-enum class, visits:
 *
 * <ul>
 *   <li>all methods satisfying predicate.
 *   <li>all constructors satisfying predicate.
 *   <li>all fields that satisfy predicate and are not shadowed. (A shadowed field is a member of a
 *       superclass with the same name as a field in the current class. These are accessible via
 *       reflection.)
 *   <li>inner enums satisfying predicate.
 * </ul>
 *
 * <p>For an enum, visits:
 *
 * <ul>
 *   <li>all enum constants.
 *   <li>methods of the enum satisfying predicate other than {@code values} and {@code valueOf}.
 *   <li>methods in the body of an enum constant that override a method of the enum satisfying
 *       predicate.
 * </ul>
 *
 * <p>Also calls {@link ClassVisitor#visitInaccessible} on each method that it does not visit
 * because the method, a type in its signature, or the visited class is inaccessible.
 *
 * <p>A visitor can have its own predicate, but it needs to check accessibility only for the type of
 * a field and for the types in the signature of an inherited instance method. Those types depend on
 * the class that inherits the member: they are instantiated if the superclass is parameterized, and
 * erased if the superclass is raw (JLS section 4.8). This class does not check the type of a field.
 * It visits an inherited instance method if, for each type in its signature, either the declared
 * type or its erasure is accessible.
 */
public class ReflectionManager {

  /**
   * The accessibility predicate for classes and class members.
   *
   * <p>DO NOT use this field directly (except on classes and fields)! Instead, call the methods
   * {@code isAccessible()} that are defined in this class.
   */
  private final AccessibilityPredicate predicate;

  /** The visitors to apply. */
  private final List<ClassVisitor> visitors;

  /**
   * Creates a manager object that uses the given predicate to determine which classes, methods, and
   * constructors should be visited. The list of visitors is initially empty.
   *
   * @param predicate the predicate to indicate whether classes and class members should be visited
   */
  public ReflectionManager(AccessibilityPredicate predicate) {
    this.predicate = predicate;
    this.visitors = new ArrayList<>();
  }

  /**
   * Registers a {@link ClassVisitor} for use by the {@link ReflectionManager#apply(Class)} method.
   *
   * @param visitor the {@link ClassVisitor} object to add
   */
  public void add(ClassVisitor visitor) {
    visitors.add(visitor);
  }

  /**
   * Applies the registered {@link ClassVisitor} objects of this object to the given class and its
   * members that satisfy the given predicate. Excludes fields that are shadowed by inheritance that
   * are otherwise still accessible by reflection. Each visitor is applied to each member at most
   * once.
   *
   * @param c the {@link Class} object to be visited
   * @throws RandoopSpecificationError if a specification for a member is malformed
   */
  public void apply(Class<?> c) throws RandoopSpecificationError {
    for (ClassVisitor visitor : visitors) {
      apply(visitor, c);
    }
  }

  /**
   * Applies the given {@link ClassVisitor} visitor to the class object and its members that satisfy
   * the predicate of this reflection manager. If the class does not satisfy the predicate, then
   * only calls {@link ClassVisitor#visitInaccessible} on its methods.
   *
   * <p>Sorts class members to ensure a canonical order for visits.
   *
   * @param visitor the {@link ClassVisitor} to apply to the class
   * @param c the class
   * @throws RandoopSpecificationError if a specification for a member is malformed
   */
  public void apply(ClassVisitor visitor, Class<?> c) throws RandoopSpecificationError {
    if (!predicate.isAccessible(c)) {
      Log.logPrintf("Will not use non-accessible class: %s%n", c);
      applyToInaccessible(visitor, c);
      return;
    }
    Log.logPrintf("Applying visitor %s to class %s%n", visitor, c.getName());

    visitBefore(visitor, c); // perform any previsit steps

    if (c.isEnum()) { // treat enum classes differently
      applyToEnum(visitor, c);
    } else {

      try {
        Log.logPrintf(
            "ReflectionManager.apply%n"
                + "  %s%n"
                + "  getMethods = %d%n"
                + "  getDeclaredMethods = %d%n"
                + "  visitor = %s%n",
            c,
            ClassDeterministic.getMethods(c).length,
            ClassDeterministic.getDeclaredMethods(c).length,
            visitor);
      } catch (Throwable e) {
        throw new Error(
            String.format("Problem with ReflectionManager.apply(%s, %s)", visitor, c), e);
      }

      // Methods
      // Need to call both getMethods (which returns only public methods) and also
      // getDeclaredMethods (which includes all methods declared by the class itself, but not
      // inherited ones).

      Method[] deterministicMethods = ClassDeterministic.getMethods(c);
      Set<Method> methods = new HashSet<>(MapsP.mapCapacity(deterministicMethods.length));
      for (Method m : deterministicMethods) {
        Log.logPrintf("ReflectionManager.apply considering method %s%n", m);
        methods.add(m);
        if (isAccessible(m, c)) {
          Log.logPrintf("ReflectionManager applying %s to method %s%n", visitor, m);
          applyTo(visitor, m);
        } else {
          Log.logPrintln("ReflectionManager.apply: method " + m + " is not accessible");
          visitor.visitInaccessible(m);
        }
      }
      Log.logPrintf("ReflectionManager.apply done with getMethods for class %s%n", c);

      for (Method m : ClassDeterministic.getDeclaredMethods(c)) {
        // if not duplicate and satisfies predicate
        if (!methods.contains(m)) {
          if (isAccessible(m, c)) {
            applyTo(visitor, m);
          } else {
            Log.logPrintln("ReflectionManager.apply: declared method " + m + " is not accessible");
            visitor.visitInaccessible(m);
          }
        }
      }
      Log.logPrintf("ReflectionManager.apply done with getDeclaredMethods for class %s%n", c);

      // Constructors
      for (Constructor<?> co : ClassDeterministic.getDeclaredConstructors(c)) {
        if (isAccessible(co)) {
          applyTo(visitor, co);
        }
      }

      // member types
      applyToMemberClasses(visitor, ClassDeterministic.getDeclaredClasses(c));

      // Fields
      // The set of fields declared in class c is needed to ensure we don't
      // collect inherited fields that are shadowed by a local declaration.
      Set<String> declaredNames = new TreeSet<>();
      for (Field f : ClassDeterministic.getDeclaredFields(c)) { // for fields declared by c
        declaredNames.add(f.getName());
        if (predicate.isAccessible(f)) {
          applyTo(visitor, f);
        }
      }
      for (Field f : ClassDeterministic.getFields(c)) { // for all public fields of c
        // keep a field that satisfies filter, and is not inherited and shadowed by
        // local declaration
        if (!declaredNames.contains(f.getName()) && predicate.isAccessible(f)) {
          applyTo(visitor, f);
        }
      }
    }

    visitAfter(visitor, c);
  }

  /**
   * Calls {@link ClassVisitor#visitInaccessible} on each method that {@code c} declares and on each
   * public method that {@code c} inherits. If reflection cannot list the public methods or cannot
   * list the declared methods, then uses only the other list.
   *
   * @param visitor the {@link ClassVisitor} to apply to the methods
   * @param c a class that does not satisfy the predicate of this reflection manager
   */
  private void applyToInaccessible(ClassVisitor visitor, Class<?> c) {
    Set<Method> methods = new LinkedHashSet<>();
    // Use two try blocks, because reflection might be able to read only one of the lists. For
    // example, only getMethods fails if a public method of a superclass mentions a class that is
    // not on the classpath.
    try {
      Collections.addAll(methods, ClassDeterministic.getMethods(c));
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      Log.logPrintf(
          "Cannot read the public methods of non-accessible class %s: %s%n", c.getName(), e);
    }
    try {
      Collections.addAll(methods, ClassDeterministic.getDeclaredMethods(c));
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      Log.logPrintf(
          "Cannot read the declared methods of non-accessible class %s: %s%n", c.getName(), e);
    }
    for (Method m : methods) {
      visitor.visitInaccessible(m);
    }
  }

  /**
   * Applies the given visitor to some of the members that {@link #apply(ClassVisitor, Class)} would
   * visit: the member classes, and the methods and fields that satisfy {@link
   * #isUsableMemberOfUnreadable}. A visitor calls this method instead of {@code apply} if
   * reflection cannot read the declaration of {@code c}, because Randoop can use those members
   * nonetheless. If reflection cannot read the methods and fields, this method still visits the
   * member classes.
   *
   * @param visitor the {@link ClassVisitor} to apply to the members
   * @param c a class whose declaration reflection cannot read
   * @throws RandoopSpecificationError if a specification for a member is malformed
   */
  void applyToUnreadable(ClassVisitor visitor, Class<?> c) throws RandoopSpecificationError {
    try {
      Set<Method> methods = new LinkedHashSet<>(Arrays.asList(ClassDeterministic.getMethods(c)));
      Collections.addAll(methods, ClassDeterministic.getDeclaredMethods(c));
      for (Method m : methods) {
        // `apply` does not visit the implicitly declared methods of an enum.
        boolean isImplicit =
            c.isEnum() && (m.getName().equals("values") || m.getName().equals("valueOf"));
        if (!isImplicit && isUsableMemberOfUnreadable(m) && isAccessible(m, c)) {
          applyTo(visitor, m);
        }
      }
      Set<Field> fields = new LinkedHashSet<>(Arrays.asList(ClassDeterministic.getFields(c)));
      Collections.addAll(fields, ClassDeterministic.getDeclaredFields(c));
      for (Field f : fields) {
        if (isUsableMemberOfUnreadable(f) && predicate.isAccessible(f)) {
          applyTo(visitor, f);
        }
      }
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      Log.logPrintf("Will not use methods and fields of %s: %s%n", c.getName(), e);
    }

    if (c.isEnum()) {
      // `apply` does not visit the member classes of an enum.
      return;
    }
    Class<?>[] memberClasses;
    try {
      memberClasses = ClassDeterministic.getDeclaredClasses(c);
    } catch (LinkageError e) {
      Log.logPrintf("Will not use member classes of %s: %s%n", c.getName(), e);
      return;
    }
    applyToMemberClasses(visitor, memberClasses);
  }

  /**
   * Returns true if Randoop can use {@code member} even though reflection cannot read the
   * declaration of the class under test. That is so for a static member that no generic class
   * declares. A use of an instance member needs a receiver, but Randoop does not create a value
   * whose type is unreadable. A use of a member of a generic class needs the type arguments of a
   * supertype of the class under test, or the type parameters of the class under test.
   *
   * @param member a method, constructor, or field of a class whose declaration reflection cannot
   *     read
   * @return true if Randoop can use {@code member}
   */
  static boolean isUsableMemberOfUnreadable(Member member) {
    return Modifier.isStatic(member.getModifiers())
        && !ClassOrInterfaceType.forClass(member.getDeclaringClass()).isGeneric();
  }

  /**
   * Applies the given visitor to each accessible class in {@code memberClasses}.
   *
   * @param visitor the {@link ClassVisitor} to apply to the member classes
   * @param memberClasses the member classes of some class
   * @throws RandoopSpecificationError if a specification for a member is malformed
   */
  private void applyToMemberClasses(ClassVisitor visitor, Class<?>[] memberClasses)
      throws RandoopSpecificationError {
    for (Class<?> memberClass : memberClasses) {
      if (predicate.isAccessible(memberClass)) {
        applyTo(visitor, memberClass);
      }
    }
  }

  /**
   * Applies the visitors to the constants and methods of the given enum. A method is included if it
   * is declared in the enum and satisfies the predicate, or if it is declared in the anonymous
   * class of some constant and overrides a method of the enum that satisfies the predicate. Note
   * that methods will either belong to the enum itself, or to an anonymous class attached to a
   * constant. Ordinarily, the type of the constant is the enum, but when there is an anonymous
   * class for constant e, e.getClass() returns the anonymous class. This is used to check for
   * method overrides (that could include Object methods) within the constant.
   *
   * <p>Heuristically exclude methods {@code values} and {@code valueOf} since their definition is
   * implicit, and we aren't testing Java enum implementation.
   *
   * @param visitor the {@link ClassVisitor}
   * @param c the enum class object from which constants and methods are extracted
   * @throws RandoopSpecificationError if a specification for a member is malformed
   */
  @SuppressWarnings({"GetClassOnEnum", "nullness:iterating.over.nullable"}) // c is an enum class
  private void applyToEnum(ClassVisitor visitor, Class<?> c) throws RandoopSpecificationError {
    // The methods that the bodies of the constants declare.
    List<Method> bodyMethods = new ArrayList<>();
    for (Object obj : c.getEnumConstants()) {
      Enum<?> e = (Enum<?>) obj;
      applyTo(visitor, e);
      if (!e.getClass().equals(c)) { // does constant have an anonymous class?
        Collections.addAll(bodyMethods, ClassDeterministic.getDeclaredMethods(e.getClass()));
      }
    }
    // get methods that are explicitly declared in the enum
    for (Method m : ClassDeterministic.getDeclaredMethods(c)) {
      if (isAccessible(m, c)) {
        if (!m.getName().equals("values") && !m.getName().equals("valueOf")) {
          applyTo(visitor, m);
        }
      } else {
        visitor.visitInaccessible(m);
      }
    }
    // Get any method in the body of a constant that overrides a method of the enum. The enum might
    // inherit the overridden method, which the loop above does not visit. Source code cannot call
    // any other method in the body of a constant.
    for (Method m : bodyMethods) {
      Method enumMethod = DefaultReflectionPredicate.getOverriddenEnumMethod(m, c);
      if (enumMethod != null && isAccessible(enumMethod, c)) {
        applyTo(visitor, m);
      }
    }
  }

  /**
   * Apply a visitor to a field. Does nothing if reflection cannot read the type of the field, such
   * as {@code List<Absent>} where {@code Absent} is not on the classpath.
   *
   * @param v the {@link ClassVisitor}
   * @param f the field to be visited
   */
  private void applyTo(ClassVisitor v, Field f) {
    String fieldString;
    try {
      // This reads the whole generic type of the field, as the visitors do, including each type
      // argument and each wildcard bound.
      fieldString = f.toGenericString();
    } catch (TypeNotPresentException | MalformedParameterizedTypeException | LinkageError e) {
      Log.logPrintf("Will not use field whose type Randoop cannot read: %s: %s%n", f, e);
      return;
    }
    Log.logPrintf("Visiting field %s%n", fieldString);
    v.visit(f);
  }

  /**
   * Apply a visitor to the member class.
   *
   * <p>The {@link ReflectionManager} does not apply itself to the member class, since it could
   * violate assumptions in the visitor. And, so instead allows the visitor to implement that call
   * if it is necessary.
   *
   * @param v the {@link ClassVisitor}
   * @param c the member class to be visited
   * @throws RandoopSpecificationError if a specification for a member is malformed
   */
  private void applyTo(ClassVisitor v, Class<?> c) throws RandoopSpecificationError {
    Log.logPrintf("Visiting member class %s%n", c.toString());
    v.visit(c, this);
  }

  /**
   * Apply a visitor to a constructor.
   *
   * @param v the {@link ClassVisitor}
   * @param co the constructor to be visited
   * @throws RandoopSpecificationError if a specification for the constructor is malformed
   */
  private void applyTo(ClassVisitor v, Constructor<?> co) throws RandoopSpecificationError {
    Log.logPrintf("Visiting constructor %s%n", co.toGenericString());
    v.visit(co);
  }

  /**
   * Apply a visitor to a method.
   *
   * @param v the {@link ClassVisitor}
   * @param m the method to be visited
   * @throws RandoopSpecificationError if a specification for the method is malformed
   */
  private void applyTo(ClassVisitor v, Method m) throws RandoopSpecificationError {
    // Do not call toGenericString(), which throws an error if the JVM cannot load a type argument.
    Log.logPrintf("ReflectionManager visiting method %s, visitor=%s%n", m, v);
    v.visit(m);
  }

  /**
   * Apply a visitor to an enum value.
   *
   * @param v the {@link ClassVisitor}
   * @param e the enum value to be visited
   */
  private void applyTo(ClassVisitor v, Enum<?> e) {
    Log.logPrintf("Visiting enum %s%n", e);
    v.visit(e);
  }

  /**
   * Apply a visitor to a class. Called at the beginning of {@link #apply(Class)}.
   *
   * @param v the {@link ClassVisitor}
   * @param c the class to be visited
   */
  private void visitBefore(ClassVisitor v, Class<?> c) {
    v.visitBefore(c);
  }

  /**
   * Apply a visitor to a class. Called at the end of {@link #apply(Class)}.
   *
   * @param v the {@link ClassVisitor}
   * @param c the class to be visited
   */
  private void visitAfter(ClassVisitor v, Class<?> c) {
    v.visitAfter(c);
  }

  /**
   * Returns true if a method, its parameter types, and its return type are all accessible. If
   * {@code c} inherits {@code m} and {@code m} is an instance method, then a type also counts as
   * accessible if its erasure is, because {@code c} might inherit {@code m} from a raw type.
   *
   * @param m the method to check for accessibility
   * @param c the class being visited, which declares or inherits {@code m}
   * @return true if the method, each parameter type, and the return type are all accessible; and
   *     false otherwise
   */
  private boolean isAccessible(Method m, Class<?> c) {
    if (!predicate.isAccessible(m)) {
      Log.logPrintf("Will not use non-accessible method: %s%n", m.toGenericString());
      return false;
    }
    // The signature of a static method is not erased in a raw type.
    boolean mightBeErased =
        !Modifier.isStatic(m.getModifiers()) && !m.getDeclaringClass().equals(c);
    if (!isAccessible(m.getGenericReturnType())
        && !(mightBeErased && isAccessible(m.getReturnType()))) {
      Log.logPrintf(
          "Will not use method with non-accessible return type: %s%n", m.toGenericString());
      return false;
    }
    Type[] parameterTypes = m.getGenericParameterTypes();
    Class<?>[] erasedParameterTypes = m.getParameterTypes();
    for (int i = 0; i < parameterTypes.length; i++) {
      Type p = parameterTypes[i];
      if (!isAccessible(p) && !(mightBeErased && isAccessible(erasedParameterTypes[i]))) {
        Log.logPrintf(
            "Will not use method with non-accessible parameter %s: %s%n", p, m.toGenericString());
        return false;
      }
    }
    return true;
  }

  /**
   * Returns true if a constructor and each of its parameter types are accessible.
   *
   * @param c the constructor
   * @return true if the constructor and each parameter type are accessible; false, otherwise
   */
  private boolean isAccessible(Constructor<?> c) {
    if (!predicate.isAccessible(c)) {
      Log.logPrintf("Will not use non-accessible constructor: %s%n", c.toGenericString());
      return false;
    }
    for (Type p : c.getGenericParameterTypes()) {
      if (!isAccessible(p)) {
        Log.logPrintf(
            "Will not use constructor with non-accessible parameter %s: %s%n",
            p, c.toGenericString());
        return false;
      }
    }
    return true;
  }

  /**
   * Returns true if a {@code java.lang.reflect.Type} is a type accessible to the generated tests:
   * every class that the type mentions is accessible. A type variable is accessible even if its
   * bound mentions an inaccessible class; see {@link
   * AccessibilityPredicate#isAccessible(randoop.types.Type)}.
   *
   * @param type the type to check
   * @return true if the type is accessible, false otherwise
   */
  private boolean isAccessible(Type type) {
    if (type instanceof GenericArrayType) {
      return isAccessible(((GenericArrayType) type).getGenericComponentType());
    } else if (type instanceof ParameterizedType) {
      if (!isAccessible(((ParameterizedType) type).getRawType())) {
        return false;
      }
      Type ownerType = ((ParameterizedType) type).getOwnerType();
      if (ownerType != null && !isAccessible(ownerType)) {
        return false;
      }
      for (Type argType : ((ParameterizedType) type).getActualTypeArguments()) {
        if (!isAccessible(argType)) {
          return false;
        }
      }
      return true;
    } else if (type instanceof TypeVariable) {
      return true;
    } else if (type instanceof WildcardType) {
      for (Type bound : ((WildcardType) type).getUpperBounds()) {
        if (!isAccessible(bound)) {
          return false;
        }
      }
      for (Type bound : ((WildcardType) type).getLowerBounds()) {
        if (!isAccessible(bound)) {
          return false;
        }
      }
      return true;
    }
    // If type is none of the types above, then it is a Class<?>.
    return predicate.isAccessible((Class<?>) type);
  }
}
