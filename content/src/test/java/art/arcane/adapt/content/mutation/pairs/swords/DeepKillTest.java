package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Pickaxe, second ability: Deep Kill hardens you with Stone Skin stacks on kills below sea level. */
class DeepKillTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillPickaxes.class));
    Kills.sword(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id RESISTANCE = Id.minecraft("resistance");

  @Test
  void killsBelowSeaLevelBuildResistance() {
    learn(3);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));
    Kills.kill(bench, Kills.zombie(bench, 2.5D, 1.5D));

    assertThat(bench.player.hasEffect(RESISTANCE)).isTrue();
  }

  @Test
  void theFirstLevelAddsOneStackAKill() {
    learn(1);

    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));

    assertThat(bench.player.heardSounds()).isNotEmpty();
    assertThat(bench.player.hasEffect(RESISTANCE)).isFalse();
  }

  @Test
  void killsAboveSeaLevelBuildNothing() {
    learn(3);

    for (int i = 0; i < 3; i++) {
      Kills.kill(bench, MutationKit.zombie(bench.world, 2.5D, 80D, 0.5D + i));
    }

    assertThat(bench.player.hasEffect(RESISTANCE)).isFalse();
  }

  private void learn(int level) {
    bench.ability("swords", "pickaxe", AbilitySlot.SECOND, level);
    assertThat(bench.handler("swords", "pickaxe", AbilitySlot.SECOND, DeepKill.class)).isNotNull();
    bench.upgrade("pickaxe", EternalPick.class, 3);
  }
}
