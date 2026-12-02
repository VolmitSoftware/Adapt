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

/** Pickaxes leading Excavation, second ability: Veinminer chains through connected clay and gravel too. */
public final class ClayVein extends PairAbility<ClayVein.Config> {
  static final Set<Id> SOFT_VEINS = Set.of(Id.minecraft("clay"), Id.minecraft("gravel"));

  public ClayVein(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("clay_ball"));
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
    if (VEIN_MINED.get(origin) || BonusBreaks.isActive(player) || !stance(player)
        || !SOFT_VEINS.contains(origin.type()) || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || getActiveLevel(player) <= 0 || PickaxeSignals.active(PickaxeSignals.VEINMINER, player) == null) {
      return;
    }
    fire(player, null, origin.location(), false, origin.type());
  }

  @Override
  public Outcome run(BlockUse use) {
    Id type = context(Id.class);
    if (type == null || use.at() == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef origin = player.world().blockAt(use.at());
    List<BlockRef> vein = SoftVeins.connected(this, player, origin, type::equals, byLevel(getConfig().blocksByLevel, use.level()));
    if (vein.isEmpty()) {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(player, () -> SoftVeins.harvest(player, vein, type::equals, (BlockRef block) ->
        cue(block.center(),
            new FxCue(PickaxesDeclarations.CUE_SOFT_CRUMBS, FxArgs.builder().id("block", block.type()).build()),
            FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
            })), 1);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sneak-mining clay or gravel with a pickaxe veinmines the connected blocks into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks one chain breaks at levels 1, 2 and 3.", impact = "Higher values clear bigger patches.")
    int[] blocksByLevel = {8, 16, 24};
  }

  private static boolean stance(PlayerRef player) {
    return BindingRoute.vanilla(player, PickaxesDeclarations.Bindings.MINING_STANCE) ? player.isSneaking() : BindingRoute.down(player, PickaxesDeclarations.Bindings.MINING_STANCE);
  }
}
