package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Gravekeeper;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Excavation, first ability: Pick and Sieve digs soft ground at shovel speed. */
class PickAndSieveTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillExcavation.class));
    bench.kit.mutate("pickaxe", "excavation");
    PickaxeKit.pickaxe(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPickaxeDigsDirtFaster() {
    bench.kit.learn("pickaxe", "excavation", AbilitySlot.FIRST, 1);
    double before = bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);

    dig("dirt");
    bench.adapt.awaitTicks(() -> bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED) > before, 2_000L);

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isGreaterThan(before);
  }

  @Test
  void withGravekeeperADigTurnsUpAFind() {
    bench.kit.learn("pickaxe", "excavation", AbilitySlot.FIRST, 3);
    bench.upgrade("excavation", Gravekeeper.class, 1);
    PickAndSieve sieve = bench.handler("pickaxe", "excavation", AbilitySlot.FIRST, PickAndSieve.class);
    sieve.getConfig().boneChance = 1D;

    bench.breakBlock(bench.world.set(2, 60, 2, "dirt").blockAt(2, 60, 2));

    assertThat(bench.world.items()).isNotEmpty();
  }

  @Test
  void theSpeedEndsWhenTheNextBlockIsNotSoftGround() {
    bench.kit.learn("pickaxe", "excavation", AbilitySlot.FIRST, 3);
    double before = bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);
    dig("gravel");
    bench.adapt.awaitTicks(() -> bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED) > before, 2_000L);

    dig("obsidian");
    bench.advance(2);

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(before);
  }

  @Test
  void stoneIsNotSoftGround() {
    bench.kit.learn("pickaxe", "excavation", AbilitySlot.FIRST, 3);
    double before = bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);

    dig("stone");
    bench.advance(2);

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(before);
  }

  private void dig(String block) {
    bench.adapt.post(new BlockDamageEvent(bench.player, bench.world.set(2, 60, 2, block).blockAt(2, 60, 2),
        bench.player.inventory().mainHand(), false));
  }
}
