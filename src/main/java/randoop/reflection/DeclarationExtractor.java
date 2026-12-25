package randoop.reflection;

import java.util.LinkedHashSet;
import java.util.Set;
import randoop.condition.RandoopSpecificationError;
import randoop.types.ClassOrInterfaceType;
import randoop.types.UnreadableTypes;

/**
 * A {@link ClassVisitor} that collects the {@link ClassOrInterfaceType} object for each visited
 * {@link Class} object. For a class whose declaration reflection cannot read, collects the raw
 * type, which does not depend on the declaration.
 */
public class DeclarationExtractor extends DefaultClassVisitor {
  /** The set to which this visitor adds the types of visited classes. */
  private final Set<ClassOrInterfaceType> classDeclarationTypes;

  /** Determines which classes are collected; a class that does not satisfy it is ignored. */
  private final ReflectionPredicate reflectionPredicate;

  /**
   * Creates a visitor that adds the type of each visited class to {@code classDeclarationTypes}.
   *
   * @param classDeclarationTypes the set to which to add the types of visited classes; is
   *     side-effected
   * @param reflectionPredicate determines which classes are collected
   */
  public DeclarationExtractor(
      Set<ClassOrInterfaceType> classDeclarationTypes, ReflectionPredicate reflectionPredicate) {
    super();
    this.classDeclarationTypes = classDeclarationTypes;
    this.reflectionPredicate = reflectionPredicate;
  }

  @Override
  public void visit(Class<?> c, ReflectionManager reflectionManager)
      throws RandoopSpecificationError {
    if (!reflectionPredicate.test(c)) {
      return;
    }
    if (addType(c)) {
      reflectionManager.apply(this, c);
    } else {
      reflectionManager.applyToMemberClassesOfUnreadable(this, c);
    }
  }

  @Override
  public void visitBefore(Class<?> c) {
    if (!reflectionPredicate.test(c)) {
      return;
    }
    addType(c);
  }

  /**
   * Adds the type of {@code c} to {@link #classDeclarationTypes}. If reflection cannot read the
   * declaration of {@code c} or that of a type on which it depends, adds the raw type and prints a
   * message. {@link OperationExtractor} uses few or no members of such a class, but it determines
   * which methods of the class are omitted.
   *
   * @param c a class
   * @return true if reflection can read the declarations
   */
  private boolean addType(Class<?> c) {
    ClassOrInterfaceType type = ClassOrInterfaceType.forClass(c);
    // Test this before adding the type, because comparing two types can read their type parameters.
    String readError = UnreadableTypes.findReadError(type);
    if (readError == null) {
      classDeclarationTypes.add(type);
      return true;
    }
    classDeclarationTypes.add(ClassOrInterfaceType.forType(c));
    System.out.printf(
        "Will %s %s because Randoop cannot read its declaration"
            + " or that of a type on which it depends:%n%s%n",
        type.isGeneric() ? "not test" : "test only static members of", c.getName(), readError);
    return false;
  }

  /**
   * Returns the classes.
   *
   * @param c the class
   * @param reflectionPredicate the reflection predicate
   * @param accessibilityPredicate the accessibility predicate
   * @return the classes that result from running a visitor
   * @throws RandoopSpecificationError if a specification for a member is malformed
   */
  public static Set<ClassOrInterfaceType> classTypes(
      Class<?> c,
      ReflectionPredicate reflectionPredicate,
      AccessibilityPredicate accessibilityPredicate)
      throws RandoopSpecificationError {
    ReflectionManager typeManager = new ReflectionManager(accessibilityPredicate);
    Set<ClassOrInterfaceType> result = new LinkedHashSet<>();
    typeManager.apply(new DeclarationExtractor(result, reflectionPredicate), c);
    return result;
  }
}
