package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillPickaxes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Pickaxe, second ability: Pick Brake slows a fall against stone. */
class PickBrakeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sneakingDownAStoneWallSlowsTheFall() {
    learn(1);
    fallBeside("stone");

    assertThat(bench.player.velocity().y()).isCloseTo(-0.6D, within(1.0E-9D));
  }

  @Test
  void theTopLevelBrakesHarder() {
    learn(3);
    fallBeside("stone");

    assertThat(bench.player.velocity().y()).isCloseTo(-0.4D, within(1.0E-9D));
  }

  @Test
  void withSkyrunnerAPickaxeInHandBrakesInsteadOfLatching() {
    learn(1);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.world.set(1, SignatureBench.Y, 0, "stone");
    AgilityParents.sprintJump(bench);
    int charges = AgilityMoves.airCharges(bench.player);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    bench.player.setVelocity(new Vec3(0D, -1D, 0D));

    AgilityParents.move(bench);

    assertThat(AgilityMoves.latched(bench.player)).isFalse();
    assertThat(AgilityMoves.airCharges(bench.player)).isEqualTo(charges);
    assertThat(bench.player.velocity().y()).isCloseTo(-0.6D, within(1.0E-9D));
  }

  @Test
  void noWallNoBrake() {
    learn(3);
    fallBeside("air");

    assertThat(bench.player.velocity().y()).isEqualTo(-1D);
  }

  private void fallBeside(String wall) {
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.world.set(1, SignatureBench.Y, 0, wall);
    bench.player.setOnGround(false);
    bench.player.setSneaking(true);
    bench.player.setVelocity(new Vec3(0D, -1D, 0D));
    AgilityParents.move(bench);
  }

  private void learn(int level) {
    bench.ability("agility", "pickaxe", AbilitySlot.SECOND, level);
  }
}
