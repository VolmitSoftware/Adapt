package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillHunter;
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

class PitSnareTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillHunter.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private PitSnare learn(int level) {
    Ground.setUp(bench, "hunter", AbilitySlot.FIRST, level, Map.of());
    return level > 0 ? bench.handler("excavation", "hunter", AbilitySlot.FIRST, PitSnare.class) : null;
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
  void aDigNearAHostileBecomesAPitThatHoldsTheFirstToStepIn() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 6.5D, 61D, 0.5D);

    Ground.dig(bench, 0, 60, 3, "dirt");
    zombie.teleport(new Loc(bench.world, 0.5D, 60D, 3.5D), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN);
    bench.advance(10);

    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(30);
    assertThat(zombie.effect(Id.minecraft("glowing")).durationTicks()).isEqualTo(200);
  }

  @Test
  void aDigWithNoHostileNearMakesNoPit() {
    learn(3);
    Ground.dig(bench, 0, 60, 3, "dirt");
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, 60D, 3.5D);
    bench.advance(10);

    assertThat(zombie.effect(Id.minecraft("slowness"))).isNull();
  }
}
