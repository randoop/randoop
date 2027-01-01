package randoop.reflection.omitinputs.p;

import java.util.Map;

/**
 * Input for testing omitmethod patterns. Contains a deep class hierarchy. Each of the classes
 * {@code D1} through {@code D11} uses its type parameter 8 times in the type argument that it
 * passes to its superclass, so the full text of the type argument of {@code D0} has more than
 * 8<sup>11</sup> characters.
 */
public class DeepHierarchy {

  public static class D0<T> {
    public void d(int i) {}

    public void d(T t) {}
  }

  public static class D1<T> extends D0<Map<Map<Map<T, T>, Map<T, T>>, Map<Map<T, T>, Map<T, T>>>> {}

  public static class D2<T> extends D1<Map<Map<Map<T, T>, Map<T, T>>, Map<Map<T, T>, Map<T, T>>>> {}

  public static class D3<T> extends D2<Map<Map<Map<T, T>, Map<T, T>>, Map<Map<T, T>, Map<T, T>>>> {}

  public static class D4<T> extends D3<Map<Map<Map<T, T>, Map<T, T>>, Map<Map<T, T>, Map<T, T>>>> {}

  public static class D5<T> extends D4<Map<Map<Map<T, T>, Map<T, T>>, Map<Map<T, T>, Map<T, T>>>> {}

  public static class D6<T> extends D5<Map<Map<Map<T, T>, Map<T, T>>, Map<Map<T, T>, Map<T, T>>>> {}

  public static class D7<T> extends D6<Map<Map<Map<T, T>, Map<T, T>>, Map<Map<T, T>, Map<T, T>>>> {}

  public static class D8<T> extends D7<Map<Map<Map<T, T>, Map<T, T>>, Map<Map<T, T>, Map<T, T>>>> {}

  public static class D9<T> extends D8<Map<Map<Map<T, T>, Map<T, T>>, Map<Map<T, T>, Map<T, T>>>> {}

  public static class D10<T>
      extends D9<Map<Map<Map<T, T>, Map<T, T>>, Map<Map<T, T>, Map<T, T>>>> {}

  public static class D11<T>
      extends D10<Map<Map<Map<T, T>, Map<T, T>>, Map<Map<T, T>, Map<T, T>>>> {}

  public static class Leaf extends D11<String> {
    @Override
    public void d(int i) {}

    @Override
    @SuppressWarnings("rawtypes")
    public void d(Map m) {}
  }
}
