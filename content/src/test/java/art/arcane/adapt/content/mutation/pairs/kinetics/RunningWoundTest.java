package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.adaptation.sword.SwordsBloodyBlade;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class RunningWoundTest {
  @TempDir
  Path data;
  private KineticsBench k;
  private FakeLiving target;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "swords", SkillSwords.class);
    k.holdSpear();
    target = k.zombie(0.5D, 2D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aFullChargeMakesFiveMagicPulsesCreditedToTheAttacker() {
    learn(3);
    move(0.36D);
    strike();
    k.bench.advance(19);
    assertThat(target.damageTaken()).isZero();
    k.bench.advance(1);
    assertThat(target.damageTaken()).isEqualTo(1D);
    assertThat(target.lastDamageType()).isEqualTo(Id.minecraft("magic"));
    assertThat(target.lastDamageSource()).isSameAs(k.bench.player);
    k.bench.advance(100);
    assertThat(target.damageTaken()).isEqualTo(5D);
  }

  @Test
  void aFirstRankJogBleedsOnlyOnce() {
    learn(1);
    move(0.19D);
    strike();
    k.bench.advance(120);
    assertThat(target.damageTaken()).isEqualTo(1D);
  }

  @Test
  void movesWithinOneTickAddUpToAnIntermediateCharge() {
    learn(2);
    move(0.12D);
    move(0.12D);
    strike();
    k.bench.advance(120);
    assertThat(target.damageTaken()).isEqualTo(3D);
  }

  @Test
  void aShuffleDoesNotOpenAWound() {
    learn(3);
    move(0.16D);
    strike();
    k.bench.advance(120);
    assertThat(target.damageTaken()).isZero();
  }

  @Test
  void aStaleChargeCannotBeSavedForAnotherHit() {
    learn(3);
    move(0.36D);
    k.bench.player.setTicksLived(k.bench.player.ticksLived() + 3);
    strike();
    k.bench.advance(120);
    assertThat(target.damageTaken()).isZero();
  }

  @Test
  void aMaceDoesNotCountAsASpear() {
    learn(3);
    k.holdMace();
    move(0.36D);
    strike();
    k.bench.advance(120);
    assertThat(target.damageTaken()).isZero();
  }

  @Test
  void aBlockedHitDoesNotBleed() {
    learn(3);
    move(0.36D);
    EntityDamageByEntityEvent hit = k.damage(target, "player_attack", 6D);
    hit.setCancelled(true);
    k.bench.adapt.post(hit);
    k.bench.advance(120);
    assertThat(target.damageTaken()).isZero();
  }

  @Test
  void theBleedStopsWhenTheTargetDies() {
    learn(3);
    move(0.36D);
    strike();
    k.bench.advance(21);
    target.setDead(true);
    k.bench.advance(100);
    assertThat(target.damageTaken()).isEqualTo(1D);
  }

  @Test
  void bloodyBladeMustBeLearned() {
    k.learn(AbilitySlot.FIRST, 3, RunningWound.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    move(0.36D);
    strike();
    k.bench.advance(120);
    assertThat(target.damageTaken()).isZero();
  }

  @Test
  void chargeLanceMustBeLearned() {
    k.learn(AbilitySlot.FIRST, 3, RunningWound.class);
    k.bench.upgrade("swords", Witherblade.class, 1);
    move(0.36D);
    strike();
    k.bench.advance(120);
    assertThat(target.damageTaken()).isZero();
  }

  @Test
  void aFullyAbsorbedStrikeCannotOpenAWound() {
    learn(3);
    move(0.36D);
    k.bench.adapt.post(new EntityDamageByEntityEvent(target, k.bench.player, k.bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 6D, false, amount -> 0D));
    k.bench.advance(120);
    assertThat(target.damageTaken()).isZero();
  }

  @Test
  void aMagicPulseCannotOpenAnotherWound() {
    learn(3);
    move(0.36D);
    k.bench.adapt.post(k.damage(target, "magic", 1D));
    k.bench.advance(120);
    assertThat(target.damageTaken()).isZero();
  }

  @Test
  void teleportingDiscardsThePreviousStride() {
    learn(3);
    move(0.36D);
    Loc at = k.bench.player.location();
    k.bench.adapt.post(new PlayerTeleportEvent(k.bench.player, at, at.add(5D, 0D, 0D), TeleportCause.UNKNOWN));
    strike();
    k.bench.advance(120);
    assertThat(target.damageTaken()).isZero();
  }

  @Test
  void crossingAWorldBoundaryIsNotACharge() {
    learn(3);
    Loc at = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, new Loc(new FakeWorld("other"), 3D, 64D, 1D), at));
    strike();
    k.bench.advance(120);
    assertThat(target.damageTaken()).isZero();
  }

  @Test
  void invalidDamageAndSpeedRangesCannotScheduleBleeds() {
    learn(3);
    RunningWound.Config config = k.bench.handler("kinetics", "swords", RunningWound.class).getConfig();
    move(0.36D);
    config.damagePerSecond = Double.NaN;
    strike();
    config.damagePerSecond = 1D;
    config.fullSpeed = config.jogSpeed;
    strike();
    k.bench.advance(120);
    assertThat(target.damageTaken()).isZero();
  }

  @Test
  void enteringProtectionEndsTheCutAndItNeverRestarts() {
    Protector claim = new Protector() {
      @Override
      public String name() {
        return "claim";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc at, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.PVE;
      }
    };
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      firstPulse();
      AdaptApi.protection().register(claim);
      try {
        k.bench.advance(20);
        assertThat(spy.named("running_wound_cut").getFirst().attach().ended()).isTrue();
      } finally {
        AdaptApi.protection().unregister(claim);
      }
      k.bench.advance(100);
      assertThat(target.damageTaken()).isEqualTo(1D);
    }
  }

  @Test
  void disconnectingDoesNotLeaveUnattributedDamage() {
    firstPulse();
    k.bench.player.setOnline(false);
    k.bench.advance(100);
    assertThat(target.damageTaken()).isEqualTo(1D);
  }

  @Test
  void aVictimChangingWorldEndsTheBleed() {
    firstPulse();
    target.teleport(new Loc(new FakeWorld("other"), 1D, 61D, 1D), TeleportCause.UNKNOWN);
    k.bench.advance(100);
    assertThat(target.damageTaken()).isEqualTo(1D);
  }

  @Test
  void unlearningTheAbilityStopsTheRemainingPulses() {
    firstPulse();
    k.bench.kit.learn("kinetics", "swords", AbilitySlot.FIRST, 0);
    k.bench.advance(100);
    assertThat(target.damageTaken()).isEqualTo(1D);
  }

  @Test
  void losingTheWitherbladePrerequisiteStopsTheRemainingPulses() {
    firstPulse();
    k.bench.upgrade("swords", Witherblade.class, 0);
    k.bench.advance(100);
    assertThat(target.damageTaken()).isEqualTo(1D);
  }

  @Test
  void theDropOfAPulseIsShownToAModdedPackHolderWhereTheCutIsNotAttached() {
    CueClients clients = CueClients.install(k.bench.adapt, k.bench.player).pack(k.bench.player);
    clients.plain(2.5D, SignatureBench.Y, 2.5D);

    firstPulse();

    assertThat(clients.shown(k.bench.player)).contains(PackLook.BLOOD_SMALL.model(0));
  }

  private void firstPulse() {
    learn(3);
    move(0.36D);
    strike();
    k.bench.advance(20);
    assertThat(target.damageTaken()).isEqualTo(1D);
  }

  private void learn(int level) {
    k.learn(AbilitySlot.FIRST, level, RunningWound.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.bench.upgrade("swords", Witherblade.class, 1);
    assertThat(KineticsKit.learned(KineticsChargeLance.ID, k.bench.player)).as("Charge Lance").isPositive();
    assertThat(KineticsKit.learned(SwordsBloodyBlade.ID, k.bench.player)).as("Bloody Blade").isPositive();
    assertThat(k.bench.handler("kinetics", "swords", RunningWound.class).getActiveLevel(k.bench.player))
        .as("Running Wound").isEqualTo(level);
  }

  private void move(double distance) {
    Loc at = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, at.add(0D, 0D, -distance), at));
  }

  private void strike() {
    k.bench.kit.hit(k.bench.player, target, 6D, false);
  }
}
