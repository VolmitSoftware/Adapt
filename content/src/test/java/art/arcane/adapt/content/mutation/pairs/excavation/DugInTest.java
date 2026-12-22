package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Excavation leading Blocking, third ability: Dug In guards a digger from every side for a moment after each dig. */
class DugInTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillBlocking.class));
    bench.player.holding(Ground.shovel());
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.teleport(new Loc(bench.world, 0.5D, Y, 0.5D, 0F, 0F), TeleportCause.PLUGIN);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "blocking", AbilitySlot.THIRD, level, Map.of());
  }

  private BlockRef dig() {
    return Ground.dig(bench, 0, Y - 1, 1, "dirt");
  }

  private EntityDamageByEntityEvent shot(double x, double y, double z) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, x, y, z)));
    FakeLiving shooter = Ground.hostile(bench, null, x, y, z);
    arrow.setShooter(shooter);
    arrow.setVelocity(new Vec3(0D, 0D, 1D));
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, arrow, shooter, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
  }

  private EntityDamageByEntityEvent melee(LivingRef attacker) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 3D, false, FinalDamage.IDENTITY));
  }

  @Test
  void aNaturalDirtDigOpensTheWindow() {
    learn(1);
    dig();

    assertThat(shot(0.5D, Y + 1D, 9.5D).isCancelled()).isTrue();
  }

  @Test
  void aPlacedDirtDigOpensNothing() {
    learn(1);
    PlacedBlocks store = PlacedBlocks.install();
    try {
      BlockRef block = bench.world.set(0, Y - 1, 1, "dirt").blockAt(0, Y - 1, 1);
      XpProvenance.recordPlacement(block, bench.player);
      bench.platform.protection().attemptBreak(bench.player, block);

      assertThat(shot(0.5D, Y + 1D, 9.5D).isCancelled()).isFalse();
    } finally {
      store.uninstall();
    }
  }

  @Test
  void projectilesFromBehindAreBlockedDuringTheWindow() {
    learn(1);
    dig();

    assertThat(shot(0.5D, Y + 1D, -8.5D).isCancelled()).isTrue();
  }

  @Test
  void projectilesFromTheSideAreBlockedToo() {
    learn(1);
    dig();

    assertThat(shot(9.5D, Y + 1D, 0.5D).isCancelled()).isTrue();
  }

  @Test
  void onlyTheFirstMeleeHitIsBlocked() {
    learn(1);
    dig();
    FakeLiving zombie = Ground.hostile(bench, null, 1.5D, Y, 0.5D);

    assertThat(melee(zombie).isCancelled()).isTrue();
    assertThat(melee(zombie).isCancelled()).isFalse();
  }

  @Test
  void aShotAfterTheMeleeBlockIsStillBlocked() {
    learn(1);
    dig();
    melee(Ground.hostile(bench, null, 1.5D, Y, 0.5D));

    assertThat(shot(0.5D, Y + 1D, 9.5D).isCancelled()).isTrue();
  }

  @Test
  void theWindowClosesAfterTwoSecondsAtLevelOne() {
    learn(1);
    dig();
    bench.advance(45);

    assertThat(shot(0.5D, Y + 1D, 9.5D).isCancelled()).isFalse();
  }

  @Test
  void theTopLevelKeepsTheWindowOpenFourSeconds() {
    learn(3);
    dig();
    bench.advance(60);
    assertThat(shot(0.5D, Y + 1D, 9.5D).isCancelled()).isTrue();

    bench.advance(30);
    assertThat(shot(0.5D, Y + 1D, 9.5D).isCancelled()).isFalse();
  }

  @Test
  void eachDigRenewsTheWindowAndGivesTheNextMeleeBlockOnlyWhenTheLastWindowEnded() {
    learn(1);
    dig();
    FakeLiving zombie = Ground.hostile(bench, null, 1.5D, Y, 0.5D);
    assertThat(melee(zombie).isCancelled()).isTrue();

    bench.advance(10);
    dig();
    assertThat(melee(zombie).isCancelled()).as("still the same window").isFalse();

    bench.advance(60);
    dig();
    assertThat(melee(zombie).isCancelled()).as("a new window").isTrue();
  }

  @Test
  void theShieldPaysItsUsualWear() {
    learn(1);
    dig();

    shot(0.5D, Y + 1D, 9.5D);
    bench.advance(1);

    assertThat(bench.player.inventory().offHand().damage()).isGreaterThan(0);
  }

  @Test
  void aShieldOnItsLastPointDoesNotAbsorb() {
    learn(1);
    FakeItem worn = FakeItem.tool("shield", 336);
    worn.setDamage(335);
    bench.player.inventory().setOffHand(worn);
    dig();

    assertThat(shot(0.5D, Y + 1D, 9.5D).isCancelled()).isFalse();
  }

  @Test
  void withoutAShieldInTheOffHandNothingIsBlocked() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.of("stick"));
    dig();

    assertThat(shot(0.5D, Y + 1D, 9.5D).isCancelled()).isFalse();
  }

  @Test
  void aDigWithoutAShovelOpensNothing() {
    learn(1);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    dig();

    assertThat(shot(0.5D, Y + 1D, 9.5D).isCancelled()).isFalse();
  }
}
