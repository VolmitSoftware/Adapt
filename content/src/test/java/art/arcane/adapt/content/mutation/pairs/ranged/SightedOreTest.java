package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Pickaxe, third ability: Sighted Ore outlines ore along the aim of a bow drawn underground. */
class SightedOreTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillPickaxes.class));
    new Archery(bench);
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D, 0F, 0F));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void drawingUndergroundFindsOreAlongTheAim() {
    bench.ability("ranged", "pickaxe", AbilitySlot.THIRD, 1);
    roof();
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 6), FakeBlockState.of("iron_ore"));

    draw();

    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void oreBeyondTheReachIsNotFound() {
    bench.ability("ranged", "pickaxe", AbilitySlot.THIRD, 1);
    roof();
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 12), FakeBlockState.of("iron_ore"));

    draw();

    assertThat(bench.player.heardSounds()).isEmpty();
  }

  @Test
  void underTheOpenSkyNothingIsOutlined() {
    bench.ability("ranged", "pickaxe", AbilitySlot.THIRD, 3);
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 6), FakeBlockState.of("iron_ore"));

    draw();

    assertThat(bench.player.heardSounds()).isEmpty();
  }

  @Test
  void drawingOnABlockWhoseUseIsDeniedStillFindsOre() {
    bench.ability("ranged", "pickaxe", AbilitySlot.THIRD, 1);
    roof();
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 6), FakeBlockState.of("iron_ore"));

    bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, UseResult.DEFAULT));

    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aDrawWhoseItemUseIsDeniedFindsNothing() {
    bench.ability("ranged", "pickaxe", AbilitySlot.THIRD, 1);
    roof();
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 6), FakeBlockState.of("iron_ore"));

    bench.adapt.post(Clicks.onDeniedBlock(bench.player, Hand.MAIN_HAND, UseResult.DENY));

    assertThat(bench.player.heardSounds()).isEmpty();
  }

  private void roof() {
    bench.world.set(new BlockPos(0, SignatureBench.Y + 4, 0), FakeBlockState.of("stone"));
  }

  private void draw() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
