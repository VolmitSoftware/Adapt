package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The pack leader's regeneration heals at the potion's own rate however often it is refreshed. */
class TamePackBuffTest {
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final int DURATION = 80;

  @TempDir
  Path data;

  private TestAdapt adapt;
  private Adaptation<?> aura;
  private FakeLiving wolf;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of(SkillTaming.class));
    aura = AdaptCore.current().getAdaptServer().getSkillRegistry().getSkill("taming").getAdaptations().getFirst();
    wolf = platform.world().add(new FakeLiving(Id.minecraft("wolf"), new Loc(platform.world(), 0.5D, 61D, 0.5D)));
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @ParameterizedTest
  @CsvSource({"0, 20, 50", "0, 10, 50", "0, 7, 50", "1, 20, 25", "2, 20, 12", "3, 20, 6", "6, 20, 1"})
  void aPetRefreshedEverySecondHealsAsOftenAsTheSameEffectLeftToRun(int amplifier, int refreshTicks, int healEvery) {
    int ticks = healEvery * 24;

    int healed = 0;
    for (int tick = 0; tick < ticks; tick++) {
      if (tick % refreshTicks == 0) {
        TamePackBuff.apply(aura, wolf, amplifier, DURATION, false, true);
      }
      healed += VanillaRegeneration.tick(wolf) ? 1 : 0;
    }

    assertThat(healed).isBetween(23, 25);
  }

  @Test
  void theBuffRunsOutSoonAfterTheAuraStopsRefreshingIt() {
    for (int tick = 0; tick < 200; tick++) {
      if (tick % 20 == 0) {
        TamePackBuff.apply(aura, wolf, 0, DURATION, false, true);
      }
      VanillaRegeneration.tick(wolf);
    }

    assertThat(wolf.effect(REGENERATION).durationTicks()).isBetween(DURATION - 20, DURATION + 50);
  }
}
