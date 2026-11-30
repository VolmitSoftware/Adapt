package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillTragOul;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Trag'oul, second ability: Umbral Blood fills the Crimson Tide reservoir on crouched kills. */
class UmbralBloodTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aCrouchedKillStoresOneHeartOfBloodAtTheFirstLevel() {
    bench.ability("stealth", "tragoul", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "tragoul", AbilitySlot.SECOND, UmbralBlood.class)).isNotNull();
    CrimsonTide tide = bench.upgrade("tragoul", CrimsonTide.class, 3);
    bench.player.setSneaking(true);

    PairTests.kill(bench);

    assertThat(tide.blood(bench.player)).isEqualTo(2D);
  }

  @Test
  void theTopLevelStoresTwoHearts() {
    bench.ability("stealth", "tragoul", AbilitySlot.SECOND, 3);
    CrimsonTide tide = bench.upgrade("tragoul", CrimsonTide.class, 3);
    bench.player.setSneaking(true);

    PairTests.kill(bench);

    assertThat(tide.blood(bench.player)).isEqualTo(4D);
  }

  @Test
  void aStandingKillStoresNothing() {
    bench.ability("stealth", "tragoul", AbilitySlot.SECOND, 3);
    CrimsonTide tide = bench.upgrade("tragoul", CrimsonTide.class, 3);

    PairTests.kill(bench);

    assertThat(tide.blood(bench.player)).isZero();
  }
}
