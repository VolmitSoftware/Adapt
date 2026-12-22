package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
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
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Axes, second ability: Runic Hurl cuts, enchants, fills shred and detonates with a thrown axe. */
class RunicHurlTest {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final double SHARPNESS_FIVE = 3D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Worldsplitter splitter;
  private SunderingCleave cleave;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theOutboundFlightCutsThroughTheLevelsCount() {
    learn(1);
    List<FakeLiving> line = new ArrayList<>();
    for (int i = 0; i < 4; i++) {
      line.add(MutationKit.zombie(bench.world, 0.5D, 61D, 5.5D + i * 2D));
    }

    ProjectileRef axe = throwAxe(FakeItem.tool("iron_axe", 250));
    List<Boolean> passed = new ArrayList<>();
    for (FakeLiving zombie : line) {
      passed.add(bench.adapt.post(new ProjectileHitEvent(axe, zombie, null, null)).isCancelled());
      bench.advance(1);
    }

    assertThat(passed).containsExactly(true, true, true, false);
  }

  @Test
  void everyHitAddsTheEnchantBonusAndFillsShred() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, 61D, 6.5D);

    hit(throwAxe(FakeItem.tool("iron_axe", 250).enchant("sharpness", 5)), zombie);

    assertThat(zombie.damageTaken()).isCloseTo(throwDamage(1) + SHARPNESS_FIVE, within(1.0E-9D));
    assertThat(cleave.stacks(bench.player, zombie)).isEqualTo(max());
  }

  @Test
  void theBonusScalesWithTheLevel() {
    learn(3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, 61D, 6.5D);

    hit(throwAxe(FakeItem.tool("iron_axe", 250).enchant("sharpness", 5)), zombie);

    assertThat(zombie.damageTaken()).isCloseTo(throwDamage(1) + 1.5D * SHARPNESS_FIVE, within(1.0E-9D));
  }

  @Test
  void anAlreadyFullTargetDetonatesSunderRune() {
    learn(1);
    bench.kit.learn("enchanting", "axes", AbilitySlot.FIRST, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, 61D, 6.5D);
    cleave.shred(bench.player, zombie, max());

    hit(throwAxe(heavyAxe()), zombie);

    assertThat(zombie.damageTaken()).isCloseTo(throwDamage(1) + SHARPNESS_FIVE + 14D, within(1.0E-9D));
    assertThat(cleave.stacks(bench.player, zombie)).isZero();
  }

  @Test
  void sunderRunesCooldownHoldsASecondDetonation() {
    learn(1);
    bench.kit.learn("enchanting", "axes", AbilitySlot.FIRST, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, 61D, 6.5D);
    cleave.shred(bench.player, zombie, max());
    hit(throwAxe(lightAxe()), zombie);
    bench.advance(80);
    zombie.setHealth(20D);
    double first = zombie.damageTaken();
    cleave.shred(bench.player, zombie, max());
    splitter.clearCooldown(bench.player);

    hit(throwAxe(lightAxe()), zombie);

    assertThat(first).isGreaterThanOrEqualTo(throwDamage(1) + 1D + 2D);
    assertThat(zombie.damageTaken() - first).isCloseTo(throwDamage(1) + 1D, within(1.0E-9D));
    assertThat(cleave.stacks(bench.player, zombie)).isEqualTo(max());
  }

  @Test
  void atMostThreePlayersAreCutWithTheRunes() {
    learn(3);
    List<FakePlayer> rivals = new ArrayList<>();
    for (int i = 0; i < 4; i++) {
      rivals.add(bench.platform.player("Rival" + i, 0.5D, SignatureBench.Y, 5.5D + i * 2D));
    }

    ProjectileRef axe = throwAxe(FakeItem.tool("iron_axe", 250).enchant("sharpness", 5));
    for (FakePlayer rival : rivals) {
      bench.adapt.post(new ProjectileHitEvent(axe, rival, null, null));
      bench.advance(1);
    }

    List<Integer> stacks = rivals.stream().map((FakePlayer rival) -> cleave.stacks(bench.player, rival)).toList();
    assertThat(stacks).containsExactly(max(), max(), max(), 0);
  }

  @Test
  void theThrownAxeIsTheSameStackAndCostsNoLevels() {
    learn(1);
    bench.player.setLevel(10);
    ItemRef held = FakeItem.tool("iron_axe", 250).enchant("sharpness", 5);

    ProjectileRef axe = throwAxe(held);

    assertThat(AxesKit.carriedAxe(bench.player, axe.uuid())).isNotNull();
    assertThat(axe.item().type()).isEqualTo(held.type());
    assertThat(axe.item().enchantments()).isEqualTo(held.enchantments());
    assertThat(bench.world.entities().stream().filter((EntityRef entity) -> SNOWBALL.equals(entity.type())).count())
        .isEqualTo(1L);
    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
    assertThat(bench.player.level()).isEqualTo(10);
  }

  @Test
  void withoutTheAbilityTheThrowStopsOnTheFirstCreatureAndAddsNothing() {
    bench.kit.mutate("enchanting", "axes");
    splitter = bench.upgrade("axes", Worldsplitter.class, 1);
    cleave = bench.upgrade("axes", SunderingCleave.class, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, 61D, 6.5D);

    ProjectileRef axe = throwAxe(FakeItem.tool("iron_axe", 250).enchant("sharpness", 5));
    ProjectileHitEvent stop = bench.adapt.post(new ProjectileHitEvent(axe, zombie, null, null));
    bench.advance(1);

    assertThat(stop.isCancelled()).isFalse();
    assertThat(cleave.stacks(bench.player, zombie)).isLessThan(max());
  }

  private void learn(int level) {
    bench.ability("enchanting", "axes", AbilitySlot.SECOND, level);
    splitter = bench.upgrade("axes", Worldsplitter.class, 1);
    cleave = bench.upgrade("axes", SunderingCleave.class, 1);
  }

  private static ItemRef heavyAxe() {
    return FakeItem.tool("iron_axe", 250).enchant("sharpness", 5).enchant("efficiency", 5).enchant("unbreaking", 3)
        .enchant("mending", 1);
  }

  /** Sharpness I and Unbreaking I: a 1 point bonus and 2 levels to detonate. */
  private static ItemRef lightAxe() {
    return FakeItem.tool("iron_axe", 250).enchant("sharpness", 1).enchant("unbreaking", 1);
  }

  private double throwDamage(int worldsplitterLevel) {
    return AxeThrow.meleeBaseDamage(Id.minecraft("iron_axe")) * splitter.getDamageMultiplier(worldsplitterLevel);
  }

  private int max() {
    return cleave.getMaxStacks(cleave.getActiveLevel(bench.player));
  }

  private void hit(ProjectileRef axe, LivingRef target) {
    bench.adapt.post(new ProjectileHitEvent(axe, target, null, null));
    bench.advance(2);
  }

  private ProjectileRef throwAxe(ItemRef held) {
    List<EntityRef> before = new ArrayList<>(bench.world.entities());
    bench.player.holding(held);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    ProjectileRef found = null;
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef projectile && projectile.isValid() && SNOWBALL.equals(projectile.type())
          && !before.contains(entity)) {
        found = projectile;
      }
    }
    assertThat(found).as("a thrown axe").isNotNull();
    return found;
  }
}
