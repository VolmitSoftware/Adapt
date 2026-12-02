package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Set;

/** Pickaxes leading Rift, third ability: Obsidian Rush also speeds up end stone and purpur. */
public final class EndStoneRush extends PairAbility<EndStoneRush.Config> {
  private static final Rgb END_TINT = new Rgb(232, 226, 170);
  static final Set<Id> END_BLOCKS = Set.of(Id.minecraft("end_stone"), Id.minecraft("end_stone_bricks"),
      Id.minecraft("end_stone_brick_slab"), Id.minecraft("end_stone_brick_stairs"), Id.minecraft("end_stone_brick_wall"),
      Id.minecraft("purpur_block"), Id.minecraft("purpur_pillar"), Id.minecraft("purpur_slab"),
      Id.minecraft("purpur_stairs"));
  private static final String SLOT = "end-stone-rush";

  public EndStoneRush(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("end_stone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedByLevel, level), 0), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    if (!END_BLOCKS.contains(e.block().type()) || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || getActiveLevel(player) <= 0 || PickaxeSignals.active(PickaxeSignals.OBSIDIAN_RUSH, player) == null
        || !player.hasAttribute(Attributes.BLOCK_BREAK_SPEED)) {
      return;
    }
    fire(player, null, e.block().center(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.BLOCK_BREAK_SPEED,
        byLevel(getConfig().speedByLevel, use.level()), AttributeOperation.ADD_MULTIPLIED_BASE,
        Math.max(1, getConfig().durationTicks));
    if (use.at() != null) {
      BlockRef block = player.world().blockAt(use.at());
      cue(block.center(), new FxCue(PickaxesDeclarations.CUE_FRACTURE, FxArgs.builder().color("color", END_TINT)
              .id("block", block.type()).vector("direction", player.location().direction()).build()),
          FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          });
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Obsidian Rush also speeds up mining end stone and purpur.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra break speed on end blocks at levels 1, 2 and 3.", impact = "Higher values mine the End faster.")
    double[] speedByLevel = {0.20D, 0.35D, 0.50D};
    @ConfigDoc(value = "Ticks the speed lasts after you start on a block.", impact = "Higher values cover slower breaks.")
    int durationTicks = 60;
  }
}
