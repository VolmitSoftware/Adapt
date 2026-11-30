package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.player.PlayerApi;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Trag'oul, second ability: Learned Bleeding siphons more from known species. */
class LearnedBleedingTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private DiscoveryMob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillTragOul.class));
    zombie = DiscoveryMob.zombie(bench, 1.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theExtraSiphonIsAShareOfCrimsonTidesOwn() {
    LearnedBleeding bleeding = learn(1);
    double tide = ((CrimsonTide) bench.registry.getAdaptation(CrimsonTide.ID)).getHealPercent(1);

    assertThat(bleeding.extraHealPercent(1)).isEqualTo(tide * 0.15D);
  }

  @Test
  void theTopLevelAddsMore() {
    LearnedBleeding bleeding = learn(3);

    assertThat(bleeding.bonus(3)).isGreaterThan(bleeding.bonus(1));
  }

  @Test
  void withoutCrimsonTideNothingIsSiphoned() {
    bench.ability("discovery", "tragoul", AbilitySlot.SECOND, 3);
    SpeciesNotes.record(PlayerApi.profile(bench.profile), zombie.type(), 1D, 10D);

    assertThat(healedByHit()).isZero();
  }

  private LearnedBleeding learn(int level) {
    bench.ability("discovery", "tragoul", AbilitySlot.SECOND, level);
    bench.upgrade("tragoul", CrimsonTide.class, 1);
    return bench.handler("discovery", "tragoul", AbilitySlot.SECOND, LearnedBleeding.class);
  }

  private double healedByHit() {
    bench.player.setHealth(4D);
    bench.kit.hit(bench.player, zombie, 6D, false);
    bench.advance(2);
    return bench.player.health() - 4D;
  }
}
