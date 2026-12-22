package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Excavation leading Unarmed, first ability: with both hands empty, dirt, sand, gravel and clay break at near a
 * shovel's speed. From level 2 the dig spreads through the face around it, and at level 3 it rolls treasure and the
 * drops go straight into your inventory.
 */
public final class MoleHands extends PairAbility<MoleHands.Config> {
  private static final Id MODIFIER = Id.adapt("excavation-mole-hands");
  private static final String[] SOFT = {"dirt", "coarse_dirt", "rooted_dirt", "grass_block", "podzol", "mycelium",
      "sand", "red_sand", "gravel", "clay", "mud"};
  private final ExcavationLoot loot = new ExcavationLoot();

  public MoleHands(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_hide"));
    needs(PlatformNeed.attribute(Attributes.BLOCK_BREAK_SPEED));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shovelSpeedByLevel, level), 0), 1);
    statLore(v, level >= getConfig().spreadLevel ? getConfig().spreadBlocks : 0, 2);
    statLore(v, level >= getConfig().lootLevel ? "1" : "0", 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level > 0 && bareHanded(player) && Digging.is(e.block().type(), SOFT)) {
      double multiplier = getConfig().shovelSpeedMultiplier * byLevel(getConfig().shovelSpeedByLevel, level);
      player.setTransientModifier(Attributes.BLOCK_BREAK_SPEED,
          new AttributeMod(MODIFIER, Math.max(0D, multiplier - 1D), AttributeOperation.ADD_MULTIPLIED_BASE));
    } else {
      player.removeModifier(Attributes.BLOCK_BREAK_SPEED, MODIFIER);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || BonusBreaks.isActive(player) || !bareHanded(player) || !Digging.is(e.block().type(), SOFT)
        || getActiveLevel(player) < getConfig().spreadLevel) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()), e.block());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (!bareHanded(player) || !Digging.is(e.brokenState().type(), SOFT)
        || getActiveLevel(player) < getConfig().lootLevel) {
      return;
    }
    for (ItemEntityRef drop : new ArrayList<>(e.items())) {
      List<ItemRef> left = player.inventory().addItem(drop.item().copy());
      if (left.isEmpty()) {
        e.items().remove(drop);
        drop.remove();
      } else {
        drop.setItem(left.get(0));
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
    int broken = Faces.wave(player, Faces.around(player, dug), getConfig().spreadBlocks,
        (BlockRef cell) -> Digging.is(cell.type(), SOFT) && !Mutations.farmed(cell), 0) ? 1 : 0;
    for (BlockRef cell : broken > 0 ? List.<BlockRef>of() : Faces.around(player, dug)) {
      if (broken >= getConfig().spreadBlocks) {
        break;
      }
      if (Digging.is(cell.type(), SOFT) && !Mutations.farmed(cell) && BonusBreaks.breakBlock(player, cell, 0)) {
        broken++;
      }
    }
    ThreadLocalRandom random = ThreadLocalRandom.current();
    if (use.level() >= getConfig().lootLevel && ExcavationFinds.isTreasureBlock(dug.type())
        && random.nextDouble() < getConfig().treasureChance) {
      ExcavationLoot.Roll roll = loot.roll(getConfig().lootTable, random);
      if (roll != null) {
        ExcavationFinds.unearthTreasure(this, player, dug.center(), roll);
        broken++;
      }
    }
    return broken > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  static boolean bareHanded(PlayerRef player) {
    ItemRef main = player.inventory().mainHand();
    ItemRef off = player.inventory().offHand();
    return (main == null || main.isEmpty() || main.type().isAir()) && (off == null || off.isEmpty() || off.type().isAir());
  }

  @ConfigDescription("Bare hands dig soft ground at near shovel speed, spreading and finding treasure at higher levels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of an iron shovel's speed bare hands reach at levels 1, 2 and 3.", impact = "Higher values dig faster.")
    double[] shovelSpeedByLevel = {0.8D, 1D, 1.25D};
    @ConfigDoc(value = "How much faster an iron shovel digs soft ground than a bare hand.", impact = "Higher values speed the hands up more.")
    double shovelSpeedMultiplier = 6D;
    @ConfigDoc(value = "Level from which a bare-hand dig spreads through the face.", impact = "Lower values spread sooner; above 3 turns it off.")
    int spreadLevel = 2;
    @ConfigDoc(value = "Most extra blocks one bare-hand dig takes.", impact = "Higher values clear more at once.")
    int spreadBlocks = 4;
    @ConfigDoc(value = "Level from which bare-hand digs roll treasure and drop into your inventory.", impact = "Lower values give the loot sooner; above 3 turns it off.")
    int lootLevel = 3;
    @ConfigDoc(value = "Chance a bare-hand dig of loose ground rolls treasure at the loot level.", impact = "Higher values find more.")
    double treasureChance = 0.05D;
    @ConfigDoc(value = "Weighted treasure formatted as MATERIAL:weight:min:max.", impact = "Changes what bare-hand digs find.")
    List<String> lootTable = new ArrayList<>(ExcavationFinds.TREASURE_TABLE);
  }
}
