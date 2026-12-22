package art.arcane.adapt.engine.mutation.sound;

import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.api.fx.SpeciesSounds.Voice;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeGameContent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Every species sound is a vanilla sound on every supported version where that animal exists. */
class SpeciesSoundsVersionsTest {
  private static final List<String> SPECIES = List.of("horse", "donkey", "mule", "skeleton_horse", "zombie_horse",
      "camel", "llama", "trader_llama", "pig", "strider", "wolf", "cat", "parrot");

  @Test
  void everySpeciesSoundExistsWhereTheSpeciesDoes() {
    List<FakeGameContent> versions = List.of(FakeGameContent.v1_20_1(), FakeGameContent.v1_21_1(),
        FakeGameContent.v26_1_2(), FakeGameContent.v26_2(), FakeGameContent.v26_3(), FakeGameContent.v26_4());
    List<String> missing = new ArrayList<>();
    int checked = 0;
    for (FakeGameContent version : versions) {
      Set<Id> sounds = version.ids(RegistryKind.SOUND);
      for (String name : SPECIES) {
        Id species = Id.minecraft(name);
        if (!version.exists(RegistryKind.ENTITY_TYPE, species)) {
          continue;
        }
        for (Voice voice : Voice.values()) {
          Optional<Id> sound = SpeciesSounds.of(species, voice);
          if (sound.isEmpty()) {
            continue;
          }
          checked++;
          if (!sounds.contains(sound.get())) {
            missing.add(sound.get() + " for " + name + " on " + version.version());
          }
        }
      }
    }

    assertThat(checked).isGreaterThan(300);
    assertThat(missing).isEmpty();
  }
}
