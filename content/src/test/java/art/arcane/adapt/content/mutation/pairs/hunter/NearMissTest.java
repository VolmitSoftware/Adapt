package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.hunter.HunterStruck;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Agility, third ability: Near Miss turns a sidestepped shot into Blood Frenzy and a blood trail. */
class NearMissTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private Untouchable untouchable;
  private final List<BloodFrenzy.Grant> grants = new ArrayList<>();
  private Subscription frenzies = Subscription.NONE;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "agility", SkillAgility.class);
    hunter.mutateOnly();
    untouchable = hunter.bench.upgrade("agility", Untouchable.class, 1);
    alwaysDodge();
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    hunter.bench.player.setSprinting(true);
    hunter.bench.player.setHealth(10D);
    frenzies = BloodFrenzy.onFrenzy((BloodFrenzy.Grant grant) -> {
      if (grant.cause() == BloodFrenzy.Cause.ABILITY) {
        grants.add(grant);
      }
    });
  }

  @AfterEach
  void stop() {
    frenzies.cancel();
    hunter.close();
  }

  @Test
  void aSidesteppedShotSetsOffBloodFrenzyAndChargesHunger() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    dodge(skeleton());
    hunter.bench.advance(1);

    assertThat(grants).hasSize(1);
    assertThat(hunter.bench.player.hasEffect(HunterStruck.HUNGER)).isTrue();
  }

  @Test
  void aSidesteppedArrowSetsOffTheFrenzyItselfInsteadOfCountingAsAHit() {
    hunter.relearn(AbilitySlot.THIRD, 1);

    EntityDamageByEntityEvent shot = shoot(skeleton());

    assertThat(shot.isCancelled()).isTrue();
    assertThat(grants).hasSize(1);
  }

  @Test
  void aSecondDodgeInsideTheIntervalDoesNotFireAgain() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    HunterMob skeleton = skeleton();
    NearMiss nearMiss = nearMiss();

    dodge(skeleton);
    boolean ready = hunter.bench.ready(nearMiss);
    dodge(skeleton);

    assertThat(ready).isFalse();
    assertThat(grants).hasSize(1);
    assertThat(nearMiss.cooldownMillis(1)).isEqualTo(4_000L);
    assertThat(nearMiss.cooldownMillis(3)).isEqualTo(2_000L);
  }

  @Test
  void theShooterIsPutOnTheBloodTrailAtFullHealth() {
    hunter.relearn(AbilitySlot.THIRD, 1);
    HunterMob skeleton = skeleton();

    EntityDamageByEntityEvent shot = shoot(skeleton);

    assertThat(shot.isCancelled()).isTrue();
    assertThat(skeleton.health()).isEqualTo(20D);
    assertThat(HunterKit.trailed(hunter.bench.player, skeleton)).isTrue();
  }

  @Test
  void aDispenserArrowDoesNotCount() {
    hunter.relearn(AbilitySlot.THIRD, 3);

    EntityDamageByEntityEvent shot = shoot(null);

    assertThat(shot.isCancelled()).isTrue();
    assertThat(grants).isEmpty();
  }

  @Test
  void aDodgeWhileNotSprintingDoesNotCount() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    Untouchable.extraDodge(Id.adapt("test/near_miss"), (player, projectile) -> 1D);
    hunter.bench.player.setSprinting(false);

    try {
      shoot(skeleton());
    } finally {
      Untouchable.extraDodge(Id.adapt("test/near_miss"), (player, projectile) -> 0D);
    }

    assertThat(grants).isEmpty();
  }

  @Test
  void withoutBloodFrenzyNothingFires() {
    hunter.relearn(AbilitySlot.THIRD, 3);
    hunter.bench.profile.getData().getSkillLine("hunter")
        .setAdaptation(hunter.bench.registry.getAdaptation(BloodFrenzy.ID), 0);
    HunterMob skeleton = skeleton();

    shoot(skeleton);

    assertThat(grants).isEmpty();
    assertThat(HunterKit.trailed(hunter.bench.player, skeleton)).isFalse();
  }

  private HunterMob skeleton() {
    return hunter.mob("skeleton", 0.5D, 8.5D);
  }

  private NearMiss nearMiss() {
    return hunter.bench.handler("hunter", "agility", AbilitySlot.THIRD, NearMiss.class);
  }

  /** Hands Near Miss a sidestep of an arrow from {@code shooter} without the damage event. */
  private void dodge(EntityRef shooter) {
    FakeProjectile arrow = hunter.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(hunter.bench.world, 0.5D, SignatureBench.Y + 1D, 6.5D)));
    arrow.setShooter(shooter);
    hunter.bench.platform.host().track(arrow);
    nearMiss().sidestepped(hunter.bench.player, arrow);
  }

  /** An arrow from {@code shooter}, or from no one as a dispenser fires it, strikes the bench player. */
  private EntityDamageByEntityEvent shoot(EntityRef shooter) {
    FakeProjectile arrow = hunter.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(hunter.bench.world, 0.5D, SignatureBench.Y + 1D, 6.5D)));
    arrow.setShooter(shooter);
    hunter.bench.platform.host().track(arrow);
    return hunter.bench.adapt.post(new EntityDamageByEntityEvent(hunter.bench.player, arrow,
        shooter == null ? arrow : shooter, DamageCause.PROJECTILE, Id.minecraft("arrow"), 3D, false,
        FinalDamage.IDENTITY));
  }

  private void alwaysDodge() {
    try {
      Object config = untouchable.getConfig();
      Field base = config.getClass().getDeclaredField("dodgeChanceBase");
      Field perLevel = config.getClass().getDeclaredField("dodgeChancePerLevel");
      base.setAccessible(true);
      perLevel.setAccessible(true);
      base.set(config, 1D);
      perLevel.set(config, 0D);
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
  }
}
