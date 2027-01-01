package randoop.output;

import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import com.github.javaparser.ast.type.ReferenceType;
import com.github.javaparser.ast.type.Type;
import com.github.javaparser.ast.type.WildcardType;
import com.github.javaparser.ast.visitor.VoidVisitorAdapter;
import java.util.Optional;

/** JavaParser Visitor to simplify type names. */
public class ClassTypeNameSimplifyVisitor extends VoidVisitorAdapter<ClassOrInterfaceType> {

  /** Creates a ClassTypeNameSimplifyVisitor. */
  public ClassTypeNameSimplifyVisitor() {
    super();
  }

  /**
   * Visit every class or interface type. Simplify the type name by removing the scope component if
   * the visited object is of the same type as that contained in the argument that is passed in.
   *
   * @param type a {@code ClassOrInterfaceType} object
   */
  @Override
  public void visit(ClassOrInterfaceType classType, ClassOrInterfaceType type) {

    // Remove the scope component of the type.
    if (classType.getScope() != null
        && type.getScope() != null
        && type.getScope().equals(classType.getScope())
        && type.getName().equals(classType.getName())) {
      classType.setScope(null);
    }

    // Simplify within a scope such as `p.Outer<java.lang.String>`. ClassTypeVisitor collects types
    // from exactly the same scopes.
    if (ClassTypeVisitor.hasParameterizedScope(classType)) {
      this.visit(classType.getScope().get(), type);
    }

    // If the class type is a generic type, visit each type argument.

    Optional<NodeList<Type>> oTypes = classType.getTypeArguments();
    if (oTypes.isPresent()) {
      for (Type argType : oTypes.get()) {
        if (argType instanceof WildcardType) {
          Optional<ReferenceType> extendedType = ((WildcardType) argType).getExtendedType();
          if (!extendedType.isPresent()) {
            continue;
          }
          argType = extendedType.get();
        }
        if (argType instanceof ClassOrInterfaceType) {
          this.visit((ClassOrInterfaceType) argType, type);
        }
      }
    }
  }
}
