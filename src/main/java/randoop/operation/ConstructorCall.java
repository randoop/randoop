package randoop.operation;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import org.checkerframework.checker.nullness.qual.Nullable;
import randoop.ExceptionalExecution;
import randoop.ExecutionOutcome;
import randoop.reflection.ReflectionPredicate;
import randoop.sequence.Variable;
import randoop.types.ClassOrInterfaceType;
import randoop.types.Type;
import randoop.types.TypeArgument;
import randoop.types.TypeTuple;
import randoop.util.ConstructorReflectionCode;
import randoop.util.ReflectionExecutor;
import randoop.util.Util;

/**
 * Represents a call to a constructor. It holds a reflective {@link java.lang.reflect.Constructor}
 * object.
 *
 * <p>As an {@link Operation}, a call to constructor <i>c</i> with <i>n</i> arguments is represented
 * as <i>c</i> : [<i>t1,...,tn</i>] &rarr; <i>c</i>, where the output type <i>c</i> is also the name
 * of the class.
 */
public final class ConstructorCall extends CallableOperation {

  /** The constructor that is called by this ConstructorCall. */
  private final Constructor<?> constructor;

  /**
   * Creates object corresponding to the given reflection constructor.
   *
   * @param constructor reflective object for a constructor
   */
  public ConstructorCall(Constructor<?> constructor) {
    super();
    if (constructor == null) {
      throw new IllegalArgumentException("constructor should not be null.");
    }
    this.constructor = constructor;
    this.constructor.setAccessible(true);
  }

  /**
   * Returns what this calls.
   *
   * @return what this calls
   */
  public Constructor<?> getConstructor() {
    return this.constructor;
  }

  // `isMessage()` is not overridden: it returns false, because a constructor call has no receiver
  // argument and is not a method-call-like operation.

  @Override
  public boolean isConstructorCall() {
    return true;
  }

  @Override
  public Constructor<?> getReflectionObject() {
    return constructor;
  }

  @Override
  public String getName() {
    return "<init>";
  }

  /** Returns a string representation of this. */
  @Override
  public String toString() {
    StringJoiner b = new StringJoiner(", ", constructor.getName() + "(", ")");
    Class<?>[] types = constructor.getParameterTypes();
    for (Class<?> c : types) {
      b.add(c.getName());
    }
    return b.toString();
  }

  /**
   * Adds code for calling this to the given {@link StringBuilder}.
   *
   * @param inputVars the list of actual arguments to for the call
   * @param sb the StringBuilder to which the output is appended
   * @see TypedClassOperation#appendCode(List, StringBuilder)
   */
  @Override
  public void appendCode(
      Type declaringType,
      TypeTuple inputTypes,
      Type outputType,
      List<Variable> inputVars,
      StringBuilder sb) {
    appendCode(declaringType, inputTypes, outputType, inputVars, CallForm.PLAIN, sb);
  }

  @Override
  /*package*/ void appendCode(
      Type declaringType,
      TypeTuple inputTypes,
      Type outputType,
      List<Variable> inputVars,
      CallForm form,
      StringBuilder sb) {
    assert declaringType instanceof ClassOrInterfaceType : "constructor must be member of class";

    ClassOrInterfaceType declaringClassType = (ClassOrInterfaceType) declaringType;

    boolean isMemberClass = declaringClassType.isMemberClass();
    assert Util.implies(isMemberClass, !inputVars.isEmpty());

    // If a class is a non-static member class, the
    // runtime signature of the constructor has an additional argument
    // (as the first argument) corresponding to the owning object. When printing
    // it out as source code, we need to treat it as a special case: instead
    // of printing "new Foo(x,y,z)" we have to print "x.new Foo(y,z)".
    sb.append(form.resultCast);
    if (isMemberClass) {
      appendQualifiedNew(declaringClassType, inputTypes.get(0), inputVars.get(0), form, sb);
    } else {
      sb.append("new ")
          .append(form.typeArguments)
          .append(
              form.isRaw ? declaringClassType.getCanonicalName() : declaringClassType.getFqName());
    }

    StringJoiner arguments = new StringJoiner(", ", "(", ")");
    for (int i = (isMemberClass ? 1 : 0); i < inputVars.size(); i++) {
      // We cast whenever the variable and input types are not identical.
      String cast;
      if (inputVars.get(i).getType().equals(inputTypes.get(i))) {
        cast = "";
      } else {
        // Cast if the argument and formal parameter types are not identical.
        cast = "(" + inputTypes.get(i).getFqName() + ")";
      }
      String param = getArgumentString(inputVars.get(i));
      arguments.add(form.getInputCast(i) + cast + param);
    }
    sb.append(arguments.toString());
  }

  /**
   * Appends the part of an inner class instance creation that precedes the arguments, such as
   * {@code outer0.new Inner<java.lang.String>}.
   *
   * @param innerType the type of the object to create
   * @param outerType the enclosing type of {@code innerType}
   * @param outer the variable that holds the outer instance
   * @param form the form of the constructor call; this method uses its type arguments and whether
   *     it names the raw class, but ignores its casts
   * @param sb the StringBuilder to which this method appends the code
   */
  private static void appendQualifiedNew(
      ClassOrInterfaceType innerType,
      Type outerType,
      Variable outer,
      CallForm form,
      StringBuilder sb) {
    // The Java language looks up the simple name of the inner class in the static type of the outer
    // instance.  A cast is needed if the name does not denote the inner class there.
    boolean needsCast =
        !inheritsMemberClass(outer.getType().getRuntimeClass(), innerType.getRuntimeClass());
    boolean isRawOuter =
        !needsCast
            && ((ClassOrInterfaceType) outer.getType())
                .hasRawSupertype(outerType.getRuntimeClass());
    if (form.isRaw && outerType.isParameterized() && !isRawOuter) {
      // If the outer class is generic, the Java language permits a raw inner class only if the
      // outer instance has a raw type.
      needsCast = true;
    }
    if (needsCast) {
      String castType = form.isRaw ? outerType.getCanonicalName() : outerType.getFqName();
      sb.append("((").append(castType).append(") ").append(outer).append(")");
    } else {
      sb.append(outer);
    }
    sb.append(".new ").append(form.typeArguments).append(innerType.getSimpleName());

    // If the outer instance has a parameterized type, the Java language requires the type arguments
    // of a generic inner class.  If the outer instance has a raw type, or its type is a subclass of
    // the raw outer class as in `class Sub extends Outer`, the Java language forbids them.
    List<TypeArgument> typeArguments = innerType.getTypeArguments();
    if (!typeArguments.isEmpty() && !isRawOuter && !form.isRaw) {
      StringJoiner joiner = new StringJoiner(",", "<", ">");
      for (TypeArgument typeArgument : typeArguments) {
        joiner.add(typeArgument.getFqName());
      }
      sb.append(joiner);
    }
  }

  /**
   * Returns true if the simple name of {@code memberClass} denotes {@code memberClass} in {@code
   * c}. This is false if {@code c}, or a class between {@code c} and the declaring class of {@code
   * memberClass}, hides {@code memberClass} or does not inherit it because it is package-private.
   * It is also false if an interface makes the name ambiguous.
   *
   * @param c the declaring class of {@code memberClass}, or a subclass of that class
   * @param memberClass an inner class
   * @return true if the simple name of {@code memberClass} denotes {@code memberClass} in {@code c}
   */
  private static boolean inheritsMemberClass(Class<?> c, Class<?> memberClass) {
    String name = memberClass.getSimpleName();
    int accessModifiers = Modifier.PUBLIC | Modifier.PROTECTED | Modifier.PRIVATE;
    boolean isPackagePrivate = (memberClass.getModifiers() & accessModifiers) == 0;
    // An inner class is not a member of an interface, so its declaring class is a superclass of c.
    for (Class<?> k = c;
        k != null && !k.equals(memberClass.getDeclaringClass());
        k = k.getSuperclass()) {
      if (hasMemberClass(k, name, new HashSet<>())
          || (isPackagePrivate && !Objects.equals(k.getPackage(), memberClass.getPackage()))) {
        return false;
      }
    }
    return true;
  }

  /**
   * Returns true if {@code c} declares a member class or interface named {@code name}, or inherits
   * one from a superinterface. Ignores the superclasses of {@code c}.
   *
   * <p>Also returns true if reflection does not provide the member classes of {@code c} or of a
   * superinterface, or their simple names. That result is safe: it leads to a cast that is legal
   * even if it is not needed.
   *
   * @param c a class or interface
   * @param name the simple name of a class
   * @param visited the types that this search has already examined; this method adds to it
   * @return true if {@code c} or one of its unvisited superinterfaces declares, or might declare, a
   *     member class or interface named {@code name}
   */
  private static boolean hasMemberClass(Class<?> c, String name, Set<Class<?>> visited) {
    if (!visited.add(c)) {
      return false;
    }
    try {
      for (Class<?> memberClass : c.getDeclaredClasses()) {
        if (memberClass.getSimpleName().equals(name)) {
          return true;
        }
      }
    } catch (LinkageError | InternalError e) {
      // A LinkageError means that a member class depends on a class that is absent at run time.
      // On Java 8, getSimpleName() throws InternalError if the binary name of a member class does
      // not follow javac's conventions, as for some classes that the Scala compiler creates.
      return true;
    }
    for (Class<?> superinterface : c.getInterfaces()) {
      if (hasMemberClass(superinterface, name, visited)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Returns true if the argument is a call to the same constructor.
   *
   * @param o an object
   * @return true if o is a ConstructorCall referring to same constructor object; false otherwise
   */
  @Override
  public boolean equals(@Nullable Object o) {
    if (this == o) {
      return true;
    }
    if (!(o instanceof ConstructorCall)) {
      return false;
    }
    ConstructorCall other = (ConstructorCall) o;
    return this.constructor.equals(other.constructor);
  }

  @Override
  public int hashCode() {
    return this.constructor.hashCode();
  }

  @Override
  public ExecutionOutcome execute(Object[] input) {

    // if this is a constructor from a non-static inner class, then first argument must
    // be a superclass object that is non-null.  If null, then code should throw NPE, but
    // reflection class will happily create the object. So, we have to add the correct behavior.
    if (input.length > 0 && input[0] == null) {
      Class<?> declaringClass = this.constructor.getDeclaringClass();
      int mods = declaringClass.getModifiers() & Modifier.classModifiers();
      if (declaringClass.isMemberClass() && !Modifier.isStatic(mods)) {
        String message =
            "reflection call to " + constructor.getName() + " with null for superclass argument";
        return new ExceptionalExecution(new NullPointerException(message), 0);
      }
    }
    ConstructorReflectionCode code = new ConstructorReflectionCode(this.constructor, input);

    return ReflectionExecutor.executeReflectionCode(code);
  }

  /**
   * {@inheritDoc}
   *
   * <p>Returns a string representation of the signature.
   *
   * <p>Examples:
   *
   * <pre>{@code
   * java.util.ArrayList.<init>()
   * java.util.ArrayList.<init>(java.util.Collection)
   * }</pre>
   *
   * @return the signature of this
   * @see #parse(String)
   */
  @Override
  public String toParsableString(Type declaringType, TypeTuple inputTypes, Type outputType) {
    StringBuilder sb = new StringBuilder();
    sb.append(constructor.getName());
    sb.append('.');
    sb.append("<init>");
    sb.append('(');
    Class<?>[] params = constructor.getParameterTypes();
    TypeArguments.appendTypeArgumentString(sb, params);
    sb.append(')');
    return sb.toString();
  }

  /**
   * Parse a constructor call in a string with the format generated by {@link
   * ConstructorCall#toParsableString(Type, TypeTuple, Type)} and returns the corresponding {@link
   * ConstructorCall} object.
   *
   * @param signature a string descriptor
   * @return the call operation for the given string descriptor
   * @throws OperationParseException if no constructor found for signature
   * @see OperationParser#parse(String)
   */
  @SuppressWarnings("signature") // parsing
  public static TypedClassOperation parse(String signature) throws OperationParseException {
    if (signature == null) {
      throw new IllegalArgumentException("signature may not be null");
    }

    int openParPos = signature.indexOf('(');
    int closeParPos = signature.indexOf(')');

    String prefix = signature.substring(0, openParPos);
    int lastDotPos = prefix.lastIndexOf('.');

    assert lastDotPos >= 0;
    String classname = prefix.substring(0, lastDotPos);
    String opname = prefix.substring(lastDotPos + 1);
    assert opname.equals("<init>") : "expected init, saw " + opname;
    String arguments = signature.substring(openParPos + 1, closeParPos);

    Type classType;
    try {
      classType = Type.getTypeforFullyQualifiedName(classname);
    } catch (ClassNotFoundException | NoClassDefFoundError e) {
      String msg =
          "Class " + classname + " is not on classpath while parsing \"" + signature + "\"";
      throw new OperationParseException(msg, e);
    }

    Class<?>[] typeArguments;
    try {
      typeArguments = TypeArguments.getTypeArgumentsForString(arguments);
    } catch (OperationParseException e) {
      throw new OperationParseException(e.getMessage() + " while parsing \"" + signature + "\"", e);
    }
    Constructor<?> con;
    try {
      con = classType.getRuntimeClass().getDeclaredConstructor(typeArguments);
    } catch (NoSuchMethodException e) {
      String msg =
          "Constructor"
              + " with parameters "
              + Arrays.toString(typeArguments)
              + " does not exist in "
              + classType
              + ": "
              + e;
      throw new OperationParseException(msg, e);
    }

    return TypedClassOperation.forConstructor(con);
  }

  /**
   * {@inheritDoc}
   *
   * <p>Determines whether this satisfies the given predicate.
   *
   * @param reflectionPredicate the {@link ReflectionPredicate} to be checked
   * @return true if the constructor in this object satisfies the {@link
   *     ReflectionPredicate#test(Constructor)} implemented by predicate
   */
  @Override
  public boolean satisfies(ReflectionPredicate reflectionPredicate) {
    return reflectionPredicate.test(constructor);
  }
}
