package compileerr.hidden;

import compileerr.NonPublicMembers;

/** A subclass that is in a different package than its superclass. */
public class NonPublicMembersSubclass extends NonPublicMembers {
  protected int hiddenProtectedField = 12;

  /** Does not override the package-private method of the superclass. */
  public int packageMethod() {
    return 13;
  }

  /** Not accessible in the package of the superclass, though the overridden method is. */
  @Override
  protected int overriddenProtectedMethod() {
    return 15;
  }
}
