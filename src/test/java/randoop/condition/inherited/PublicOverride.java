package randoop.condition.inherited;

/**
 * A class whose public method overrides a package-private method. A class in another package can
 * override the public method, and thereby indirectly override the package-private method.
 */
public class PublicOverride extends PackagePrivateMethod {
  /** Creates a PublicOverride. */
  public PublicOverride() {}

  @Override
  public int m(int x) {
    return x;
  }
}
