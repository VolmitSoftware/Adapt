package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Set;

import static art.arcane.adapt.api.world.BlockFlag.VEIN_MINED;

/**
 * Pickaxes leading Herbalism, third ability: Veinminer follows huge mushrooms and nether fungus, bringing caps,
 * stems, wart blocks and shroomlights down together into your inventory.
 */
public final class FungusVein extends PairAbility<FungusVein.Config> {
  private static final Id SHROOMLIGHT = Id.minecraft("shroomlight");
  static final Set<Id> FUNGUS = Set.of(Id.minecraft("red_mushroom_block"), Id.minecraft("brown_mushroom_block"),
      Id.minecraft("mushroom_stem"), Id.minecraft("nether_wart_block"), Id.minecraft("warped_wart_block"),
      Id.minecraft("shroomlight"), Id.minecraft("crimson_stem"), Id.minecraft("warped_stem"));

  public FungusVein(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("red_mushroom_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    BlockRef origin = e.block();
    if (VEIN_MINED.get(origin) || BonusBreaks.isActive(player) || !stance(player) || !FUNGUS.contains(origin.type())
        || !ItemKinds.isPickaxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || PickaxeSignals.active(PickaxeSignals.VEINMINER, player) == null) {
      return;
    }
    fire(player, null, origin.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (use.at() == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef origin = player.world().blockAt(use.at());
    List<BlockRef> growth = SoftVeins.connected(this, player, origin, FUNGUS::contains,
        byLevel(getConfig().blocksByLevel, use.level()));
    if (growth.isEmpty()) {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(player, () -> SoftVeins.harvest(player, growth, FUNGUS::contains, (BlockRef block) ->
        cue(block.center(), new FxCue(PickaxesDeclarations.CUE_SHROOM_MOTES, FxArgs.builder().id("block", block.type())
                .flag("light", SHROOMLIGHT.equals(block.type())).build()),
            FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
            })), 1);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Veinminer follows huge mushrooms and nether fungus, dropping the whole growth into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks one chain breaks at levels 1, 2 and 3.", impact = "Higher values fell bigger growths.")
    int[] blocksByLevel = {16, 32, 64};
  }

  private static boolean stance(PlayerRef player) {
    return BindingRoute.vanilla(player, PickaxesDeclarations.Bindings.MINING_STANCE) ? player.isSneaking() : BindingRoute.down(player, PickaxesDeclarations.Bindings.MINING_STANCE);
  }
}
