package misc;

import java.util.AbstractQueue;
import java.util.Collections;
import java.util.Iterator;

/**
 * A queue that initially contains 1 element, but that always says that it is empty. Therefore, the
 * inherited method {@code remove()} violates its specification, which is to throw {@code
 * NoSuchElementException} if the queue is empty.
 */
public class WrongSizeQueue extends AbstractQueue<Object> {

  /** The only element of this queue, or null if the element has been removed. */
  private Object element = "element";

  /** Creates a WrongSizeQueue. */
  public WrongSizeQueue() {}

  @Override
  public int size() {
    return 0;
  }

  @Override
  public Iterator<Object> iterator() {
    return Collections.emptyIterator();
  }

  @Override
  public boolean offer(Object o) {
    return false;
  }

  @Override
  public Object peek() {
    return element;
  }

  @Override
  public Object poll() {
    Object result = element;
    element = null;
    return result;
  }
}
