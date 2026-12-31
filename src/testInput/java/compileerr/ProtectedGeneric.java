package compileerr;

/**
 * Declares a protected method, which a test in this package can call. The subclass {@link
 * compileerr.hidden.StringProtectedGeneric} is in a different package.
 */
public class ProtectedGeneric<K> {
  protected int lookup(K key) {
    return 1;
  }
}
