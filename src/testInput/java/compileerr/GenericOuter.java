package compileerr;

/**
 * An input class that is generic and has an inner class that is not. A raw view of this class makes
 * the inner class a raw type.
 */
public class GenericOuter<E> {
  public class InnerNode extends HiddenMembers.Node {
    @Override
    public <R> R accept(HiddenMembers.Converter<R> converter) {
      return converter.convert("InnerNode");
    }
  }
}
