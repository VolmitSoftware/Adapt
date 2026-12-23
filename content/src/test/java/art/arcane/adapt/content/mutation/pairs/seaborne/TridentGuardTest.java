package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Seaborne leading Blocking, first ability: Trident Guard blocks on the draw and loads the throw. */
class TridentGuardTest {
  private static final double THROW = 8D;

  @TempDir
  Path data;

  private GuardRig rig;

  @BeforeEach
  void start() {
    rig = new GuardRig(data);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void emptyHandRightClicksDoNotStartADraw() {
    TridentGuard guard = rig.sea.ability(AbilitySlot.FIRST, 1, TridentGuard.class);
    for (InteractAction action : List.of(InteractAction.RIGHT_CLICK_AIR, InteractAction.RIGHT_CLICK_BLOCK)) {
      guard.on(new PlayerInteractEvent(rig.player, action, Hand.MAIN_HAND, null, null, null, null, null, null));
    }

    assertThat(rig.melee(rig.zombie(2D), 6D).isCancelled()).isFalse();
  }

  @Test
  void aDrawnTridentWithAnOffHandShieldBlocksAFrontalHitAndWearsTheShield() {
    learn(1);
    rig.draw();

    EntityDamageByEntityEvent hit = rig.melee(rig.zombie(2D), 6D);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(rig.shieldWear()).isEqualTo(6);
  }

  @Test
  void aHitFromBehindIsNotBlocked() {
    learn(3);
    rig.draw();

    EntityDamageByEntityEvent hit = rig.melee(rig.zombie(-2D), 6D);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(rig.shieldWear()).isZero();
  }

  @Test
  void withoutTheDrawNothingIsBlocked() {
    learn(3);
    rig.player.inventory().setMainHand(FakeItem.tool("trident", 250));

    assertThat(rig.melee(rig.zombie(2D), 6D).isCancelled()).isFalse();
  }

  @Test
  void aPerfectGuardRunsWhenTheDrawStartsInsideTheParryWindow() throws InterruptedException {
    learn(1);
    MirrorGuard mirror = rig.mirrorGuard();
    List<EntityDamageByEntityEvent> perfect = new ArrayList<>();
    Subscription heard = MirrorGuard.onCancel((PlayerRef p, EntityDamageByEntityEvent hit) -> perfect.add(hit));
    try {
      rig.draw();
      EntityDamageByEntityEvent timed = rig.melee(rig.zombie(2D), 6D);
      rig.draw();
      Thread.sleep(mirror.windowMillis(rig.player) + 100L);
      EntityDamageByEntityEvent late = rig.melee(rig.zombie(2D), 6D);

      assertThat(timed.isCancelled()).isTrue();
      assertThat(perfect).containsExactly(timed);
      assertThat(late.isCancelled()).isTrue();
    } finally {
      heard.cancel();
    }
  }

  @Test
  void aTimedHitMirrorGuardRefusesIsStillBlocked() {
    learn(1);
    rig.mirrorGuard();
    rig.draw();
    rig.melee(rig.zombie(2D), 6D);
    rig.draw();

    EntityDamageByEntityEvent cooling = rig.melee(rig.zombie(2D), 6D);

    assertThat(cooling.isCancelled()).isTrue();
    assertThat(rig.shieldWear()).isEqualTo(6);
  }

  @Test
  void eachBlockedHitLoadsAChargeUpToTheCapAndTheThrowSpendsThem() {
    learn(1);
    rig.draw();
    FakeLiving zombie = rig.zombie(2D);
    for (int i = 0; i < 3; i++) {
      rig.melee(zombie, 2D);
    }
    FakeLiving target = rig.zombie(4D);

    EntityDamageByEntityEvent loaded = rig.sea.tridentHit(rig.sea.throwTrident(), target, THROW);
    EntityDamageByEntityEvent plain = rig.sea.tridentHit(rig.sea.throwTrident(), target, THROW);

    assertThat(loaded.damage()).isCloseTo(plain.damage() * (1D + 0.4D * 2), within(1.0E-9D));
    assertThat(rig.strikes()).isEqualTo(1);
  }

  @Test
  void aHigherLevelHoldsMoreChargesWorthMore() {
    learn(2);
    rig.draw();
    FakeLiving zombie = rig.zombie(2D);
    for (int i = 0; i < 3; i++) {
      rig.melee(zombie, 2D);
    }

    EntityDamageByEntityEvent loaded = rig.sea.tridentHit(rig.sea.throwTrident(), rig.zombie(4D), THROW);
    EntityDamageByEntityEvent plain = rig.sea.tridentHit(rig.sea.throwTrident(), rig.zombie(4D), THROW);

    assertThat(loaded.damage()).isCloseTo(plain.damage() * (1D + 0.5D * 3), within(1.0E-9D));
  }

  @Test
  void theTopLevelFullThrowKnocksAMobDown() {
    learn(3);
    rig.draw();
    FakeLiving zombie = rig.zombie(2D);
    for (int i = 0; i < 3; i++) {
      rig.melee(zombie, 2D);
    }
    FakeLiving target = rig.zombie(4D);

    rig.sea.tridentHit(rig.sea.throwTrident(), target, THROW);

    EffectInstance slow = target.effect(Id.minecraft("slowness"));
    assertThat(slow).isNotNull();
    assertThat(slow.amplifier()).isEqualTo(2);
  }

  @Test
  void anAxeHitDuringTheDrawDisablesTheShieldForFiveSeconds() {
    learn(1);
    rig.draw();
    FakeLiving vindicator = rig.zombie(2D);
    vindicator.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_axe", 250));

    rig.melee(vindicator, 6D);

    assertThat(rig.player.cooldownTicks(BlockingShields.SHIELD)).isEqualTo(100);
    assertThat(rig.player.isHandRaised()).isFalse();
    assertThat(rig.melee(rig.zombie(2D), 6D).isCancelled()).isFalse();
  }

  @Test
  void hitsFromFarmedMobsAreBlockedButLoadNoCharge() {
    learn(3);
    rig.draw();
    FakeLiving farmed = rig.farmed(2D);

    EntityDamageByEntityEvent blocked = rig.melee(farmed, 2D);
    rig.melee(farmed, 2D);
    EntityDamageByEntityEvent thrown = rig.sea.tridentHit(rig.sea.throwTrident(), rig.zombie(4D), THROW);
    EntityDamageByEntityEvent plain = rig.sea.tridentHit(rig.sea.throwTrident(), rig.zombie(4D), THROW);

    assertThat(blocked.isCancelled()).isTrue();
    assertThat(thrown.damage()).isEqualTo(plain.damage());
    assertThat(rig.strikes()).isZero();
  }

  @Test
  void aShieldOnItsLastPointDoesNotGuard() {
    learn(1);
    FakeItem shield = FakeItem.tool("shield", 336);
    shield.setDamage(335);
    rig.player.inventory().setOffHand(shield);
    rig.draw();

    assertThat(rig.melee(rig.zombie(2D), 6D).isCancelled()).isFalse();
  }

  private void learn(int level) {
    rig.sea.ability(AbilitySlot.FIRST, level, TridentGuard.class);
    rig.arm();
  }
}
