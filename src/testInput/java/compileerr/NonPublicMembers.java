package compileerr;

/**
 * Declares non-public members, which a test in this package can use. The subclass {@link
 * compileerr.hidden.NonPublicMembersSubclass} is in a different package.
 */
public class NonPublicMembers {
  String packageField = "NonPublicMembers";
  protected int protectedField = 1;
  protected int hiddenProtectedField = 2;

  String packageMethod() {
    return "NonPublicMembers";
  }

  int inheritedPackageMethod() {
    return 3;
  }

  protected int protectedMethod() {
    return 4;
  }

  protected int overriddenProtectedMethod() {
    return 5;
  }
}
