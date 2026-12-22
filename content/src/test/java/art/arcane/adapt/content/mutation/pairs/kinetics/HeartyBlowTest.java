package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Herbalism, second ability: Hearty Blow turns saturation and hunger into damage. */
class HeartyBlowTest {
  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "herbalism", SkillHerbalism.class);
    k.holdMace();
    zombie = k.zombie(1.5D, 0.5D);
    feed(20, 5F);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aFullStrengthHitSpendsSaturationFirstForTwoDamagePerPoint() {
    k.learn(AbilitySlot.SECOND, 1, HeartyBlow.class);

    double damage = hit(zombie, 6D);

    assertThat(damage).isCloseTo(10D, within(1.0E-9D));
    assertThat(k.bench.player.saturation()).isCloseTo(3F, within(1.0E-6F));
    assertThat(k.bench.player.foodLevel()).isEqualTo(20);
  }

  @Test
  void theTopLevelSpendsFourPoints() {
    k.learn(AbilitySlot.SECOND, 3, HeartyBlow.class);

    double damage = hit(zombie, 6D);

    assertThat(damage).isCloseTo(14D, within(1.0E-9D));
    assertThat(k.bench.player.saturation()).isCloseTo(1F, within(1.0E-6F));
  }

  @Test
  void hungerNeverDropsBelowSix() {
    k.learn(AbilitySlot.SECOND, 3, HeartyBlow.class);
    feed(7, 0F);

    double first = hit(zombie, 6D);
    k.bench.advance(1);
    double second = hit(zombie, 6D);

    assertThat(first).isCloseTo(8D, within(1.0E-9D));
    assertThat(second).isCloseTo(6D, within(1.0E-9D));
    assertThat(k.bench.player.foodLevel()).isEqualTo(6);
  }

  @Test
  void aWeakSwingSpendsNothing() {
    k.learn(AbilitySlot.SECOND, 3, HeartyBlow.class);
    k.bench.player.attackStrength(0.5F, true);

    double damage = hit(zombie, 3D);

    assertThat(damage).isCloseTo(3D, within(1.0E-9D));
    assertThat(k.bench.player.saturation()).isCloseTo(5F, within(1.0E-6F));
  }

  @Test
  void aPlayerTakesAtMostThreeExtra() {
    k.learn(AbilitySlot.SECOND, 3, HeartyBlow.class);
    FakePlayer other = k.bench.platform.player("Other", 1.5D, SignatureBench.Y, 0.5D);

    double damage = hit(other, 6D);

    assertThat(damage).isCloseTo(9D, within(1.0E-9D));
    assertThat(k.bench.player.saturation()).isCloseTo(2F, within(1.0E-6F));
  }

  @Test
  void aRunningSpearHitWithNoSwingCountsAtFullStrength() {
    k.learn(AbilitySlot.SECOND, 1, HeartyBlow.class);
    k.holdSpear();

    double damage = k.bench.adapt.post(k.damage(zombie, "player_attack", 6D)).damage();

    assertThat(damage).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aWithoutTheAbilityTheHitIsUnchanged() {
    double damage = hit(zombie, 6D);

    assertThat(damage).isCloseTo(6D, within(1.0E-9D));
    assertThat(k.bench.player.saturation()).isCloseTo(5F, within(1.0E-6F));
  }

  @Test
  void aSmashGrowsCometsShockwaveByTheBonusShare() throws ReflectiveOperationException {
    k.learn(AbilitySlot.SECOND, 1, HeartyBlow.class);
    Comet comet = k.bench.upgrade("kinetics", Comet.class, 1);
    FakeLiving bystander = k.zombie(4D, 0D);
    k.bench.player.setFallDistance(6F);
    k.bench.adapt.post(new PrePlayerAttackEntityEvent(k.bench.player, zombie, true));

    k.bench.adapt.post(new EntityAttemptSmashAttackEvent(k.bench.player, zombie, k.bench.player.inventory().mainHand(),
        true, UseResult.DEFAULT));
    k.bench.advance(2);

    double share = 4D / MaceSmash.damage(6D, k.bench.player.inventory().mainHand());
    assertThat(bystander.damageTaken()).isCloseTo(waveDamage(comet, 1) * (1D + share), within(1.0E-9D));
  }

  /** Comet keeps its wave damage package-private; the test reads it rather than repeating the config numbers. */
  private static double waveDamage(Comet comet, int level) throws ReflectiveOperationException {
    Method wave = Comet.class.getDeclaredMethod("getWaveDamage", int.class);
    wave.setAccessible(true);
    return (double) wave.invoke(comet, level);
  }

  private double hit(LivingRef target, double amount) {
    k.bench.adapt.post(new PrePlayerAttackEntityEvent(k.bench.player, target, true));
    EntityDamageByEntityEvent e = new EntityDamageByEntityEvent(target, k.bench.player, k.bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), amount, false, FinalDamage.IDENTITY);
    return k.bench.adapt.post(e).damage();
  }

  private void feed(int food, float saturation) {
    k.bench.player.setFoodLevel(food);
    k.bench.player.setSaturation(saturation);
  }
}
