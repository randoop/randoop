package randoop.output;

import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.ast.type.ReferenceType;
import com.github.javaparser.ast.type.Type;
import com.github.javaparser.ast.type.WildcardType;
import com.github.javaparser.ast.visitor.VoidVisitorAdapter;
import java.util.Optional;
import java.util.Set;

/** Visitor for Class types in JavaParser AST. */
public class ClassTypeVisitor extends VoidVisitorAdapter<Set<ClassOrInterfaceType>> {

  /** Creates a ClassTypeVisitor. */
  public ClassTypeVisitor() {
    super();
  }

  /**
   * If the class or interface type is in a package that's not visible by default, add the type to
   * the set of types that is passed in as an argument. For instance, suppose that the type {@code
   * org.apache.commons.lang3.MutablePair} appears in the program. This type will be added to the
   * set of types. This is used for type name simplifications to simplify {@code
   * org.apache.commons.lang3.MutablePair} into {@code MutablePair} after adding the import
   * statement {@code import org.apache.commons.lang3.MutablePair; }.
   *
   * <p>If the scope of the type is parameterized, as in {@code p.Outer<java.lang.String>.Inner},
   * then add the types in the scope ({@code java.lang.String} and {@code
   * p.Outer<java.lang.String>}) rather than the type itself. An import of {@code p.Outer.Inner}
   * would not help, because the simple name {@code Inner} would denote a raw type.
   *
   * @param params a set of {@code Type} objects; will be modified if the class or interface type is
   *     a non-accessible type by default
   */
  @SuppressWarnings("unchecked")
  @Override
  public void visit(ClassOrInterfaceType n, Set<ClassOrInterfaceType> params) {

    // If the class type is a generic type, visit each type argument.

    if (n.getTypeArguments().isPresent()) {
      for (Type argType : n.getTypeArguments().get()) {
        if (argType instanceof WildcardType) {
          Optional<ReferenceType> extendedType = ((WildcardType) argType).getExtendedType();
          if (!extendedType.isPresent()) {
            continue;
          }
          argType = extendedType.get();
        }
        if (argType instanceof ClassOrInterfaceType) {
          this.visit((ClassOrInterfaceType) argType, params);
        }
      }
    }

    if (hasParameterizedScope(n)) {
      this.visit(n.getScope().get(), params);
    } else if (n.getScope().isPresent()) {
      // Add the type to the set, because it's not a visible type by default.
      // Add a copy, so that removing the scope later won't
      // affect this instance which is used for comparisons only.
      params.add(n.clone());
    }
  }

  /**
   * Returns true if the scope of the given type contains type arguments, as in {@code
   * p.Outer<java.lang.String>.Inner} or {@code p.Outer<java.lang.String>.Middle.Inner}. The type
   * arguments of the type itself are irrelevant: the result is false for {@code
   * java.util.List<java.lang.String>}.
   *
   * @param type a class or interface type
   * @return true if the scope of the type contains type arguments
   */
  /*package*/ static boolean hasParameterizedScope(ClassOrInterfaceType type) {
    Optional<ClassOrInterfaceType> scope = type.getScope();
    return scope.isPresent()
        && (scope.get().getTypeArguments().isPresent() || hasParameterizedScope(scope.get()));
  }
}
