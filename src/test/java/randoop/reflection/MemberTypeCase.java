package randoop.reflection;

/** Methods whose parameter type is a member type that declares no type parameters. */
public class MemberTypeCase {

  /**
   * Does nothing.
   *
   * @param <U> the type argument of the enclosing type of the parameter type
   * @param inner a {@code MemberTypeOuter<U>.Inner}
   */
  public static <U> void use(MemberTypeOuter<U>.Inner inner) {}

  /**
   * Does nothing.
   *
   * @param <U> the type argument of the enclosing type of the parameter type, which has a bound
   * @param inner a {@code MemberTypeOuter<U>.Inner}
   */
  public static <U extends Number> void useBounded(MemberTypeOuter<U>.Inner inner) {}

  /**
   * Throws an exception; only the signature is of interest.
   *
   * @param <U> the type argument of the enclosing type of the parameter type
   * @param inner a {@code MemberTypeOuter<U>.Inner}
   * @return never returns normally
   */
  public static <U> U get(MemberTypeOuter<U>.Inner inner) {
    throw new UnsupportedOperationException();
  }

  /**
   * Returns its argument.
   *
   * @param <U> the type argument of the enclosing type of the parameter and return types
   * @param inner a {@code MemberTypeOuter<U>.Inner}
   * @return {@code inner}
   */
  public static <U> MemberTypeOuter<U>.Inner echo(MemberTypeOuter<U>.Inner inner) {
    return inner;
  }

  /**
   * Throws an exception; only the signature is of interest.
   *
   * @param <U> the type argument of the outermost enclosing type of the parameter type
   * @param leaf a {@code MemberTypeOuter<U>.Middle.Leaf}
   * @return never returns normally
   */
  public static <U> U getLeaf(MemberTypeOuter<U>.Middle.Leaf leaf) {
    throw new UnsupportedOperationException();
  }

  /**
   * Throws an exception; only the signature is of interest.
   *
   * @param <U> the type argument of the outermost enclosing type of the parameter type
   * @param leaf a {@code MemberTypeOuter<U>.Inner2<Integer>.Leaf}, whose owner type {@code
   *     MemberTypeOuter<U>.Inner2<Integer>} has a type argument of its own
   * @return never returns normally
   */
  public static <U> U getInner2Leaf(MemberTypeOuter<U>.Inner2<Integer>.Leaf leaf) {
    throw new UnsupportedOperationException();
  }
}
