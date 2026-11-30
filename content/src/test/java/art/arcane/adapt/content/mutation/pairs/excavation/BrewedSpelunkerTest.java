package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class BrewedSpelunkerTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillBrewing.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private BrewedSpelunker learn(int level) {
    Ground.setUp(bench, "brewing", AbilitySlot.SECOND, level, Map.of());
    return level > 0 ? bench.handler("excavation", "brewing", AbilitySlot.SECOND, BrewedSpelunker.class) : null;
  }

  private int found(String type) {
    return bench.count(Id.minecraft(type));
  }

  private List<EntityRef> spawned(String type) {
    List<EntityRef> found = new ArrayList<>();
    for (EntityRef entity : bench.world.entities()) {
      if (entity.type().equals(Id.minecraft(type)) && entity.isValid()) {
        found.add(entity);
      }
    }
    return found;
  }

  private art.arcane.adapt.platform.event.entity.EntityDeathEvent death(FakeLiving victim, EntityRef by,
                                                                    art.arcane.adapt.platform.entity.PlayerRef killer) {
    return bench.adapt.post(new art.arcane.adapt.platform.event.entity.EntityDeathEvent(victim, killer, by, by,
        art.arcane.adapt.platform.event.entity.DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0));
  }

  @Test
  void drinkingNightVisionOutlinesNearbyOre() {
    learn(1);
    bench.world.set(3, 59, 0, "gold_ore");

    drink("night_vision");

    assertThat(cued()).isTrue();
  }

  @Test
  void anotherPotionOutlinesNothing() {
    learn(3);
    bench.world.set(3, 59, 0, "gold_ore");

    drink("swiftness");

    assertThat(cued()).isFalse();
  }

  private void drink(String potion) {
    FakeItem item = FakeItem.of("potion");
    item.setPotionContents(art.arcane.adapt.platform.item.PotionContents.of(Id.minecraft(potion)));
    bench.adapt.post(new art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent(bench.player, item,
        art.arcane.adapt.platform.entity.Hand.MAIN_HAND, FakeItem.of("glass_bottle")));
  }

  private boolean cued() {
    for (Id sound : List.of(Id.minecraft("item.shovel.flatten"), Id.minecraft("block.gravel.break"),
        Id.minecraft("block.sand.fall"), Id.minecraft("block.mud.step"))) {
      if (bench.player.heardSounds().contains(sound)) {
        return true;
      }
    }
    return false;
  }
}
