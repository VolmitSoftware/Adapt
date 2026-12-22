package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Trag'oul, first ability: Blood Ledger pays saves with blood, then bones. */
class BloodLedgerTest {
  private static final Id BONE = Id.minecraft("bone");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillTragOul.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryXpResist.ID, 1);
    bench.player.setLevel(30);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void crimsonTideBloodPaysPartOfTheSave() {
    bench.ability("discovery", "tragoul", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("discovery", "tragoul", AbilitySlot.FIRST, BloodLedger.class)).isNotNull();
    CrimsonTide tide = bench.upgrade("tragoul", CrimsonTide.class, 3);
    double stored = tide.fill(bench.player, 8D);
    assertThat(stored).isPositive();

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.level()).isEqualTo(20 + (int) Math.floor(stored));
    assertThat(tide.blood(bench.player)).isLessThan(stored);
  }

  @Test
  void fromTheSecondLevelBonesPayTheRest() {
    bench.ability("discovery", "tragoul", AbilitySlot.FIRST, 2);
    bench.player.inventory().addItem(new FakeItem(BONE, 64));

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.level()).isEqualTo(30);
    assertThat(bench.count(BONE)).isEqualTo(64 - 20);
  }

  @Test
  void atTheFirstLevelBonesAreNotTaken() {
    bench.ability("discovery", "tragoul", AbilitySlot.FIRST, 1);
    bench.player.inventory().addItem(new FakeItem(BONE, 64));

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.level()).isEqualTo(20);
    assertThat(bench.count(BONE)).isEqualTo(64);
  }

  @Test
  void theLedgerNamesTheBloodAndBonesThatPaid() {
    bench.ability("discovery", "tragoul", AbilitySlot.FIRST, 2);
    bench.player.inventory().addItem(new FakeItem(BONE, 64));
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "blood_ledger");

    DiscoveryBench.nearlyFatal(bench);

    assertThat(cues).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.entity()).isSameAs(bench.player);
      assertThat(event.args().number("blood", -1D)).isZero();
      assertThat(event.args().integer("bones", 0)).isEqualTo(20);
    });
  }
}
