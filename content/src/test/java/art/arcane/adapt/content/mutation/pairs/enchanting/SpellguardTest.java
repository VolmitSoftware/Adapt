package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Blocking, second ability: Spellguard blocks magic from the front and stores it as rune charges. */
class SpellguardTest {
  private static final double FRONT = 2.5D;
  private static final double BEHIND = -2.5D;
  private static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillBlocking.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private Spellguard learn(int level) {
    bench.ability("enchanting", "blocking", AbilitySlot.SECOND, level);
    FakeItem shield = FakeItem.tool("shield", 336);
    shield.setEnchantment(Id.minecraft("protection"), 3);
    shield.setEnchantment(Id.minecraft("unbreaking"), 2);
    bench.player.inventory().setOffHand(shield);
    bench.player.setBlocking(true);
    return bench.handler("enchanting", "blocking", AbilitySlot.SECOND, Spellguard.class);
  }

  private TestMob caster(String type, double z) {
    return TestMob.spawn(bench.platform, type, 0.5D, 0.5D + z);
  }

  private EntityDamageByEntityEvent strike(EntityRef damager, DamageCause cause, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, damager, damager, cause, Id.minecraft("magic"), damage,
        false, FinalDamage.IDENTITY));
  }

  private PotionSplashEvent splash(EntityRef thrower) {
    FakeProjectile potion = bench.world.add(new FakeProjectile(Id.minecraft("splash_potion"),
        new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D)));
    potion.setShooter(thrower);
    return bench.adapt.post(new PotionSplashEvent(potion, FakeItem.of("splash_potion"),
        List.of(EffectInstance.of(INSTANT_DAMAGE, 1, 1)), Map.<LivingRef, Double>of(bench.player, 1D)));
  }

  private boolean effectRefused() {
    EntityPotionEffectEvent applied = bench.adapt.post(new EntityPotionEffectEvent(bench.player, INSTANT_DAMAGE, null,
        EffectInstance.of(INSTANT_DAMAGE, 1, 1), EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.POTION_SPLASH));
    return applied.isCancelled();
  }

  @Test
  void evokerFangsFromTheFrontAreBlockedAndCharge() {
    Spellguard guard = learn(1);

    EntityDamageByEntityEvent hit = strike(caster("evoker_fangs", FRONT), DamageCause.MAGIC, 6D);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(guard.stored(bench.player)).isEqualTo(1);
  }

  @Test
  void fangsFromBehindStillLand() {
    Spellguard guard = learn(1);

    EntityDamageByEntityEvent hit = strike(caster("evoker_fangs", BEHIND), DamageCause.MAGIC, 6D);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(guard.stored(bench.player)).isZero();
  }

  @Test
  void aLoweredShieldBlocksNothing() {
    learn(1);
    bench.player.setBlocking(false);

    assertThat(strike(caster("evoker_fangs", FRONT), DamageCause.MAGIC, 6D).isCancelled()).isFalse();
  }

  @Test
  void aSplashFromTheFrontAppliesNothing() {
    Spellguard guard = learn(1);

    splash(caster("witch", FRONT));

    assertThat(effectRefused()).isTrue();
    assertThat(guard.stored(bench.player)).isEqualTo(1);
  }

  @Test
  void aFlankPotionStillApplies() {
    Spellguard guard = learn(1);

    splash(caster("witch", BEHIND));

    assertThat(effectRefused()).isFalse();
    assertThat(guard.stored(bench.player)).isZero();
  }

  @Test
  void theSonicBoomWaitsForTheTopLevel() {
    learn(2);
    assertThat(strike(caster("warden", FRONT), DamageCause.SONIC_BOOM, 10D).isCancelled()).isFalse();
  }

  @Test
  void theSonicBoomIsBlockedAtTheTopLevel() {
    learn(3);
    assertThat(strike(caster("warden", FRONT), DamageCause.SONIC_BOOM, 10D).isCancelled()).isTrue();
  }

  @Test
  void witherSkullsWaitForTheSecondLevel() {
    learn(1);
    assertThat(strike(caster("wither_skull", FRONT), DamageCause.PROJECTILE, 8D).isCancelled()).isFalse();
  }

  @Test
  void chargesStopAtThree() {
    Spellguard guard = learn(1);

    for (int cast = 0; cast < 5; cast++) {
      strike(caster("evoker_fangs", FRONT), DamageCause.MAGIC, 6D);
    }

    assertThat(guard.stored(bench.player)).isEqualTo(3);
  }

  @Test
  void chargesExpire() {
    Spellguard guard = learn(1);
    guard.getConfig().chargeLifeMillis = -1L;

    strike(caster("evoker_fangs", FRONT), DamageCause.MAGIC, 6D);

    assertThat(guard.stored(bench.player)).isZero();
  }

  @Test
  void aMirrorGuardBlockReleasesEveryChargeAcrossTheWave() {
    Spellguard guard = learn(1);
    bench.upgrade("blocking", MirrorGuard.class, 4);
    for (int cast = 0; cast < 3; cast++) {
      strike(caster("evoker_fangs", FRONT), DamageCause.MAGIC, 6D);
    }
    TestMob attacker = caster("vindicator", FRONT);
    TestMob bystander = TestMob.spawn(bench.platform, "zombie", 1.5D, 0.5D + FRONT);
    MirrorGuard.raisedAt(bench.player, System.currentTimeMillis());

    EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY));
    bench.advance(3);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(guard.stored(bench.player)).isZero();
    assertThat(bystander.damageTaken()).isCloseTo(3 * 4D * 1.5D, within(1.0E-6D));
    assertThat(attacker.damageTaken()).isGreaterThan(3 * 4D * 1.5D);
  }

  @Test
  void theBurstOnAPlayerIsHalvedAndCapped() {
    Spellguard guard = learn(1);
    bench.upgrade("blocking", MirrorGuard.class, 4);
    for (int cast = 0; cast < 3; cast++) {
      strike(caster("evoker_fangs", FRONT), DamageCause.MAGIC, 6D);
    }
    guard.getConfig().chargeDamage = 20D;
    FakePlayer rival = bench.platform.player("Rival", 0.5D, SignatureBench.Y, 0.5D + FRONT);
    TestMob attacker = caster("vindicator", FRONT);
    MirrorGuard.raisedAt(bench.player, System.currentTimeMillis());

    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY));
    bench.advance(3);

    assertThat(rival.damageTaken()).isCloseTo(6D, within(1.0E-6D));
  }

  @Test
  void aBlockWithoutChargesReleasesNothing() {
    Spellguard guard = learn(1);
    bench.upgrade("blocking", MirrorGuard.class, 4);
    TestMob attacker = caster("vindicator", FRONT);
    TestMob bystander = TestMob.spawn(bench.platform, "zombie", 1.5D, 0.5D + FRONT);
    MirrorGuard.raisedAt(bench.player, System.currentTimeMillis());

    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY));
    bench.advance(3);

    assertThat(guard.stored(bench.player)).isZero();
    assertThat(bystander.damageTaken()).isZero();
  }
}
