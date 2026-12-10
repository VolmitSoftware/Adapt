package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.item.ChalkWandItem.Point;
import java.util.List;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Excavation, third ability: Survey Chalk finds ore along a guide. */
class SurveyChalkTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "excavation", SkillExcavation.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void oreBesideTheGuideIsFound() {
    SurveyChalk survey = rig.learn(AbilitySlot.THIRD, 1, SurveyChalk.class);
    BlockRef ore = rig.block(1, 40, 1, "iron_ore");

    assertThat(survey.ores(rig.bench.world, List.of(new Point(0, 40, 0)), 1, 8)).containsExactly(ore);
  }

  @Test
  void widerLevelsSearchFartherFromTheLine() {
    SurveyChalk survey = rig.learn(AbilitySlot.THIRD, 1, SurveyChalk.class);
    rig.block(2, 40, 0, "iron_ore");
    List<Point> guide = List.of(new Point(0, 40, 0));

    assertThat(survey.ores(rig.bench.world, guide, 1, 8)).isEmpty();
    assertThat(survey.ores(rig.bench.world, guide, 2, 8)).hasSize(1);
  }

  @Test
  void aChalkWandClickThatChalkLineDeniedStillSurveysTheFinishedGuide() {
    rig.learn(AbilitySlot.THIRD, 3, SurveyChalk.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 3);
    rig.bench.player.holding(ChalkWandItem.create(Mode.LINE));
    rig.block(3, SignatureBench.Y, 1, "iron_ore");

    PlayerInteractEvent start = click(InteractAction.LEFT_CLICK_BLOCK, rig.block(0, SignatureBench.Y - 1, 0, "stone"));
    PlayerInteractEvent end = click(InteractAction.RIGHT_CLICK_BLOCK, rig.block(6, SignatureBench.Y - 1, 0, "stone"));
    rig.bench.advance(2);

    assertThat(start.isUseDenied() || end.isUseDenied()).isTrue();
    assertThat(rig.bench.player.heardSounds()).contains(Sounds.BLOCK_AMETHYST_BLOCK_RESONATE);
  }

  private PlayerInteractEvent click(InteractAction action, BlockRef block) {
    return rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, action, Hand.MAIN_HAND,
        rig.bench.player.inventory().mainHand(), block, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  @Test
  void itNamesChalkLineAsItsRequirement() {
    assertThat(rig.learn(AbilitySlot.THIRD, 1, SurveyChalk.class).getRequired()).containsExactly(ArchitectChalkLine.ID);
  }
}
