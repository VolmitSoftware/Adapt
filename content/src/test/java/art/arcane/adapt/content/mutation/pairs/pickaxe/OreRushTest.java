package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Agility, second ability: Ore Rush banks vein ore as a sprint burst. */
class OreRushTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillAgility.class));
    bench.kit.mutate("pickaxe", "agility");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "agility", Slipstream.class, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void bankedVeinOreSpeedsTheNextSprint() {
    bench.kit.learn("pickaxe", "agility", AbilitySlot.SECOND, 1);
    double before = bench.player.attributeValue(Attributes.MOVEMENT_SPEED);
    PickaxeKit.veinBreak(bench, bench.world.set(2, 60, 2, "iron_ore").blockAt(2, 60, 2), 0);
    PickaxeKit.veinBreak(bench, bench.world.set(3, 60, 2, "iron_ore").blockAt(3, 60, 2), 0);

    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, true));
    bench.adapt.awaitTicks(() -> bench.player.attributeValue(Attributes.MOVEMENT_SPEED) > before, 2_000L);

    assertThat(bench.player.attributeValue(Attributes.MOVEMENT_SPEED)).isGreaterThan(before);
  }

  @Test
  void aSprintWithNothingBankedIsPlain() {
    bench.kit.learn("pickaxe", "agility", AbilitySlot.SECOND, 3);
    double before = bench.player.attributeValue(Attributes.MOVEMENT_SPEED);

    bench.adapt.post(new PlayerToggleSprintEvent(bench.player, true));
    bench.advance(2);

    assertThat(bench.player.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(before);
  }
}
