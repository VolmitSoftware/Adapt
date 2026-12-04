package art.arcane.adapt.content.adaptation.kinetics.upgraded;

import art.arcane.adapt.content.adaptation.kinetics.KineticsMassShift;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Comet's sneak-swap picks the next form the way the player set Mass Shift to choose it. */
class CometFormSelectionTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Comet comet;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillKinetics.class, SkillAgility.class));
    bench.kit.mutate("kinetics", "agility");
    comet = bench.upgrade("kinetics", Comet.class, 1);
    bench.player.holding(FakeItem.tool("mace", 500));
    bench.player.setOnGround(true);
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void lookingLevelKeepsTheNormalFormUnderLookSelection() {
    swap();

    assertThat(comet.form(bench.player)).isEqualTo(KineticsMassShift.FORM_NORMAL);
  }

  @Test
  void cycleSelectionStepsToTitanWhateverTheLook() {
    bench.profile.getData().getPreferences().set(KineticsMassShift.ID.toString(), "selection", "CYCLE");

    swap();

    assertThat(comet.form(bench.player)).isEqualTo(KineticsMassShift.FORM_TITAN);
  }

  @Test
  void aShiftDuringTheCooldownSaysWhenItIsReady() {
    bench.profile.getData().getPreferences().set(KineticsMassShift.ID.toString(), "selection", "CYCLE");

    swap();
    swap();

    assertThat(comet.form(bench.player)).isEqualTo(KineticsMassShift.FORM_TITAN);
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Ready in"));
  }

  @Test
  void theCycleRunsNormalTitanPocketAndBack() {
    assertThat(KineticsMassShift.nextForm(KineticsMassShift.Selection.CYCLE, KineticsMassShift.FORM_NORMAL, 0F))
        .isEqualTo(KineticsMassShift.FORM_TITAN);
    assertThat(KineticsMassShift.nextForm(KineticsMassShift.Selection.CYCLE, KineticsMassShift.FORM_TITAN, 0F))
        .isEqualTo(KineticsMassShift.FORM_POCKET);
    assertThat(KineticsMassShift.nextForm(KineticsMassShift.Selection.CYCLE, KineticsMassShift.FORM_POCKET, 0F))
        .isEqualTo(KineticsMassShift.FORM_NORMAL);
    assertThat(KineticsMassShift.nextForm(KineticsMassShift.Selection.LOOK, KineticsMassShift.FORM_NORMAL, -45F))
        .isEqualTo(KineticsMassShift.FORM_TITAN);
  }

  private void swap() {
    bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        bench.player.inventory().offHand()));
  }
}
