package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillSeaborne;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Seaborne, second ability: Waterfall Latch hangs you from falling water. */
class WaterfallLatchTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillSeaborne.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sneakingBesideFallingWaterHangsYou() {
    learn(1);
    bench.world.set(1, SignatureBench.Y, 0, "water");
    AgilityParents.sprintJump(bench);
    int charges = AgilityMoves.airCharges(bench.player);
    bench.player.setVelocity(new Vec3(0D, -0.4D, 0D));

    sneak(true);

    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(AgilityMoves.airCharges(bench.player)).isEqualTo(charges);
    sneak(false);
    assertThat(bench.player.velocity().y()).isEqualTo(0.75D);
  }

  @Test
  void noWaterNoLatch() {
    learn(3);
    AgilityParents.sprintJump(bench);
    bench.player.setVelocity(new Vec3(0D, -0.4D, 0D));

    sneak(true);

    assertThat(bench.player.velocity()).isNotEqualTo(Vec3.ZERO);
  }

  private void sneak(boolean sneaking) {
    bench.player.setSneaking(sneaking);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, sneaking));
  }

  private void learn(int level) {
    bench.ability("agility", "seaborne", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
