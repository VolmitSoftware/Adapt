package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillKinetics;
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

class DiveBurrowTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillKinetics.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
    Ground.column(bench, 0, 0, 60, 55, "dirt");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "kinetics", AbilitySlot.THIRD, level, Map.of());
    Ground.landshaper(bench);
    if (level > 0) {
      assertThat(bench.handler("excavation", "kinetics", AbilitySlot.THIRD, DiveBurrow.class)).isNotNull();
    }
  }

  private void toBottom() {
    bench.player.teleport(new Loc(bench.world, 0.5D, 55D, 0.5D), TeleportCause.PLUGIN);
  }

  @Test
  void aLongFallOntoSoftGroundDigsInAndCostsNothing() {
    learn(1);

    art.arcane.adapt.platform.event.entity.EntityDamageEvent landing = fall(6D);

    assertThat(landing.isCancelled()).isTrue();
    assertThat(bench.world.blockAt(0, 60, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, 59, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, 58, 0).type()).isEqualTo(Id.minecraft("dirt"));
  }

  @Test
  void aShortFallLandsAsUsual() {
    learn(3);

    assertThat(fall(3D).isCancelled()).isFalse();
    assertThat(bench.world.blockAt(0, 60, 0).type()).isEqualTo(Id.minecraft("dirt"));
  }

  private art.arcane.adapt.platform.event.entity.EntityDamageEvent fall(double damage) {
    return bench.adapt.post(new art.arcane.adapt.platform.event.entity.EntityDamageEvent(bench.player,
        art.arcane.adapt.platform.event.entity.DamageCause.FALL, Id.minecraft("fall"), damage,
        art.arcane.adapt.platform.event.entity.FinalDamage.IDENTITY));
  }
}
