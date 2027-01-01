package test.minimizer.dir_b;

public class GenericOuter<T> {
  private final T value;

  public GenericOuter(T value) {
    this.value = value;
  }

  public Inner createInner() {
    return new Inner();
  }

  public class Inner {
    public T getValue() {
      return value;
    }
  }
}
