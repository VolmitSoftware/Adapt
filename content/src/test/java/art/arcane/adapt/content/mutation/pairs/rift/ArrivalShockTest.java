package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Kinetics, first ability: Arrival Shock throws mobs and braces you on a pearl landing. */
class ArrivalShockTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRunningBlinkHitsOnLanding() {
    bench.ability("rift", "kinetics", AbilitySlot.FIRST, 3);
    bench.player.setSprinting(true);
    FakeLiving beside = RiftArrivalMoves.zombie(bench, 7.5D);
    RiftArrivalMoves.blink(bench, bench.player.location().add(5D, 0D, 0D));
    assertThat(beside.velocity().x()).isGreaterThan(0.5D);
  }

  @Test
  void aPearlLandingThrowsTheMobBesideYouAndBracesYou() {
    bench.ability("rift", "kinetics", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "kinetics", AbilitySlot.FIRST, ArrivalShock.class)).isNotNull();
    double resistance = bench.player.attributeValue(Attributes.KNOCKBACK_RESISTANCE);
    FakeLiving beside = RiftArrivalMoves.zombie(bench, RiftArrivalMoves.FAR_X + 2D);
    FakeLiving beyond = RiftArrivalMoves.zombie(bench, RiftArrivalMoves.FAR_X + 3.5D);

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(beside.velocity().x()).isGreaterThan(0.5D);
    assertThat(beyond.velocity().x()).isZero();
    assertThat(bench.player.attributeValue(Attributes.KNOCKBACK_RESISTANCE)).isGreaterThan(resistance);
  }

  @Test
  void theTopLevelReachesFourBlocks() {
    bench.ability("rift", "kinetics", AbilitySlot.FIRST, 3);
    FakeLiving reached = RiftArrivalMoves.zombie(bench, RiftArrivalMoves.FAR_X + 3.5D);

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(reached.velocity().x()).isGreaterThan(0.5D);
  }

  @Test
  void aBlinkThrowsNothing() {
    bench.ability("rift", "kinetics", AbilitySlot.FIRST, 3);
    FakeLiving beside = RiftArrivalMoves.zombie(bench, RiftArrivalMoves.FAR_X + 2D);

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(beside.velocity().x()).isZero();
  }
}
