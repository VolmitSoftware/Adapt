package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVeinminer;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillPickaxes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Motherlode fires on the trigger the player chose, carried over from Veinminer until they set one on Motherlode. */
class MotherlodeTriggerTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillArchitect.class));
    bench.kit.mutate("pickaxe", "architect");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Motherlode.class, 1);
    bench.world.set(0, 58, 2, "iron_ore").set(1, 58, 2, "iron_ore").set(2, 58, 2, "iron_ore");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void byDefaultOnlyASneakingBreakTakesTheVein() {
    bench.player.setSneaking(false);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 58, 2));

    assertThat(bench.world.blockAt(1, 58, 2).isAir()).isFalse();
  }

  @Test
  void aVeinminerTriggerOfAlwaysCarriesOverToMotherlode() {
    bench.profile.getData().getPreferences().set(PickaxeVeinminer.ID.toString(), "trigger", "ALWAYS");
    bench.player.setSneaking(false);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 58, 2));

    assertThat(bench.world.blockAt(1, 58, 2).isAir()).isTrue();
    assertThat(bench.world.blockAt(2, 58, 2).isAir()).isTrue();
  }

  @Test
  void aVeinminerTriggerOfNotSneakingLeavesASneakingBreakAlone() {
    bench.profile.getData().getPreferences().set(PickaxeVeinminer.ID.toString(), "trigger", "NOT_SNEAKING");
    bench.player.setSneaking(true);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 58, 2));

    assertThat(bench.world.blockAt(1, 58, 2).isAir()).isFalse();
  }

  @Test
  void aTriggerSetOnMotherlodeWinsOverVeinminers() {
    bench.profile.getData().getPreferences().set(PickaxeVeinminer.ID.toString(), "trigger", "ALWAYS");
    bench.profile.getData().getPreferences().set(Motherlode.ID.toString(), "trigger", "SNEAK");
    bench.player.setSneaking(false);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 58, 2));

    assertThat(bench.world.blockAt(1, 58, 2).isAir()).isFalse();
  }
}
