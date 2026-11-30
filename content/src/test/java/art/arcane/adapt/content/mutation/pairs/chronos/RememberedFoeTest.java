package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.chronos.ChronosDejaVu;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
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

/** Chronos leading Discovery, first ability: Remembered Foe dulls the first hit of studied species. */
class RememberedFoeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aStudiedSpeciesFirstHitIsDulledHarderThanDejaVu() {
    bench.ability("chronos", "discovery", AbilitySlot.FIRST, 1);
    ChronosDejaVu dejaVu = WatchBench.learnDejaVu(bench);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    study(zombie, 3);

    double cut = dejaVu.getReductionFraction(1) * 1.2D;

    double deferred = GuardKit.borrowedTime().deferShare(bench.player);
    assertThat(hit(zombie).damage()).isCloseTo(10D * (1D - cut) * (1D - deferred), within(1.0E-6D));
  }

  @Test
  void anUnstudiedSpeciesHitsWhole() {
    bench.ability("chronos", "discovery", AbilitySlot.FIRST, 3);
    WatchBench.learnDejaVu(bench);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);

    double deferred = GuardKit.borrowedTime().deferShare(bench.player);
    assertThat(hit(zombie).damage()).isCloseTo(10D * (1D - deferred), within(1.0E-6D));
  }

  private void study(FakeLiving species, int kills) {
    PlayerProfile profile = AdaptApi.players().find(bench.player).orElseThrow();
    for (int kill = 0; kill < kills; kill++) {
      SpeciesNotes.record(profile, species.type(), 0.15D, 10D);
    }
  }

  private EntityDamageByEntityEvent hit(FakeLiving attacker) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));
  }
}
