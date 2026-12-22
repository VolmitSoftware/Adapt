package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

/** A brewing bench with the hook trackers emptied before and after each test. */
abstract class BrewHooksBase {
  @TempDir
  Path data;

  SignatureBench bench;

  @BeforeEach
  void startBench() {
    bench = new SignatureBench(data, List.of(SkillBrewing.class));
    BrewHookKit.registries(bench.platform);
    clearTrackers();
  }

  @AfterEach
  void stopBench() {
    clearTrackers();
    bench.close();
  }

  private static void clearTrackers() {
    BrewHits.clear();
    BrewThrows.clear();
    PotionRecord.clear();
    EffectOwners.clear();
    EffectCredit.clear();
  }
}
