package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Brewing, first ability: Bottled Vein tops potion effects back up from vein ore. */
class BottledVeinTest {
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillBrewing.class));
    bench.kit.mutate("pickaxe", "brewing");
    PickaxeKit.pickaxe(bench);
    bench.world.set(3, 60, 3, "iron_ore").set(4, 60, 3, "iron_ore");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void eachVeinOreAddsTimeBackUpToTheFirstLength() {
    bench.kit.learn("pickaxe", "brewing", AbilitySlot.FIRST, 1);
    bench.player.addEffect(EffectInstance.of(SPEED, 400, 0));
    PickaxeKit.veinBreak(bench, bench.world.blockAt(3, 60, 3), 0);
    bench.player.addEffect(EffectInstance.of(SPEED, 100, 0));

    PickaxeKit.veinBreak(bench, bench.world.blockAt(4, 60, 3), 0);

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(120);
  }

  @Test
  void theTopLevelAddsThreeSecondsAndNeverPassesTheFirstLength() {
    bench.kit.learn("pickaxe", "brewing", AbilitySlot.FIRST, 3);
    bench.player.addEffect(EffectInstance.of(SPEED, 400, 0));
    PickaxeKit.veinBreak(bench, bench.world.blockAt(3, 60, 3), 0);
    bench.player.addEffect(EffectInstance.of(SPEED, 390, 0));

    PickaxeKit.veinBreak(bench, bench.world.blockAt(4, 60, 3), 0);

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(400);
  }

  @Test
  void aBreakOutsideAVeinAddsNothing() {
    bench.kit.learn("pickaxe", "brewing", AbilitySlot.FIRST, 3);
    bench.player.addEffect(EffectInstance.of(SPEED, 100, 0));

    bench.breakBlock(bench.world.blockAt(3, 60, 3));

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(100);
  }
}
