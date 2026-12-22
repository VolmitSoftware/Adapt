package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillUnarmed;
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

/** Ranged leading Unarmed, first ability: Softening Shot presses Pressure Point in and primes the next punch. */
class SofteningShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillUnarmed.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPunchOnTheWrongFoeDoesNotWasteTheUppercut() {
    bench.ability("ranged", "unarmed", AbilitySlot.FIRST, 3);
    FakeLiving other = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 7.5D);
    archery.hit(archery.loose(), zombie, 2D);
    bench.player.holding(FakeItem.empty());
    bench.kit.hit(bench.player, other, 2D, false);
    bench.kit.hit(bench.player, zombie, 2D, false);
    assertThat(zombie.velocity().y()).isGreaterThan(0.8D);
    assertThat(other.velocity().y()).isZero();
  }

  @Test
  void anArrowHitSlowsAndWeakensAndPrimesAPunch() {
    bench.ability("ranged", "unarmed", AbilitySlot.FIRST, 1);
    bench.player.holding(FakeItem.empty());

    archery.hit(archery.loose(), zombie, 2D);

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
    assertThat(zombie.hasEffect(Id.minecraft("weakness"))).isTrue();
    assertThat(bench.kit.hit(bench.player, zombie, 2D, false).damage()).isCloseTo(2.5D, within(1.0E-9D));
    assertThat(bench.kit.hit(bench.player, zombie, 2D, false).damage()).isEqualTo(2D);
  }

  @Test
  void theTopLevelOpensWithThreeStacks() {
    bench.ability("ranged", "unarmed", AbilitySlot.FIRST, 3);
    bench.player.holding(FakeItem.empty());

    archery.hit(archery.loose(), zombie, 2D);

    assertThat(bench.kit.hit(bench.player, zombie, 2D, false).damage()).isCloseTo(3.5D, within(1.0E-9D));
  }

  @Test
  void aLatePunchOpensWithNothing() {
    bench.ability("ranged", "unarmed", AbilitySlot.FIRST, 3);
    bench.player.holding(FakeItem.empty());
    archery.hit(archery.loose(), zombie, 2D);
    bench.advance(80);

    assertThat(bench.kit.hit(bench.player, zombie, 2D, false).damage()).isEqualTo(2D);
  }
}
