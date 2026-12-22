package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AshenLandingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillNether.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private AshenLanding learn(int level) {
    Ground.setUp(bench, "nether", AbilitySlot.THIRD, level, Map.of());
    return level > 0 ? bench.handler("excavation", "nether", AbilitySlot.THIRD, AshenLanding.class) : null;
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
  void theNetherFloorAndMagmaBecomeSafeAtTopRank() {
    learn(3);
    bench.world.set(0, 60, 0, "netherrack");
    assertThat(fall().isCancelled()).isTrue();
    bench.world.set(0, 60, 0, "magma_block");
    assertThat(bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.HOT_FLOOR,
        Id.minecraft("hot_floor"), 1D, FinalDamage.IDENTITY)).isCancelled()).isTrue();
    assertThat(bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.LAVA,
        Id.minecraft("lava"), 4D, FinalDamage.IDENTITY)).isCancelled()).isFalse();
  }

  @Test
  void aMagmaLandingIsCut() {
    learn(1);
    bench.world.set(0, 60, 0, "magma_block");

    assertThat(fall().damage()).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void stoneLandingsAreUntouched() {
    learn(3);
    bench.world.set(0, 60, 0, "stone");

    assertThat(fall().damage()).isEqualTo(10D);
  }

  private art.arcane.adapt.platform.event.entity.EntityDamageEvent fall() {
    return bench.adapt.post(new art.arcane.adapt.platform.event.entity.EntityDamageEvent(bench.player, art.arcane.adapt.platform.event.entity.DamageCause.FALL,
        Id.minecraft("fall"), 10D, art.arcane.adapt.platform.event.entity.FinalDamage.IDENTITY));
  }
}
