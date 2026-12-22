package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Rift, third ability: End Stone Rush speeds up end stone and purpur. */
class EndStoneRushTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillRift.class));
    bench.kit.mutate("pickaxe", "rift");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Earthshaker.class, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void endStoneMinesFaster() {
    bench.kit.learn("pickaxe", "rift", AbilitySlot.THIRD, 1);
    double before = bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);

    hit("end_stone");
    bench.adapt.awaitTicks(() -> bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED) > before, 2_000L);

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isGreaterThan(before);
  }

  @Test
  void theSpeedEndsWhenTheNextBlockIsNotFromTheEnd() {
    bench.kit.learn("pickaxe", "rift", AbilitySlot.THIRD, 3);
    double before = bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);
    hit("end_stone");
    bench.adapt.awaitTicks(() -> bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED) > before, 2_000L);

    hit("obsidian");

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(before);
  }

  @Test
  void ordinaryStoneIsLeftAlone() {
    bench.kit.learn("pickaxe", "rift", AbilitySlot.THIRD, 3);
    double before = bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);

    hit("granite");

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(before);
  }

  @Test
  void eachNewBlockGetsOneFaceCueAndAReStartGetsNone() {
    bench.kit.learn("pickaxe", "rift", AbilitySlot.THIRD, 1);
    List<AdaptEffectEvent> rushes = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_END_STONE_RUSH);
    List<AdaptEffectEvent> fractures = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_FRACTURE);

    hit("end_stone");
    hit("end_stone");
    hitAt(3, "purpur_block");

    assertThat(rushes).hasSize(2);
    assertThat(rushes.get(0).args().id("block", null)).isEqualTo(Id.minecraft("end_stone"));
    assertThat(rushes.get(0).args().has("color")).isFalse();
    assertThat(rushes.get(0).args().has("direction")).isTrue();
    assertThat(rushes.get(1).args().id("block", null)).isEqualTo(Id.minecraft("purpur_block"));
    assertThat(fractures).isEmpty();
  }

  private void hitAt(int x, String block) {
    bench.adapt.post(new BlockDamageEvent(bench.player, bench.world.set(x, 60, 2, block).blockAt(x, 60, 2),
        bench.player.inventory().mainHand(), false));
    bench.advance(2);
  }

  private void hit(String block) {
    bench.adapt.post(new BlockDamageEvent(bench.player, bench.world.set(2, 60, 2, block).blockAt(2, 60, 2),
        bench.player.inventory().mainHand(), false));
    bench.advance(2);
  }
}
