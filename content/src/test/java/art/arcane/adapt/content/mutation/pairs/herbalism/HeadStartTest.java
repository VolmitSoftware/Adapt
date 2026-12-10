package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Chronos, first ability: Head Start replants crops a few stages grown. */
class HeadStartTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    FakeBreakWaves.uninstall();
    bench.close();
  }

  @Test
  void aReplantedCropComesBackOneStageUpAtTheFirstLevel() {
    bench.ability("herbalism", "chronos", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("herbalism", "chronos", AbilitySlot.FIRST, HeadStart.class)).isNotNull();
    HerbalismG2Tests.learnReplant(bench);
    BlockRef crop = HerbalismG2Tests.crop(bench, 2, 0, 7);

    HerbalismG2Tests.click(bench, crop);
    bench.advance(10);

    assertThat(crop.state().age()).isEqualTo(1);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aCropReplantedByASweepWaveComesBackGrown() {
    FakeBreakWaves.install();
    bench.ability("herbalism", "chronos", AbilitySlot.FIRST, 3);
    HerbalismG2Tests.learnReplant(bench);
    BlockRef crop = HerbalismG2Tests.crop(bench, 2, 0, 7);

    HerbalismG2Tests.click(bench, crop);
    bench.advance(20);

    assertThat(crop.state().age()).isEqualTo(3);
  }

  @Test
  void theTopLevelReplantsThreeStagesUp() {
    bench.ability("herbalism", "chronos", AbilitySlot.FIRST, 3);
    HerbalismG2Tests.learnReplant(bench);
    BlockRef crop = HerbalismG2Tests.crop(bench, 2, 0, 7);

    HerbalismG2Tests.click(bench, crop);
    bench.advance(10);

    assertThat(crop.state().age()).isEqualTo(3);
  }

  @Test
  void withoutHarvestAndReplantNothingGrows() {
    bench.ability("herbalism", "chronos", AbilitySlot.FIRST, 3);
    BlockRef crop = HerbalismG2Tests.crop(bench, 2, 0, 3);
    HerbalismG2Tests.learnReplant(bench);

    HerbalismG2Tests.click(bench, crop);
    bench.advance(10);

    assertThat(crop.state().age()).isEqualTo(3);
  }
}
