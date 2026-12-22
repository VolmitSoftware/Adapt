package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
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

/** Axes leading Kinetics, third ability: Counterweight cuts knockback from others and charges the next axe hit. */
class CounterweightTest {
  private static final Vec3 SHOVE = new Vec3(0D, 0.4D, 1D);

  @TempDir
  Path data;

  private AxesBench axes;
  private Counterweight counterweight;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillKinetics.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void enemyKnockbackIsCutAndCharged() {
    learn(1);
    FakeLiving zombie = zombie();

    EntityKnockbackEvent e = shove(EntityKnockbackEvent.Cause.ENTITY_ATTACK, zombie, zombie);

    assertThat(e.knockback().z()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(counterweight.charges(axes.bench.player)).isEqualTo(1);
  }

  @Test
  void theTopLevelStopsKnockbackAndChargesCapAtThree() {
    learn(3);
    FakeLiving zombie = zombie();
    EntityKnockbackEvent e = null;
    for (int i = 0; i < 5; i++) {
      e = shove(EntityKnockbackEvent.Cause.ENTITY_ATTACK, zombie, zombie);
    }

    assertThat(e.knockback().length()).isZero();
    assertThat(counterweight.charges(axes.bench.player)).isEqualTo(3);
  }

  @Test
  void ownWindChargeAndMaceLaunchAreNotCutAndStoreNothing() {
    learn(3);
    ProjectileRef windCharge = (ProjectileRef) axes.bench.world.spawn(Id.minecraft("snowball"),
        axes.bench.player.location(), (EntityRef entity) -> ((ProjectileRef) entity).setShooter(axes.bench.player));

    EntityKnockbackEvent wind = shove(EntityKnockbackEvent.Cause.EXPLOSION, windCharge, axes.bench.player);
    EntityKnockbackEvent mace = shove(EntityKnockbackEvent.Cause.ENTITY_ATTACK, axes.bench.player, axes.bench.player);

    assertThat(wind.knockback()).isEqualTo(SHOVE);
    assertThat(mace.knockback()).isEqualTo(SHOVE);
    assertThat(counterweight.charges(axes.bench.player)).isZero();
  }

  @Test
  void ownExplosionIsNotCut() {
    learn(3);
    FakeLiving tnt = new FakeLiving(Id.minecraft("tnt"), new Loc(axes.bench.world, 0.5D, 61D, 2.5D));
    blast(tnt, axes.bench.player);

    EntityKnockbackEvent e = shove(EntityKnockbackEvent.Cause.EXPLOSION, null, null);

    assertThat(e.knockback()).isEqualTo(SHOVE);
    assertThat(counterweight.charges(axes.bench.player)).isZero();
  }

  @Test
  void aCreeperBlastIsCutAndCharges() {
    learn(1);
    FakeLiving creeper = new FakeLiving(Id.minecraft("creeper"), new Loc(axes.bench.world, 0.5D, 61D, 2.5D));
    blast(creeper, creeper);

    EntityKnockbackEvent e = shove(EntityKnockbackEvent.Cause.EXPLOSION, null, null);

    assertThat(e.knockback().z()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(counterweight.charges(axes.bench.player)).isEqualTo(1);
  }

  @Test
  void knockbackWithNoKnownCauseIsLeftAlone() {
    learn(3);

    EntityKnockbackEvent e = shove(EntityKnockbackEvent.Cause.EXPLOSION, null, null);

    assertThat(e.knockback()).isEqualTo(SHOVE);
  }

  @Test
  void chargesAreSpentOnTheNextAxeHit() {
    learn(1);
    FakeLiving zombie = zombie();
    shove(EntityKnockbackEvent.Cause.ENTITY_ATTACK, zombie, zombie);
    shove(EntityKnockbackEvent.Cause.ENTITY_ATTACK, zombie, zombie);

    EntityDamageByEntityEvent first = axes.bench.kit.hit(axes.bench.player, zombie, 5D, false);
    axes.bench.advance(2);
    EntityDamageByEntityEvent second = axes.bench.kit.hit(axes.bench.player, zombie, 5D, false);

    assertThat(first.damage()).isEqualTo(5D + 2 * 2D);
    assertThat(zombie.velocity().lengthSquared()).isPositive();
    assertThat(second.damage()).isEqualTo(5D);
    assertThat(counterweight.charges(axes.bench.player)).isZero();
  }

  @Test
  void withoutAnAxeInHandNothingIsCut() {
    learn(3);
    axes.bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakeLiving zombie = zombie();

    EntityKnockbackEvent e = shove(EntityKnockbackEvent.Cause.ENTITY_ATTACK, zombie, zombie);

    assertThat(e.knockback()).isEqualTo(SHOVE);
    assertThat(counterweight.charges(axes.bench.player)).isZero();
  }

  private void learn(int level) {
    axes.bench.ability("axes", "kinetics", AbilitySlot.THIRD, level);
    counterweight = axes.bench.handler("axes", "kinetics", AbilitySlot.THIRD, Counterweight.class);
  }

  private FakeLiving zombie() {
    return MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  private EntityKnockbackEvent shove(EntityKnockbackEvent.Cause cause, EntityRef source, EntityRef attacker) {
    EntityKnockbackEvent e = new EntityKnockbackEvent(axes.bench.player, cause, SHOVE);
    e.setSources(source, attacker);
    return axes.bench.adapt.post(e);
  }

  private void blast(EntityRef damager, EntityRef causing) {
    axes.bench.adapt.post(new EntityDamageByEntityEvent(axes.bench.player, damager, causing, DamageCause.ENTITY_EXPLOSION,
        Id.minecraft("explosion"), 4D, false, FinalDamage.IDENTITY));
  }
}
