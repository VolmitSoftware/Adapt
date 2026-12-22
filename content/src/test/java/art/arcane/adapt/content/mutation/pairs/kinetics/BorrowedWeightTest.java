package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Enchanting, third ability: Borrowed Weight lends the hotbar mace's Density and Breach to a running spear. */
class BorrowedWeightTest {
  private static final double SPRINT = 0.28D;

  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving husk;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "enchanting", SkillEnchanting.class);
    k.holdSpear();
    husk = k.zombie(0.5D, 2.5D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aSprintCountsItsSpeedAsBlocksFallen() {
    k.learn(AbilitySlot.THIRD, 3, BorrowedWeight.class);
    hotbar(1, FakeItem.tool("mace", 500).enchant("density", 5));

    double damage = run(SPRINT, husk);

    assertThat(damage).isCloseTo(10D + (0.5D * 5D * SPRINT * 20D), within(1.0E-9D));
  }

  @Test
  void aLowerLevelBorrowsLess() {
    k.learn(AbilitySlot.THIRD, 1, BorrowedWeight.class);
    hotbar(1, FakeItem.tool("mace", 500).enchant("density", 5));

    double damage = run(SPRINT, husk);

    assertThat(damage).isCloseTo(10D + (0.5D * 5D * SPRINT * 20D * 0.6D), within(1.0E-9D));
  }

  @Test
  void speedCountsUpToTenBlocksPerSecond() {
    k.learn(AbilitySlot.THIRD, 3, BorrowedWeight.class);
    hotbar(1, FakeItem.tool("mace", 500).enchant("density", 5));

    double damage = run(0.8D, husk);

    assertThat(damage).isCloseTo(10D + 25D, within(1.0E-9D));
  }

  @Test
  void withoutAMaceInTheHotbarThereIsNoBonus() {
    k.learn(AbilitySlot.THIRD, 3, BorrowedWeight.class);

    assertThat(run(SPRINT, husk)).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aMaceBuriedInThePackDoesNotCount() {
    k.learn(AbilitySlot.THIRD, 3, BorrowedWeight.class);
    k.bench.player.inventory().setItem(20, FakeItem.tool("mace", 500).enchant("density", 5));

    assertThat(run(SPRINT, husk)).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aMaceWithNeitherEnchantmentLendsNothing() {
    k.learn(AbilitySlot.THIRD, 3, BorrowedWeight.class);
    hotbar(1, FakeItem.tool("mace", 500).enchant("smite", 5));

    assertThat(run(SPRINT, husk)).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aWalkIsTooSlow() {
    k.learn(AbilitySlot.THIRD, 3, BorrowedWeight.class);
    hotbar(1, FakeItem.tool("mace", 500).enchant("density", 5));

    assertThat(run(0.2D, husk)).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void breachIgnoresPartOfAMobsArmor() {
    k.learn(AbilitySlot.THIRD, 3, BorrowedWeight.class);
    hotbar(1, FakeItem.tool("mace", 500).enchant("breach", 4));
    husk.setAttributeBase(Attributes.ARMOR, 20D);

    double damage = run(SPRINT, husk);

    assertThat(damage).isGreaterThan(10D);
  }

  @Test
  void againstPlayersDensityIsHalvedAndBreachIsNotBorrowed() {
    k.learn(AbilitySlot.THIRD, 3, BorrowedWeight.class);
    hotbar(1, FakeItem.tool("mace", 500).enchant("density", 5).enchant("breach", 4));
    FakePlayer rival = k.bench.world.add(new FakePlayer("Rival", new Loc(k.bench.world, 0.5D, SignatureBench.Y, 2.5D)));
    rival.setAttributeBase(Attributes.ARMOR, 20D);

    double damage = run(SPRINT, rival);

    assertThat(damage).isCloseTo(10D + (0.5D * 5D * SPRINT * 20D * 0.5D), within(1.0E-9D));
  }

  @Test
  void aMaceInHandIsNotASpearHit() {
    k.learn(AbilitySlot.THIRD, 3, BorrowedWeight.class);
    hotbar(1, FakeItem.tool("mace", 500).enchant("density", 5));
    k.holdMace();

    assertThat(run(SPRINT, husk)).isCloseTo(10D, within(1.0E-9D));
  }

  private double run(double speed, FakeLiving target) {
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(speed, 0D, 0D)));
    return k.bench.kit.hit(k.bench.player, target, 10D, false).damage();
  }

  private void hotbar(int slot, FakeItem item) {
    k.bench.player.inventory().setItem(slot, item);
  }
}
