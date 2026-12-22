package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.content.skill.SkillTragOul;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Taming, first ability: Shared Siphon sends healing you cannot use to your most hurt pet. */
class SharedSiphonTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private OverflowHealMob wolf;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillTaming.class));
    wolf = OverflowHealMob.pet(bench.platform, bench.player, 3D, 3D);
    wolf.setHealth(10D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void willOfPainsSpareDrainHealsHalfAsMuchIntoThePetAtTheFirstLevel() {
    bench.ability("tragoul", "taming", AbilitySlot.FIRST, 1);
    double drain = OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3).getDrainDamage(3);
    assertThat(bench.handler("tragoul", "taming", AbilitySlot.FIRST, SharedSiphon.class)).isNotNull();

    OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 0.5D);

    assertThat(wolf.health()).isCloseTo(10D + ((drain - 0.5D) * 0.5D), within(1.0E-9D));
  }

  @Test
  void soulSiphonHealingAtFullHealthGoesWholeToThePetAtTheTopLevel() {
    bench.ability("tragoul", "taming", AbilitySlot.FIRST, 3);
    CrimsonTide siphon = OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);

    bench.kit.hit(bench.player, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 4D, false);

    double heal = Math.min(4D * siphon.getHealPercent(3), siphon.getHealCapPerSecond(3));
    assertThat(wolf.health()).isCloseTo(10D + heal, within(1.0E-9D));
  }

  @Test
  void aHurtPlayerKeepsTheHealing() {
    bench.ability("tragoul", "taming", AbilitySlot.FIRST, 3);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    bench.player.setHealth(10D);

    bench.kit.hit(bench.player, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 4D, false);

    assertThat(wolf.health()).isEqualTo(10D);
  }

  @Test
  void aPlayerWhoHasNotLearnedItSharesNothing() {
    bench.kit.mutate("tragoul", "taming");
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);

    bench.kit.hit(bench.player, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 4D, false);

    assertThat(wolf.health()).isEqualTo(10D);
  }

  @Test
  void theSiphonThreadNamesThePetsSpecies() {
    bench.ability("tragoul", "taming", AbilitySlot.FIRST, 1);
    OverflowHealBench.learn(bench, "tragoul", CrimsonTide.class, 3);
    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), 0.5D);

      assertThat(spy.named("siphon_link")).isNotEmpty();
      assertThat(spy.named("siphon_link").get(0).args().id("species", null)).isEqualTo(wolf.type());
    }
  }
}
