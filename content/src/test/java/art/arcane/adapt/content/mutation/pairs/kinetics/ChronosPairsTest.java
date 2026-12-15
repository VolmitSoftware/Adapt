package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.adaptation.chronos.ChronosTemporalEcho;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Chronos: Pinned in Time, Braced Debt and Recoiled Charge. */
class ChronosPairsTest {
  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "chronos", SkillChronos.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void pinnedInTimeHoldsDamageUntilTheThaw() {
    k.learn(AbilitySlot.FIRST, 1, PinnedInTime.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    // The mutation fixture grants every base adaptation. Isolate the pin from the delayed spear strike.
    var echo = k.bench.registry.getAdaptation(ChronosTemporalEcho.ID);
    assertThat(PlayerPreferences.set(echo, k.bench.profile, ChronosTemporalEcho.MELEE, CommonPreferences.Toggle.OFF)).isTrue();
    k.holdSpear();
    FakeLiving zombie = k.zombie(0.5D, 4.5D);

    k.bench.kit.hit(k.bench.player, zombie, 4D, false);
    EntityDamageEvent held = k.bench.adapt.post(new EntityDamageEvent(zombie, DamageCause.MAGIC, Id.minecraft("magic"), 5D,
        FinalDamage.IDENTITY));
    boolean frozen = !zombie.hasAi();
    k.bench.advance(9);
    assertThat(zombie.damageTaken()).isZero();
    k.bench.advance(3);

    assertThat(frozen).isTrue();
    assertThat(held.isCancelled()).isTrue();
    assertThat(zombie.damageTaken()).isCloseTo(5D, within(1.0E-9D));
    assertThat(zombie.hasAi()).isTrue();
  }

  @Test
  void aPinOverAnotherFreezeLeavesTheMobAwakeOnceBothEnd() {
    k.learn(AbilitySlot.FIRST, 1, PinnedInTime.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    FakeLiving zombie = k.zombie(0.5D, 4.5D);
    TemporalFreezeRegistry.Lease field = TemporalFreezeRegistry.acquire(zombie);
    zombie.setAi(false);

    k.bench.kit.hit(k.bench.player, zombie, 4D, false);
    TemporalFreezeRegistry.release(zombie, field, null);
    k.bench.advance(12);

    assertThat(zombie.hasAi()).isTrue();
  }

  @Test
  void aFreezeThatOutlastsThePinRestoresTheMobsOwnAi() {
    k.learn(AbilitySlot.FIRST, 1, PinnedInTime.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    FakeLiving zombie = k.zombie(0.5D, 4.5D);

    k.bench.kit.hit(k.bench.player, zombie, 4D, false);
    TemporalFreezeRegistry.Lease field = TemporalFreezeRegistry.acquire(zombie);
    zombie.setAi(false);
    k.bench.advance(12);
    boolean heldByField = !zombie.hasAi();
    TemporalFreezeRegistry.release(zombie, field, null);

    assertThat(heldByField).isTrue();
    assertThat(zombie.hasAi()).isTrue();
  }

  @Test
  void bracedDebtDefersMoreOfAHit() {
    k.learn(AbilitySlot.SECOND, 3, BracedDebt.class);
    double open = hit().damage();
    k.brace();

    double braced = hit().damage();

    assertThat(braced).isLessThan(open);
  }

  @Test
  void theBracedShareJoinsBorrowedTimesDebtAndOutlastsARelog() {
    k.learn(AbilitySlot.SECOND, 3, BracedDebt.class);
    k.brace();
    ChronosBorrowedTime borrowed = PairAbility.owned(ChronosBorrowedTime.ID, ChronosBorrowedTime.class);

    double deferred = 10D - hit().damage();
    k.bench.adapt.post(new PlayerQuitEvent(k.bench.player));
    k.bench.adapt.post(new PlayerJoinEvent(k.bench.player));

    assertThat(borrowed.debt.owed(k.bench.player.uuid())).isCloseTo(deferred, within(1.0E-6D));
  }

  @Test
  void recoiledChargeTakesYouBackToTheStartOfTheCharge() {
    k.learn(AbilitySlot.THIRD, 1, RecoiledCharge.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(0.05D, 0D, 0D)));
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(0.3D, 0D, 0D)));
    k.bench.kit.hit(k.bench.player, k.zombie(0.5D, 2.5D), 4D, false);

    PlayerInteractEvent click = k.bench.adapt.post(new PlayerInteractEvent(k.bench.player,
        InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, FakeItem.of("clock"), null, null, null, UseResult.DENY,
        UseResult.DEFAULT));

    assertThat(k.bench.player.location().x()).isCloseTo(0.55D, within(1.0E-9D));
    assertThat(click.useItem()).isEqualTo(UseResult.DENY);
  }

  @Test
  void recoiledChargeLeavesAClockClickAloneWithoutACharge() {
    k.learn(AbilitySlot.THIRD, 1, RecoiledCharge.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);

    PlayerInteractEvent click = k.bench.adapt.post(new PlayerInteractEvent(k.bench.player,
        InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, FakeItem.of("clock"), null, null, null, UseResult.DENY,
        UseResult.DEFAULT));

    assertThat(click.useItem()).isEqualTo(UseResult.DEFAULT);
  }

  private EntityDamageEvent hit() {
    return k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        10D, FinalDamage.IDENTITY));
  }
}
