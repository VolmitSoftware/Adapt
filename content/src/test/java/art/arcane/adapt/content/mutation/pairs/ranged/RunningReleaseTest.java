package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Agility, third ability: Running Release speeds arrows loosed at a sprint. */
class RunningReleaseTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillAgility.class));
    archery = new Archery(bench);
    bench.player.setSprinting(true);
    bench.player.setVelocity(Vec3.ZERO);
    bench.player.setMovement(new Vec3(0D, 0D, 0.4D));
  }

  /**
   * Draws the bow at the current pace and looses it. The server's velocity of a player never holds walking, and the
   * draw drops the client's sprint and slows it to a walk.
   */
  private FakeProjectile drawAndLoose() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setSprinting(false);
    bench.player.setMovement(new Vec3(0D, 0D, 0.08D));
    return archery.loose();
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowAtTopSpeedFliesFasterAndTheSprintHolds() {
    bench.ability("ranged", "agility", AbilitySlot.THIRD, 1);

    FakeProjectile arrow = drawAndLoose();
    bench.advance(2);

    assertThat(arrow.velocity().length()).isCloseTo(3.3D, within(1.0E-6D));
    assertThat(bench.player.isSprinting()).isTrue();
  }

  @Test
  void theTopLevelAddsThirtyPercent() {
    bench.ability("ranged", "agility", AbilitySlot.THIRD, 3);

    assertThat(drawAndLoose().velocity().length()).isCloseTo(3.9D, within(1.0E-6D));
  }

  @Test
  void aWalkingShotFliesAsUsual() {
    bench.ability("ranged", "agility", AbilitySlot.THIRD, 3);
    bench.player.setSprinting(false);

    assertThat(drawAndLoose().velocity().length()).isCloseTo(3D, within(1.0E-6D));
  }
}
