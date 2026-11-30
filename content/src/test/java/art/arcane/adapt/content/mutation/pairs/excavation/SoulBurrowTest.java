package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SoulBurrowTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillNether.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
    Ground.column(bench, 0, 0, 60, 55, "soul_sand");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "nether", AbilitySlot.SECOND, level, Map.of());
    Ground.landshaper(bench);
    if (level > 0) {
      assertThat(bench.handler("excavation", "nether", AbilitySlot.SECOND, SoulBurrow.class)).isNotNull();
    }
  }

  private void toBottom() {
    bench.player.teleport(new Loc(bench.world, 0.5D, 55D, 0.5D), TeleportCause.PLUGIN);
  }

  @Test
  void aSoulSandShaftKeepsFireOff() {
    learn(1);
    Ground.sink(bench);
    toBottom();

    assertThat(burn().isCancelled()).isTrue();
  }

  @Test
  void feetSunkIntoASoulSandFloorStillCount() {
    learn(3);
    Ground.sink(bench);
    bench.player.teleport(new Loc(bench.world, 0.5D, 54.875D, 0.5D), TeleportCause.PLUGIN);

    assertThat(burn().isCancelled()).isTrue();
  }

  @Test
  void climbingOutEndsTheCover() {
    learn(3);
    Ground.sink(bench);
    bench.player.teleport(new Loc(bench.world, 9.5D, 61D, 9.5D), TeleportCause.PLUGIN);

    assertThat(burn().isCancelled()).isFalse();
  }

  private art.arcane.adapt.platform.event.entity.EntityDamageEvent burn() {
    return bench.adapt.post(new art.arcane.adapt.platform.event.entity.EntityDamageEvent(bench.player,
        art.arcane.adapt.platform.event.entity.DamageCause.FIRE_TICK, Id.minecraft("on_fire"), 1D,
        art.arcane.adapt.platform.event.entity.FinalDamage.IDENTITY));
  }
}
