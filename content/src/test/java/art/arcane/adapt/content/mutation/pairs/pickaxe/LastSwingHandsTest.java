package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Unarmed, second ability: Last Swing Hands lets bare hands mine fast after the pact. */
class LastSwingHandsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillUnarmed.class));
    bench.kit.mutate("pickaxe", "unarmed");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "unarmed", TitanFists.class, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void afterThePactCatchBareHandsMineStoneFaster() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.SECOND, 1);
    PickaxeKit.pactCatch(bench);
    bench.player.holding(FakeItem.empty());
    double before = bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);

    punchStone();
    bench.adapt.awaitTicks(() -> bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED) > before, 2_000L);

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isGreaterThan(before);
  }

  @Test
  void theHandsSpeedEndsWhenAPickaxeDigsTheNextBlock() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.SECOND, 1);
    PickaxeKit.pactCatch(bench);
    bench.player.holding(FakeItem.empty());
    double before = bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);
    punchStone();
    bench.adapt.awaitTicks(() -> bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED) > before, 2_000L);

    bench.player.holding(FakeItem.tool("diamond_pickaxe", 1561));
    bench.adapt.post(new BlockDamageEvent(bench.player, bench.world.set(3, 60, 2, "obsidian").blockAt(3, 60, 2),
        bench.player.inventory().mainHand(), false));
    bench.advance(2);

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(before);
  }

  @Test
  void withoutThePactCatchBareHandsStaySlow() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.SECOND, 3);
    bench.player.holding(FakeItem.empty());
    double before = bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);

    punchStone();
    bench.advance(2);

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(before);
  }

  private void punchStone() {
    bench.adapt.post(new BlockDamageEvent(bench.player, bench.world.set(2, 60, 2, "stone").blockAt(2, 60, 2),
        bench.player.inventory().mainHand(), false));
  }
}
