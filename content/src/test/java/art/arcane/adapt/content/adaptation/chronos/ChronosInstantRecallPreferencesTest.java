package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.input.FakeBindings;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChronosInstantRecallPreferencesTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @AfterEach
  void stop() {
    if (bench != null) {
      bench.close();
    }
    FakeBindings.uninstall();
  }

  @Test
  void moddedShowsOnlyEnabledAndClockSounds() {
    FakeBindings.install();
    bench = new SignatureBench(data, List.of(SkillChronos.class));
    List<PlayerPreference<?>> shown = registered().getPlayerPreferences();

    assertThat(shown).containsExactly(CommonPreferences.ENABLED, ChronosInstantRecall.CLOCK_SOUNDS);
  }

  @Test
  void bukkitShowsOnlyTheTriggersTheServerAllows() {
    bench = new SignatureBench(data, List.of(SkillChronos.class));
    List<PlayerPreference<?>> shown = registered().getPlayerPreferences();

    assertThat(shown).containsExactly(CommonPreferences.ENABLED, ChronosInstantRecall.CLOCK_CLICK,
        ChronosInstantRecall.LEFT, ChronosInstantRecall.RIGHT, ChronosInstantRecall.AIR, ChronosInstantRecall.BLOCK,
        ChronosInstantRecall.CLOCK_SOUNDS);
  }

  @Test
  void aTriggerTheServerEnablesShowsItsChoices() {
    bench = new SignatureBench(data, List.of(SkillChronos.class));
    ChronosInstantRecall recall = registered();
    recall.getConfig().enableSingleSneakTrigger = true;
    recall.getConfig().enableDoubleJumpTrigger = true;

    assertThat(recall.getPlayerPreferences()).contains(ChronosInstantRecall.SNEAK, ChronosInstantRecall.SNEAK_SPRINT,
        ChronosInstantRecall.SNEAK_CLOCK, ChronosInstantRecall.DOUBLE_JUMP, ChronosInstantRecall.JUMP_SPRINT,
        ChronosInstantRecall.JUMP_CLOCK).doesNotContain(ChronosInstantRecall.SPRINT_CLICK);
  }

  private ChronosInstantRecall registered() {
    return (ChronosInstantRecall) bench.registry.getAdaptation(ChronosInstantRecall.ID);
  }

  @Test
  void moddedReadsAHiddenChoiceAtItsDefault() {
    FakeBindings.install();
    bench = new SignatureBench(data, List.of(SkillChronos.class));

    assertThat(BindingRoute.inputOn(savedOff(), mock(PlayerRef.class), ChronosInstantRecall.SNEAK)).isTrue();
  }

  @Test
  void bukkitReadsTheSavedChoice() {
    bench = new SignatureBench(data, List.of(SkillChronos.class));

    assertThat(BindingRoute.inputOn(savedOff(), mock(PlayerRef.class), ChronosInstantRecall.SNEAK)).isFalse();
  }

  @SuppressWarnings("unchecked")
  private static Adaptation<?> savedOff() {
    Adaptation<?> owner = mock(Adaptation.class);
    when(owner.preference(org.mockito.ArgumentMatchers.any(PlayerRef.class),
        org.mockito.ArgumentMatchers.eq(ChronosInstantRecall.SNEAK))).thenReturn(CommonPreferences.Toggle.OFF);
    return owner;
  }
}
