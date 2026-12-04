package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLastRites;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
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

/** Chronos leading Tragoul, third ability: Remembered Death dulls the damage Last Rites saved you from. */
class RememberedDeathTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void afterLastRitesTheSameKindOfHitHurtsLess() {
    bench.ability("chronos", "tragoul", AbilitySlot.THIRD, 1);
    bench.upgrade("tragoul", Deathless.class, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    hit(zombie, 500D);
    double deferred = GuardKit.borrowedTime().deferShare(bench.player);
    double familiar = WatchBench.learnDejaVu(bench).getReductionFraction(1);

    assertThat(hit(zombie, 10D).damage()).isCloseTo(10D * 0.6D * (1D - familiar) * (1D - deferred), within(1.0E-6D));
  }

  @Test
  void withoutASaveHitsStayWhole() {
    bench.ability("chronos", "tragoul", AbilitySlot.THIRD, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);

    double deferred = GuardKit.borrowedTime().deferShare(bench.player);

    assertThat(hit(zombie, 10D).damage()).isCloseTo(10D * (1D - deferred), within(1.0E-6D));
  }

  @Test
  void itNamesLastRitesAsWhatItNeeds() {
    bench.ability("chronos", "tragoul", AbilitySlot.THIRD, 1);

    assertThat(bench.handler("chronos", "tragoul", AbilitySlot.THIRD, RememberedDeath.class).getRequired())
        .contains(TragoulLastRites.ID);
  }

  private EntityDamageByEntityEvent hit(FakeLiving attacker, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
