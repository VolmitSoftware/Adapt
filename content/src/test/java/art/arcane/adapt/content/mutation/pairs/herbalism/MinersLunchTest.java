package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Pickaxe, third ability: Miner's Lunch gives Haste for glow berries eaten underground. */
class MinersLunchTest {
  private static final Id HASTE = Id.minecraft("haste");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void glowBerriesBelowSeaLevelGiveHasteOne() {
    learn(1);

    HerbalismG3Tests.eat(bench, "glow_berries", 2);

    assertThat(bench.player.effect(HASTE).amplifier()).isZero();
    assertThat(bench.player.effect(HASTE).durationTicks()).isEqualTo(300);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelGivesHasteTwoForLonger() {
    learn(3);

    HerbalismG3Tests.eat(bench, "glow_berries", 2);

    assertThat(bench.player.effect(HASTE).amplifier()).isEqualTo(1);
    assertThat(bench.player.effect(HASTE).durationTicks()).isEqualTo(600);
  }

  @Test
  void aboveSeaLevelOrOtherFoodGivesNothing() {
    learn(3);
    HerbalismG3Tests.eat(bench, "bread", 2);
    bench.player.moveTo(new Loc(bench.world, 0.5D, 80D, 0.5D));
    HerbalismG3Tests.eat(bench, "glow_berries", 2);

    assertThat(bench.player.hasEffect(HASTE)).isFalse();
  }

  private void learn(int level) {
    bench.ability("herbalism", "pickaxe", AbilitySlot.THIRD, level);
    assertThat(bench.handler("herbalism", "pickaxe", AbilitySlot.THIRD, MinersLunch.class)).isNotNull();
    bench.upgrade("herbalism", IronStomach.class, 1);
  }
}
