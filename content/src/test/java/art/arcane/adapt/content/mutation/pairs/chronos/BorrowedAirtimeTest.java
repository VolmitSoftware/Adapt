package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Agility, first ability: Borrowed Airtime rearms Air Dash on a drift pulse. */
class BorrowedAirtimeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDriftPulseRearmsOneSpentChargePerAirtime() {
    bench.ability("chronos", "agility", AbilitySlot.FIRST, 1);
    WatchBench.drift(bench);
    AgilityAirDash dash = Objects.requireNonNull(PairAbility.owned(AgilityAirDash.ID, AgilityAirDash.class));
    dash.chargesUsed.put(bench.player.uuid(), 2);

    pulse();
    pulse();

    assertThat(dash.chargesUsed.get(bench.player.uuid())).isEqualTo(1);
  }

  @Test
  void theTopLevelRearmsTwo() {
    bench.ability("chronos", "agility", AbilitySlot.FIRST, 3);
    WatchBench.drift(bench);
    AgilityAirDash dash = Objects.requireNonNull(PairAbility.owned(AgilityAirDash.ID, AgilityAirDash.class));
    dash.chargesUsed.put(bench.player.uuid(), 2);

    pulse();
    pulse();
    pulse();

    assertThat(dash.chargesUsed.get(bench.player.uuid())).isZero();
  }

  @Test
  void slowFallingFromAPotionRearmsNothing() {
    bench.ability("chronos", "agility", AbilitySlot.FIRST, 3);
    WatchBench.drift(bench);
    AgilityAirDash dash = Objects.requireNonNull(PairAbility.owned(AgilityAirDash.ID, AgilityAirDash.class));
    dash.chargesUsed.put(bench.player.uuid(), 2);
    EffectInstance potion = EffectInstance.of(Id.minecraft("slow_falling"), 1800, 0);

    bench.adapt.post(new EntityPotionEffectEvent(bench.player, potion.type(), null, potion,
        EntityPotionEffectEvent.Action.CHANGED, EntityPotionEffectEvent.Cause.POTION_DRINK));

    assertThat(dash.chargesUsed.get(bench.player.uuid())).isEqualTo(2);
  }

  @Test
  void aSkyrunnerDashDuringTheSlowGoesFarther() {
    bench.ability("chronos", "agility", AbilitySlot.FIRST, 1);
    bench.upgrade("agility", Skyrunner.class, 1);
    takeOff();
    leftClickAir();
    double plain = bench.player.velocity().z();
    land();
    takeOff();
    WatchBench.drift(bench);

    leftClickAir();

    assertThat(plain).isPositive();
    assertThat(bench.player.velocity().z()).isCloseTo(plain * 1.25D, within(1.0E-6D));
  }

  private void takeOff() {
    bench.player.setOnGround(true);
    move();
    bench.player.setOnGround(false);
    move();
  }

  private void land() {
    bench.player.setVelocity(Vec3.ZERO);
    bench.player.setOnGround(true);
    move();
  }

  private void move() {
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
  }

  private void leftClickAir() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  /** A Pocket Watch pulse: hidden, ambient slow falling. */
  private void pulse() {
    EffectInstance slow = EffectInstance.of(Id.minecraft("slow_falling"), 15, 0).withAmbient(true).withParticles(false)
        .withIcon(false);
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, slow.type(), null, slow,
        EntityPotionEffectEvent.Action.CHANGED, EntityPotionEffectEvent.Cause.PLUGIN));
  }
}
