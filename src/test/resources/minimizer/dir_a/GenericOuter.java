package test.minimizer.dir_a;

import java.util.Collections;
import java.util.List;

public class GenericOuter<T> {
  private final T value;

  public GenericOuter(T value) {
    this.value = value;
  }

  public Inner createInner() {
    return new Inner();
  }

  @SuppressWarnings("unchecked")
  public Inner[] createArray() {
    return (Inner[]) new GenericOuter<?>.Inner[] {new Inner()};
  }

  public List<Inner> createList() {
    return Collections.singletonList(new Inner());
  }

  public <U> GenericInner<U> createGenericInner(U innerValue) {
    return new GenericInner<U>(innerValue);
  }

  public class Inner {
    public T getValue() {
      return value;
    }

    public Innermost createInnermost() {
      return new Innermost();
    }

    public class Innermost {
      public T getValue() {
        return value;
      }
    }
  }

  public class GenericInner<U> {
    private final U innerValue;

    public GenericInner(U innerValue) {
      this.innerValue = innerValue;
    }

    public U getInnerValue() {
      return innerValue;
    }
  }

  public static class Nested {
    public int getId() {
      return 1;
    }
  }
}
