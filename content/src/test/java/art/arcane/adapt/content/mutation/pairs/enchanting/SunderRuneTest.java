package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Axes, first ability: Sunder Rune detonates full shred for the axe's enchantment levels. */
class SunderRuneTest {
  private static final double SWING = 5D;
  private static final Id MAGIC = Id.minecraft("magic");

  @TempDir
  Path data;

  private SignatureBench bench;
  private SunderingCleave cleave;
  private FakeLiving primary;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillAxes.class));
    primary = MutationKit.zombie(bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHitAtFullShredDetonatesTheAxesFourteenLevelsAtTheFirstLevel() {
    learn(1);
    heavyAxe();
    fill(primary);

    swing(primary);

    assertThat(primary.damageTaken()).isCloseTo(14D, within(1.0E-9D));
    assertThat(primary.lastDamageType()).isEqualTo(MAGIC);
  }

  @Test
  void aHitShortOfFullShredDoesNotDetonate() {
    learn(3);
    heavyAxe();
    cleave.shred(bench.player, primary, max() - 1);

    swing(primary);

    assertThat(primary.damageTaken()).isZero();
    assertThat(cleave.stacks(bench.player, primary)).isEqualTo(max());
  }

  @Test
  void damageScalesWithTheLevelAndTheAxesEnchantmentLevels() {
    learn(3);
    heavyAxe();
    fill(primary);
    swing(primary);

    assertThat(primary.damageTaken()).isCloseTo(28D, within(1.0E-9D));

    FakeLiving other = MutationKit.zombie(bench.world, 0.5D, 61D, 2.5D);
    primary.remove();
    bench.player.holding(FakeItem.tool("iron_axe", 250).enchant("sharpness", 5));
    fill(other);
    swing(other);

    assertThat(other.damageTaken()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void theCreaturesTheCleaveStrikesTakeHalf() {
    FakeLiving side = MutationKit.zombie(bench.world, 1.2D, 61D, 2.8D);
    learn(1);
    heavyAxe();
    fill(primary);

    swing(primary);

    double arc = SWING * cleave.getDamageShare(1);
    assertThat(side.damageTaken()).isCloseTo(arc + 7D, within(1.0E-9D));
  }

  @Test
  void aMobTakesAtMostThirtyAndAPlayerAtMostEightThroughArmor() {
    learn(3);
    bench.player.holding(FakeItem.tool("iron_axe", 250).enchant("sharpness", 5).enchant("efficiency", 5)
        .enchant("unbreaking", 3).enchant("mending", 1).enchant("fortune", 3));
    fill(primary);
    swing(primary);

    assertThat(primary.damageTaken()).isCloseTo(30D, within(1.0E-9D));

    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    primary.remove();
    fill(rival);
    swing(rival);

    assertThat(rival.damageTaken()).isCloseTo(8D, within(1.0E-9D));
    assertThat(rival.lastDamageType()).isNotEqualTo(MAGIC);
  }

  @Test
  void theShredStartsOverAndTheTargetWaitsItsCooldown() {
    learn(1);
    heavyAxe();
    fill(primary);

    swing(primary);

    assertThat(cleave.stacks(bench.player, primary)).isLessThan(max());

    fill(primary);
    swing(primary);

    assertThat(primary.damageTaken()).isCloseTo(14D, within(1.0E-9D));
  }

  @Test
  void withoutTheAbilityAFullTargetTakesNothingExtra() {
    bench.kit.mutate("enchanting", "axes");
    cleave = bench.upgrade("axes", SunderingCleave.class, 1);
    heavyAxe();
    fill(primary);

    swing(primary);

    assertThat(primary.damageTaken()).isZero();
  }

  private void learn(int level) {
    bench.ability("enchanting", "axes", AbilitySlot.FIRST, level);
    cleave = bench.upgrade("axes", SunderingCleave.class, level);
  }

  /** Sharpness V, Efficiency V, Unbreaking III and Mending: 14 levels. */
  private void heavyAxe() {
    bench.player.holding(FakeItem.tool("iron_axe", 250).enchant("sharpness", 5).enchant("efficiency", 5)
        .enchant("unbreaking", 3).enchant("mending", 1));
  }

  private int max() {
    return cleave.getMaxStacks(cleave.getActiveLevel(bench.player));
  }

  private void fill(FakeLiving target) {
    cleave.shred(bench.player, target, max());
  }

  private void swing(FakeLiving target) {
    bench.kit.hit(bench.player, target, SWING, false);
  }
}
