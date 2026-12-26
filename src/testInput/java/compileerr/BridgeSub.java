package compileerr;

/**
 * A class for which javac creates 2 bridge methods. {@code put(Object)} delegates to {@code
 * put(String)}, so source code cannot call it. {@code only(Object)} is a visibility bridge: it
 * exposes the method {@code only(K)} of the package-private superclass, which source code calls as
 * {@code only(String)}.
 */
public class BridgeSub extends BridgeBase<String> {
  @Override
  public String put(String k) {
    return k;
  }
}

/**
 * A package-private generic superclass.
 *
 * @param <K> the type of the elements
 */
abstract class BridgeBase<K> {
  public K put(K k) {
    return k;
  }

  public K only(K k) {
    return k;
  }
}
