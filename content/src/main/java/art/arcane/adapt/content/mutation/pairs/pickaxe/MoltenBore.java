package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeBore;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Set;

/**
 * Pickaxes leading Nether, first ability: Tunnel Bore bores netherrack, basalt and blackstone at a share of
 * Netherrack Mason's speed, and from level 2 the lava a bored face opens cools to obsidian before it can flow.
 */
public final class MoltenBore extends PairAbility<MoltenBore.Config> {
  static final Set<Id> NETHER_STONE = Set.of(Id.minecraft("netherrack"), Id.minecraft("basalt"),
      Id.minecraft("polished_basalt"), Id.minecraft("smooth_basalt"), Id.minecraft("blackstone"));
  private static final Id OBSIDIAN = Id.minecraft("obsidian");
  private static final Id MASON = Id.adapt("nether/netherrack_mason");
  private static final String SLOT = "molten-bore";

  public MoltenBore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherrack"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedShareByLevel, level), 0), 1);
    statLore(v, level >= getConfig().coolingLevel ? Format.pc(1D, 0) : Format.pc(0D, 0), 2);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !NETHER_STONE.contains(e.block().type()) || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || PickaxeSignals.active(MASON, player) == null || !player.hasAttribute(Attributes.BLOCK_BREAK_SPEED)) {
      return;
    }
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.BLOCK_BREAK_SPEED,
        getConfig().masonSpeed * byLevel(getConfig().speedShareByLevel, level), AttributeOperation.ADD_MULTIPLIED_BASE, 40L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (BonusBreaks.isActive(player) || !stance(player) || !NETHER_STONE.contains(e.block().type())
        || !ItemKinds.isPickaxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || PickaxeSignals.active(PickaxeSignals.TUNNEL_BORE, player) == null) {
      return;
    }
    fire(player, null, e.block().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (use.at() == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int boreLevel = PickaxeSignals.level(PickaxeSignals.TUNNEL_BORE, player);
    BlockRef origin = player.world().blockAt(use.at());
    List<BlockRef> cells = PickaxeBore.plane(this, player, origin, boreLevel >= 2 ? 3 : 1, boreLevel >= 3 ? 3 : 2,
        NETHER_STONE::contains);
    if (cells.isEmpty()) {
      return Outcome.MISSED;
    }
    boolean cools = use.level() >= getConfig().coolingLevel;
    AdaptApi.scheduler().runEntity(player, () -> bore(player, origin, cells, cools), 1);
    return Outcome.INSTANT;
  }

  private void bore(PlayerRef player, BlockRef origin, List<BlockRef> cells, boolean cools) {
    PickaxeBore.breakTargets(this, player, cells, NETHER_STONE::contains, 1, (BlockRef cell, int index) ->
        cue(cell.center(), new FxCue(PickaxesDeclarations.CUE_MOLTEN_CRUMB, FxArgs.builder().id("block", cell.type()).build()),
            FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(cell.state()), 3, 0, 0, 0, 0.2D, 0D)), (int broken) -> {
          if (!cools) {
            return;
          }
          cool(player, origin);
          for (BlockRef cell : cells) {
            cool(player, cell);
          }
        });
  }

  private void cool(PlayerRef player, BlockRef opened) {
    for (BlockFace face : QuenchStrike.FACES) {
      BlockRef next = opened.relative(face);
      if (QuenchStrike.LAVA.equals(next.type()) && "0".equals(next.state().property("level"))
          && canBlockPlace(player, next.location())) {
        next.setType(OBSIDIAN, true);
      }
    }
  }

  @ConfigDescription("Tunnel Bore bores nether stone at Netherrack Mason's speed and cools the lava it opens.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Netherrack Mason's speed bonus on nether stone at levels 1, 2 and 3.", impact = "Higher values mine nether stone faster.")
    double[] speedShareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Break speed Netherrack Mason's full bonus is taken to be.", impact = "Higher values make the bore faster at every level.")
    double masonSpeed = 0.5D;
    @ConfigDoc(value = "Level from which lava sources a bore opens cool to obsidian.", impact = "Lower values cool lava sooner.")
    int coolingLevel = 2;
  }

  private static boolean stance(PlayerRef player) {
    return BindingRoute.vanilla(player, PickaxesDeclarations.Bindings.MINING_STANCE) ? player.isSneaking() : BindingRoute.down(player, PickaxesDeclarations.Bindings.MINING_STANCE);
  }
}
