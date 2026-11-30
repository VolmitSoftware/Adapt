package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Agility, first ability: Startle Leap throws you clear of a hit mid sprint. */
class StartleLeapTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "agility", SkillAgility.class);
    hunter.mutateOnly();
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aSprintingHitThrowsYouAwayAndStretchesTheRegeneration() {
    int plain = regeneration(false);
    hunter.relearn(AbilitySlot.FIRST, 1);

    int stretched = regeneration(true);

    assertThat(hunter.bench.player.velocity().z()).isLessThan(-0.5D);
    assertThat(stretched).isEqualTo((int) Math.round(plain * 1.25D));
  }

  @Test
  void theTopLevelStretchesItThreeQuarters() {
    int plain = regeneration(false);
    hunter.relearn(AbilitySlot.FIRST, 3);

    assertThat(regeneration(true)).isEqualTo((int) Math.round(plain * 1.75D));
  }

  @Test
  void aWalkingHitThrowsNothing() {
    hunter.relearn(AbilitySlot.FIRST, 3);
    hunter.bench.player.setSprinting(false);

    hunter.struckBy(hunter.zombie(0.5D, 2.5D), 2D);

    assertThat(hunter.bench.player.velocity().lengthSquared()).isZero();
  }

  private int regeneration(boolean sprinting) {
    hunter.bench.player.removeEffect(HunterKit.REGENERATION);
    hunter.bench.player.removeEffect(Id.minecraft("hunger"));
    hunter.bench.player.setSprinting(sprinting);
    hunter.struckBy(hunter.zombie(0.5D, 2.5D), 2D);
    return hunter.bench.player.effect(HunterKit.REGENERATION).durationTicks();
  }
}
