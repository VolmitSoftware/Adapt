package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Stealth leading Pickaxe, first ability: mining a trap Trap Sense shows you, sneaking with a pickaxe, takes it as an
 * item without setting it off: tripwires and pressure plates, then empty trapped chests, then sculk sensors and
 * shriekers.
 */
public final class BurglarsPick extends PairAbility<BurglarsPick.Config> {
  public BurglarsPick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tripwire_hook"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, level >= getConfig().sculkFromLevel ? 3 : level >= getConfig().chestsFromLevel ? 2 : 1, 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (e.isCancelled() || level <= 0 || !player.isSneaking() || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || !liftable(e.block(), level)) {
      return;
    }
    if (fire(player, null, e.block().center(), false, e.block())) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef block = context(BlockRef.class);
    if (block == null || !liftable(block, use.level())) {
      return Outcome.MISSED;
    }
    fx(block.center(), FxPriority.TRAIL, FxKind.AESTHETIC, use.player()).burst(Particles.WAX_OFF, 6, 0.3D);
    TrapLift.lift(use.player(), block);
    return Outcome.INSTANT;
  }

  private boolean liftable(BlockRef block, int level) {
    Id type = block.type();
    if (TrapLift.wireOrPlate(type)) {
      return true;
    }
    if (level >= getConfig().chestsFromLevel && TrapLift.CHESTS.contains(type.path())) {
      return TrapLift.empty(block);
    }
    return level >= getConfig().sculkFromLevel && TrapLift.SCULK.contains(type.path());
  }

  @ConfigDescription("Mining a sensed trap while sneaking with a pickaxe takes it without setting it off.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Level from which empty trapped chests are lifted too.", impact = "Lower values unlock it sooner.")
    int chestsFromLevel = 2;
    @ConfigDoc(value = "Level from which sculk sensors and shriekers are lifted too.", impact = "Lower values unlock it sooner.")
    int sculkFromLevel = 3;
  }
}
