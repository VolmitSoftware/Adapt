package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillAgility;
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

class ShaftSpringTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillAgility.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
    Ground.column(bench, 0, 0, 60, 55, "dirt");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "agility", AbilitySlot.FIRST, level, Map.of());
    Ground.landshaper(bench);
    if (level > 0) {
      assertThat(bench.handler("excavation", "agility", AbilitySlot.FIRST, ShaftSpring.class)).isNotNull();
    }
  }

  private void toBottom() {
    bench.player.teleport(new Loc(bench.world, 0.5D, 55D, 0.5D), TeleportCause.PLUGIN);
  }

  @Test
  void jumpingAtTheBottomSpringsYouUpTheShaftAndCushionsTheLanding() {
    learn(1);
    Ground.sink(bench);
    toBottom();

    bench.adapt.post(new art.arcane.adapt.platform.event.player.PlayerJumpEvent(bench.player, bench.player.location()));
    art.arcane.adapt.platform.event.entity.EntityDamageEvent landing = bench.adapt.post(
        new art.arcane.adapt.platform.event.entity.EntityDamageEvent(bench.player,
            art.arcane.adapt.platform.event.entity.DamageCause.FALL, Id.minecraft("fall"), 4D,
            art.arcane.adapt.platform.event.entity.FinalDamage.IDENTITY));

    assertThat(bench.player.velocity().y()).isCloseTo(Math.sqrt(0.16D * 7D), within(1.0E-9D));
    assertThat(landing.isCancelled()).isTrue();
  }

  @Test
  void aJumpOutsideTheShaftIsAnOrdinaryJump() {
    learn(3);
    Ground.sink(bench);

    bench.player.teleport(new Loc(bench.world, 9.5D, 61D, 9.5D), TeleportCause.PLUGIN);
    bench.adapt.post(new art.arcane.adapt.platform.event.player.PlayerJumpEvent(bench.player, bench.player.location()));

    assertThat(bench.player.velocity().y()).isLessThan(0.5D);
  }
}
