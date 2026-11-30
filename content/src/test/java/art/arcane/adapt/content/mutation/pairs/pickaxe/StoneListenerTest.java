package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Hunter, first ability: Stone Listener outlines hostiles through the rock. */
class StoneListenerTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PickaxeDisplays displays;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillHunter.class));
    bench.kit.mutate("pickaxe", "hunter");
    PickaxeKit.pickaxe(bench);
    displays = PickaxeDisplays.install();
    zombie = MutationKit.zombie(bench.world, 4.5D, 61D, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aVeinBreakOutlinesTheNearbyHostile() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.FIRST, 1);
    String channel = bench.handler("pickaxe", "hunter", AbilitySlot.FIRST, StoneListener.class).getId().toString();

    PickaxeKit.veinBreak(bench, bench.world.set(2, 60, 2, "iron_ore").blockAt(2, 60, 2), 0);
    bench.advance(2);

    assertThat(displays.keys(channel)).containsExactly("mob-" + zombie.entityId());
  }

  @Test
  void anOrdinaryBreakOutlinesNothing() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.FIRST, 3);
    String channel = bench.handler("pickaxe", "hunter", AbilitySlot.FIRST, StoneListener.class).getId().toString();

    bench.breakBlock(bench.world.set(2, 60, 2, "iron_ore").blockAt(2, 60, 2));
    bench.advance(2);

    assertThat(displays.keys(channel)).isEmpty();
  }
}
