package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeHardening;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;

import java.util.ArrayList;
import java.util.List;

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

  /** Every cue or attach of {@code cue} sent from now on, in order. */
  static List<AdaptEffectEvent> sent(SignatureBench bench, Id cue) {
    List<AdaptEffectEvent> sent = new ArrayList<>();
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (cue.equals(event.cue())) {
        sent.add(event);
      }
    });
    return sent;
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
    PickaxeHardening.resist(bench.player, stacks, 200);
  }

  /** The player kills {@code victim} with whatever is in hand, then a tick passes for work scheduled on the kill. */
  static void kill(SignatureBench bench, FakeLiving victim) {
    victim.setDead(true);
    bench.adapt.post(new EntityDeathEvent(victim, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));
    bench.advance(1);
  }
}
