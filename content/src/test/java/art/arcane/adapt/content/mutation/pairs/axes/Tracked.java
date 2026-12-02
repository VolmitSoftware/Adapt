package art.arcane.adapt.content.mutation.pairs.axes;

import java.lang.reflect.Field;
import java.util.Map;

/** Reads the size of a per-throw map an ability keeps privately. */
final class Tracked {
  private Tracked() {
  }

  static int size(Object owner, String field) throws ReflectiveOperationException {
    Field map = owner.getClass().getDeclaredField(field);
    map.setAccessible(true);
    return ((Map<?, ?>) map.get(owner)).size();
  }
}
