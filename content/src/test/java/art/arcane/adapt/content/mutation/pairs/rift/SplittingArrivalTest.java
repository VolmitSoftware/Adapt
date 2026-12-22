package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Axes, first ability: Splitting Arrival smashes and sunders around a pearl or blink landing. */
class SplittingArrivalTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillAxes.class));
    zombie = RiftArrivalMoves.zombie(bench, RiftArrivalMoves.FAR_X + 1D);
    zombie.setAttributeBase(Attributes.ARMOR, 6D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBlinkWithAnAxeSmashesAndSundersTheMobBesideYou() {
    bench.ability("rift", "axes", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "axes", AbilitySlot.FIRST, SplittingArrival.class)).isNotNull();
    bench.player.holding(FakeItem.tool("iron_axe", 250));

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(zombie.damageTaken()).isGreaterThan(2D).isLessThanOrEqualTo(4D);
    assertThat(zombie.velocity().x()).isGreaterThan(0D);
    assertThat(zombie.attributeValue(Attributes.ARMOR)).isCloseTo(6D - 2.25D, within(1.0E-9D));
  }

  @Test
  void theTopLevelHitsHarderOnAPearl() {
    bench.ability("rift", "axes", AbilitySlot.FIRST, 3);
    bench.player.holding(FakeItem.tool("iron_axe", 250));

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(zombie.damageTaken()).isGreaterThan(6D).isLessThanOrEqualTo(8D);
  }

  @Test
  void aSecondLandingWaitsOutTheCooldownWhichShrinksWithTheLevel() {
    bench.ability("rift", "axes", AbilitySlot.FIRST, 1);
    SplittingArrival arrival = bench.handler("rift", "axes", AbilitySlot.FIRST, SplittingArrival.class);
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    double first = zombie.damageTaken();

    bench.player.moveTo(new art.arcane.adapt.platform.value.Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D));
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(zombie.damageTaken()).isEqualTo(first);
    assertThat(bench.ready(arrival)).isFalse();
    assertThat(arrival.cooldownMillis(1)).isEqualTo(12_000L);
    assertThat(arrival.cooldownMillis(3)).isEqualTo(8_000L);
  }

  @Test
  void withoutAnAxeNothingHappens() {
    bench.ability("rift", "axes", AbilitySlot.FIRST, 3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(zombie.damageTaken()).isZero();
  }
}
