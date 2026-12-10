package art.arcane.adapt.engine.gui;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ConfigCollectionTest {
  @Test
  void listsAddReplaceAndRemoveWithoutTouchingTheOriginal() throws ReflectiveOperationException {
    Sample sample = new Sample();
    ConfigCollection list = ConfigCollection.of(field("names"), sample.names);

    assertThat(list.editable()).isTrue();
    assertThat(list.addable()).isTrue();
    assertThat(list.entries()).extracting(ConfigCollection.Entry::value).containsExactly("a", "b");
    assertThat(list.added("c")).isEqualTo(List.of("a", "b", "c"));
    assertThat(list.replaced(0, "z")).isEqualTo(List.of("z", "b"));
    assertThat(list.removed(1)).isEqualTo(List.of("a"));
    assertThat(sample.names).containsExactly("a", "b");
  }

  @Test
  void arraysKeepTheirPrimitiveComponent() throws ReflectiveOperationException {
    Sample sample = new Sample();
    ConfigCollection array = ConfigCollection.of(field("levels"), sample.levels);

    assertThat(array.elementType()).isEqualTo(Integer.class);
    assertThat((int[]) array.added(9)).containsExactly(1, 2, 9);
    assertThat((int[]) array.replaced(1, 5)).containsExactly(1, 5);
    assertThat((int[]) array.removed(0)).containsExactly(2);
  }

  @Test
  void setsDropDuplicates() throws ReflectiveOperationException {
    Sample sample = new Sample();
    ConfigCollection set = ConfigCollection.of(field("tags"), sample.tags);

    assertThat((Object) set.added("x")).isEqualTo(Set.of("x"));
  }

  @Test
  void mapKeysStartAtTheirTypesDefault() throws ReflectiveOperationException {
    Sample sample = new Sample();
    ConfigCollection map = ConfigCollection.of(field("weights"), sample.weights);

    assertThat(map.map()).isTrue();
    assertThat(map.keyType()).isEqualTo(String.class);
    assertThat(map.addable()).isTrue();
    assertThat(map.added("stone")).isEqualTo(Map.of("iron", 2.5D, "stone", 0D));
    assertThat(map.added("iron")).isEqualTo(Map.of("iron", 2.5D));
    assertThat(map.replaced(0, 4D)).isEqualTo(Map.of("iron", 4D));
    assertThat(map.removed(0)).isEqualTo(Map.of());
  }

  @Test
  void nestedValuesCanOnlyBeRemoved() throws ReflectiveOperationException {
    Sample sample = new Sample();
    ConfigCollection nested = ConfigCollection.of(field("groups"), sample.groups);

    assertThat(nested.editable()).isFalse();
    assertThat(nested.addable()).isFalse();
    assertThat(nested.removed(0)).isEqualTo(Map.of());
  }

  @Test
  void defaultsFollowTheValueType() {
    assertThat(ConfigCollection.defaultValue(boolean.class)).isEqualTo(false);
    assertThat(ConfigCollection.defaultValue(Mode.class)).isEqualTo(Mode.FIRST);
    assertThat(ConfigCollection.defaultValue(int.class)).isEqualTo(0);
    assertThat(ConfigCollection.defaultValue(List.class)).isNull();
  }

  @Test
  void anythingElseIsNotACollection() throws ReflectiveOperationException {
    assertThat(ConfigCollection.of(field("plain"), "x")).isNull();
  }

  private static Field field(String name) throws ReflectiveOperationException {
    return Sample.class.getDeclaredField(name);
  }

  private enum Mode {
    FIRST,
    SECOND
  }

  private static final class Sample {
    private final List<String> names = new ArrayList<>(List.of("a", "b"));
    private final int[] levels = {1, 2};
    private final Set<String> tags = Set.of("x");
    private final Map<String, Double> weights = new LinkedHashMap<>(Map.of("iron", 2.5D));
    private final Map<String, List<String>> groups = Map.of("g", List.of("a"));
    private final String plain = "x";
  }
}
