package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillTaming;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Taming, first ability: Ore Hound sends your wolf to the next ore. */
class OreHoundTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PickaxeDisplays displays;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillTaming.class));
    bench.kit.mutate("pickaxe", "taming");
    PickaxeKit.pickaxe(bench);
    displays = PickaxeDisplays.install();
    bench.world.set(2, 60, 2, "iron_ore").set(6, 60, 2, "iron_ore");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theWolfIsSentToTheNextOreAndTheOreGlows() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.FIRST, 1);
    PickaxeMob wolf = PickaxeMob.pet(bench.platform, bench.player, 3.5D, 0.5D);
    String channel = bench.handler("pickaxe", "taming", AbilitySlot.FIRST, OreHound.class).getId().toString();

    bench.breakBlock(bench.world.blockAt(2, 60, 2));
    bench.adapt.awaitTicks(() -> wolf.pathedTo() != null, 5_000L);

    assertThat(wolf.pathedTo().blockX()).isEqualTo(6);
    assertThat(displays.keys(channel)).contains("ore-6:60:2");
  }

  @Test
  void withoutAWolfNothingGlows() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.FIRST, 3);
    String channel = bench.handler("pickaxe", "taming", AbilitySlot.FIRST, OreHound.class).getId().toString();

    bench.breakBlock(bench.world.blockAt(2, 60, 2));
    bench.advance(40);

    assertThat(displays.keys(channel)).isEmpty();
  }
}
