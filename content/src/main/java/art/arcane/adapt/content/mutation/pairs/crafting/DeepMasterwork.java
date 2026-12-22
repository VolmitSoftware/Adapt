package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeDeepCore;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeMiningBoost;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeObsidianRush;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/** Crafting leading Pickaxe, second ability: a Masterwork pickaxe digs deepslate and obsidian faster. */
public final class DeepMasterwork extends PairAbility<DeepMasterwork.Config> {
  private final PickaxeMiningBoost boost = new PickaxeMiningBoost(this, "masterwork", Attributes.BLOCK_BREAK_SPEED,
      playerState());

  public DeepMasterwork(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate"));
    needs(PlatformNeed.attribute(Attributes.BLOCK_BREAK_SPEED));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    ItemRef pickaxe = player.inventory().mainHand();
    Id type = e.block().type();
    if (!pickaxe.type().path().endsWith("_pickaxe") || !Forging.isMasterwork(pickaxe) || getActiveLevel(player) <= 0) {
      return;
    }
    boolean deep = PickaxeDeepCore.DEEPSLATE_BLOCKS.contains(type) && Parents.learned(player, PickaxeDeepCore.ID);
    boolean obsidian = PickaxeObsidianRush.isRushTarget(type) && Parents.learned(player, PickaxeObsidianRush.ID);
    if (deep || obsidian) {
      fire(player, null, e.block().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    boost.surge(use.player(), byLevel(getConfig().speedByLevel, use.level()), getConfig().durationTicks);
    Loc block = use.center();
    Id type = block.world().blockAt(block.blockX(), block.blockY(), block.blockZ()).type();
    cue(block.add(0.5D, 1.0D, 0.5D), new FxCue(CraftingPairCues.DEEP_MASTERWORK, FxArgs.builder().id("block", type).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Masterwork pickaxe breaks deepslate and obsidian faster, on top of Deep Core and Obsidian Rush.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra break speed at levels 1, 2 and 3.", impact = "Higher values dig the deep stone faster.")
    double[] speedByLevel = {0.2D, 0.4D, 0.65D};
    @ConfigDoc(value = "Ticks each surge of speed lasts, renewed while you keep digging.", impact = "Higher values keep the speed up between blocks.")
    int durationTicks = 40;
  }
}
