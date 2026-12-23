package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Kinetics, first ability: Falling Clap slams down and cuts the fall. */
class FallingClapTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillKinetics.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private FallingClap learn(int level) {
    bench.ability("unarmed", "kinetics", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "kinetics", AbilitySlot.FIRST, FallingClap.class);
  }

  private void fall(double blocks) {
    bench.player.setOnGround(false);
    bench.player.setFallDistance((float) blocks);
  }

  private EntityDamageEvent land() {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), 8D,
        FinalDamage.IDENTITY));
  }

  @Test
  void aClapInALongFallHalvesTheLandingAtTheFirstLevel() {
    learn(1);
    fall(6D);

    moves.clap();

    assertThat(land().damage()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void theTopLevelTakesTheWholeLanding() {
    learn(3);
    fall(6D);

    moves.clap();

    assertThat(land().isCancelled()).isTrue();
  }

  @Test
  void theWaveLeavesAtTouchdownAndNotInTheAir() {
    learn(1);
    fall(6D);

    moves.clap();
    bench.advance(5);
    assertThat(zombie.velocity().length()).isZero();

    bench.player.setOnGround(true);
    bench.advance(4);
    assertThat(zombie.velocity().z()).isPositive();
  }

  @Test
  void aShortDropDoesNotSlam() {
    learn(3);
    fall(2D);

    moves.clap();

    assertThat(land().damage()).isEqualTo(8D);
  }
}
