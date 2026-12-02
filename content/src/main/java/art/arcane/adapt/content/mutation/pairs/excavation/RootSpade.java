package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Excavation leading Axes, first ability: your shovel digs logs and roots at near axe speed, and from level 2 the dig
 * spreads through the wood around it. Mangrove roots dug out drop as mangrove logs.
 */
public final class RootSpade extends PairAbility<RootSpade.Config> {
  private static final Id MODIFIER = Id.adapt("excavation-root-spade");
  private static final Id MANGROVE_ROOTS = Id.minecraft("mangrove_roots");
  private static final Id MANGROVE_LOG = Id.minecraft("mangrove_log");

  public RootSpade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mangrove_roots"));
    needs(PlatformNeed.attribute(Attributes.BLOCK_BREAK_SPEED));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().axeSpeedByLevel, level), 0), 1);
    statLore(v, level >= getConfig().spreadLevel ? getConfig().spreadBlocks : 0, 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level > 0 && ItemKinds.isShovel(player.inventory().mainHand()) && wood(e.block().type())) {
      double multiplier = getConfig().axeSpeedMultiplier * byLevel(getConfig().axeSpeedByLevel, level);
      player.setTransientModifier(Attributes.BLOCK_BREAK_SPEED,
          new AttributeMod(MODIFIER, Math.max(0D, multiplier - 1D), AttributeOperation.ADD_MULTIPLIED_BASE));
    } else {
      player.removeModifier(Attributes.BLOCK_BREAK_SPEED, MODIFIER);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || BonusBreaks.isActive(player) || !ItemKinds.isShovel(player.inventory().mainHand())
        || !wood(e.block().type()) || getActiveLevel(player) < getConfig().spreadLevel) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()), e.block());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (!MANGROVE_ROOTS.equals(e.brokenState().type()) || !ItemKinds.isShovel(player.inventory().mainHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    for (ItemEntityRef drop : e.items()) {
      ItemRef item = drop.item();
      if (MANGROVE_ROOTS.equals(item.type())) {
        drop.setItem(AdaptApi.platform().host().items().create(MANGROVE_LOG, item.amount()));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    e.player().removeModifier(Attributes.BLOCK_BREAK_SPEED, MODIFIER);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef dug = context(BlockRef.class);
    PlayerRef player = use.player();
    if (dug == null) {
      return Outcome.MISSED;
    }
    if (Faces.wave(player, Faces.around(player, dug), getConfig().spreadBlocks,
        (BlockRef cell) -> wood(cell.type()) && !Mutations.farmed(cell), getConfig().durabilityPerBlock)) {
      return Outcome.INSTANT;
    }
    int broken = 0;
    for (BlockRef cell : Faces.around(player, dug)) {
      if (broken >= getConfig().spreadBlocks) {
        break;
      }
      if (wood(cell.type()) && !Mutations.farmed(cell)
          && BonusBreaks.breakBlock(player, cell, getConfig().durabilityPerBlock)) {
        broken++;
      }
    }
    return broken > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  static boolean wood(Id type) {
    return ItemKinds.isLog(type) || MANGROVE_ROOTS.equals(type);
  }

  @ConfigDescription("Shovels dig logs and roots near axe speed, spreading through wood from level 2.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of axe speed a shovel reaches on wood at levels 1, 2 and 3.", impact = "Higher values dig wood faster.")
    double[] axeSpeedByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "How much faster an axe cuts wood than a bare shovel.", impact = "Higher values speed the shovel up more.")
    double axeSpeedMultiplier = 6D;
    @ConfigDoc(value = "Level from which a wood dig spreads to the wood around it.", impact = "Lower values spread sooner; above 3 turns it off.")
    int spreadLevel = 2;
    @ConfigDoc(value = "Most wood blocks one dig spreads to.", impact = "Higher values clear more wood at once.")
    int spreadBlocks = 4;
    @ConfigDoc(value = "Shovel durability spent per extra wood block.", impact = "Higher values wear the shovel faster.")
    int durabilityPerBlock = 1;
  }
}
