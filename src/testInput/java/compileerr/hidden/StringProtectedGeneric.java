package compileerr.hidden;

import compileerr.ProtectedGeneric;

/** A subclass that is in a different package than its superclass. */
public class StringProtectedGeneric extends ProtectedGeneric<String> {

  /** Not accessible in the package of the superclass, though the overridden method is. */
  @Override
  protected int lookup(String key) {
    return 2;
  }
}
