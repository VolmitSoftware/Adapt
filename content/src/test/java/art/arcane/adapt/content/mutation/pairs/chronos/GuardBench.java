package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;

import java.util.Objects;

/** Bench steps the Hourglass Guard and Borrowed Time ability tests share. */
final class GuardBench {
  private static final long PAYBACK_FROZEN_MILLIS = 3_600_000L;

  private GuardBench() {
  }

  /** Learns Second Chance, the upgrade that carries the hourglass save once Chronos is mutated. */
  static SecondChance learnGuard(SignatureBench bench) {
    return bench.upgrade("chronos", SecondChance.class, 1);
  }

  static ChronosBorrowedTime learnBorrowedTime(SignatureBench bench) {
    ChronosBorrowedTime borrowed = Objects.requireNonNull(
        PairAbility.owned(ChronosBorrowedTime.ID, ChronosBorrowedTime.class));
    bench.profile.getData().getSkillLine("chronos").setAdaptation(borrowed, 3);
    // Its payback pulse runs on the wall clock; a slow run must not repay debt between a test's steps.
    borrowed.setInterval(PAYBACK_FROZEN_MILLIS);
    return borrowed;
  }

  /** A hit from {@code attacker} far beyond the player's health. */
  static EntityDamageByEntityEvent lethalHit(SignatureBench bench, FakeLiving attacker) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 500D, false, FinalDamage.IDENTITY));
  }

  /** Takes a plain hit so Borrowed Time holds part of it as debt; returns the debt. */
  static double borrow(SignatureBench bench, double damage) {
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.MAGIC, Id.minecraft("magic"), damage,
        FinalDamage.IDENTITY));
    return GuardKit.owed(bench.player);
  }
}
