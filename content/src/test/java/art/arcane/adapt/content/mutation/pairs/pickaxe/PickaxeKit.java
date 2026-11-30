package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;

/** Learning a parent's original and the mining steps the Pickaxes ability tests share. */
final class PickaxeKit {
  private PickaxeKit() {
  }

  /** Sets the original or upgrade {@code type} of {@code skill} to {@code level}, as if learned. */
  static <A extends Adaptation<?>> A learn(SignatureBench bench, String skill, Class<A> type, int level) {
    Skill<?> line = bench.registry.getSkill(skill);
    for (Adaptation<?> adaptation : line.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    return bench.upgrade(skill, type, level);
  }

  static FakeItem pickaxe(SignatureBench bench) {
    FakeItem pickaxe = FakeItem.tool("diamond_pickaxe", 1561);
    bench.player.holding(pickaxe);
    return pickaxe;
  }

  /** Breaks the block as the player swing would: the event, then the block turns to air, then a few ticks pass. */
  static BlockBreakEvent mine(SignatureBench bench, BlockRef block) {
    BlockBreakEvent event = bench.breakBlock(block);
    block.setType(Id.minecraft("air"), false);
    bench.advance(3);
    return event;
  }

  /** A break of {@code block} as one link of a Veinminer chain, worth {@code experience}. */
  static BlockBreakEvent veinBreak(SignatureBench bench, BlockRef block, int experience) {
    VEIN_MINED.add(block);
    try {
      return bench.adapt.post(new BlockBreakEvent(bench.player, block, true, experience));
    } finally {
      VEIN_MINED.remove(block);
    }
  }

  /** Learns Eternal Pick, which stands in for Unbreakable Pact, and wears the held pickaxe to its last point: the pact catches it. */
  static PlayerItemDamageEvent pactCatch(SignatureBench bench) {
    bench.upgrade("pickaxe", EternalPick.class, 1);
    FakeItem pickaxe = (FakeItem) bench.player.inventory().mainHand();
    pickaxe.setDamage(pickaxe.maxDamage() - 1);
    return bench.adapt.post(new PlayerItemDamageEvent(bench.player, pickaxe, 1, 1));
  }

  /** Learns Eternal Pick, which stands in for Stone Skin, and gives the hidden resistance it keeps at {@code stacks} tiers. */
  static void stoneSkin(SignatureBench bench, int stacks) {
    bench.upgrade("pickaxe", EternalPick.class, 1);
    bench.player.addEffect(EffectInstance.of(Id.minecraft("resistance"), 200, stacks - 1).withParticles(false));
  }
}
