package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Excavation leading Axes, third ability: Felling Slam slams with an axe, runs the line farther and shreds armor. */
class FellingSlamTest {
  private static final int Y = SignatureBench.Y;
  private static final double AXE = 9D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Landshaper landshaper;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillAxes.class));
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    for (int x = -4; x <= 4; x++) {
      for (int z = -3; z <= 16; z++) {
        bench.world.set(x, Y - 1, z, "dirt");
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "axes", AbilitySlot.THIRD, level, Map.of());
    landshaper = Ground.landshaper(bench);
  }

  private PlayerInteractEvent slam() {
    PlayerInteractEvent use = Ground.sneakUse(bench, bench.world.blockAt(0, Y - 1, 0));
    bench.advance(1);
    return use;
  }

  private FakeLiving zombie(double z) {
    return Ground.hostile(bench, landshaper, 0.5D, Y, z);
  }

  private SunderingCleave cleave() {
    return bench.registry.getSkill("axes").getUpgrades().stream().filter(SunderingCleave.class::isInstance)
        .map(SunderingCleave.class::cast).findFirst().orElseThrow();
  }

  private ItemRef held() {
    return bench.player.inventory().mainHand();
  }

  @Test
  void anAxeSlamAddsTheAxesBlowAndShredsArmor() {
    learn(1);
    FakeLiving zombie = zombie(3.5D);
    double base = landshaper.slamDamage(bench.player);

    assertThat(slam().isCancelled()).isTrue();

    assertThat(zombie.damageTaken()).isCloseTo(base + AXE, within(1.0E-6D));
    assertThat(cleave().stacks(bench.player, zombie)).isEqualTo(2);
    assertThat(held().damage()).as("the axe pays its own wear in place of the slam's").isEqualTo(2);
  }

  @Test
  void theLevelRaisesTheSunderStacks() {
    learn(3);
    FakeLiving zombie = zombie(3.5D);

    slam();

    assertThat(cleave().stacks(bench.player, zombie)).isEqualTo(4);
  }

  @Test
  void theLineRunsThreeBlocksPastLandshapersAndHitsEachTargetOnce() {
    learn(1);
    FakeLiving overlap = zombie(6.8D);
    FakeLiving extended = zombie(9.5D);
    FakeLiving beyond = zombie(12.5D);
    double base = landshaper.slamDamage(bench.player);

    slam();

    assertThat(overlap.damageTaken()).isCloseTo(base + AXE, within(1.0E-6D));
    assertThat(extended.damageTaken()).isCloseTo(base + AXE, within(1.0E-6D));
    assertThat(cleave().stacks(bench.player, extended)).isEqualTo(2);
    assertThat(beyond.damageTaken()).isZero();
  }

  @Test
  void aShovelSlamBorrowsTheBestHotbarAxe() {
    learn(1);
    bench.player.holding(Ground.shovel());
    bench.player.inventory().setItem(3, FakeItem.tool("iron_axe", 250));
    bench.player.inventory().setItem(4, FakeItem.tool("wooden_axe", 59));
    FakeLiving zombie = zombie(3.5D);
    double base = landshaper.slamDamage(bench.player);

    slam();

    assertThat(zombie.damageTaken()).isCloseTo(base + AXE, within(1.0E-6D));
    assertThat(bench.player.inventory().item(3).damage()).isEqualTo(2);
    assertThat(bench.player.inventory().item(4).damage()).isZero();
  }

  @Test
  void aRaisedShieldOnTheLineGoesDown() {
    learn(1);
    FakeLiving zombie = zombie(3.5D);
    zombie.setEquipment(EquipmentSlot.OFF_HAND, FakeItem.of("shield"));
    zombie.setHandRaised(true);

    slam();

    assertThat(zombie.isHandRaised()).isFalse();
  }

  @Test
  void anAxeOnALogStillStripsIt() {
    learn(3);
    FakeLiving zombie = zombie(3.5D);
    bench.world.set(0, Y - 1, 0, "oak_log");

    assertThat(slam().isCancelled()).isFalse();

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void withoutTheAbilityAnAxeDoesNotSlam() {
    learn(0);
    FakeLiving zombie = zombie(3.5D);

    assertThat(slam().isCancelled()).isFalse();

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void landshapersCooldownHoldsTheNextSlam() {
    learn(1);
    FakeLiving zombie = zombie(3.5D);
    slam();
    double first = zombie.damageTaken();

    slam();

    assertThat(zombie.damageTaken()).isEqualTo(first);
    assertThat(landshaper.slamRemaining(bench.player.uuid())).isPositive();
  }
}
