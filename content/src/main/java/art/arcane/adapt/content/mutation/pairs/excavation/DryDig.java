package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ExcavationDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockFromToEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Excavation leading Seaborne, first ability: blocks you dig with a shovel under water leave dry air the water cannot
 * fill for a while, so a tunnel carves a breathable passage through a riverbed. At level 3 loose ground dug this way
 * rolls a treasure find.
 */
public final class DryDig extends PairAbility<DryDig.Config> {
  private static final Id WATER = Id.minecraft("water");
  private static final int MAX_HELD = 2048;
  private final Map<String, Long> dry = new ConcurrentHashMap<>();
  private final ExcavationLoot loot = new ExcavationLoot();

  public DryDig(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sponge"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().dryTicksByLevel, level) * 50D, 0), 1);
    statLore(v, level >= getConfig().treasureLevel ? "1" : "0", 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (e.protectionProbe() || !ItemKinds.isShovel(player.inventory().mainHand())
        || !ExcavationBlocks.isShovelable(block.type()) || !wet(block) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, block.location(), Mutations.farmed(block), block);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockFromToEvent e) {
    Long until = dry.get(key(e.toBlock()));
    if (until != null && until >= System.currentTimeMillis()) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef dug = context(BlockRef.class);
    if (dug == null || dry.size() >= MAX_HELD || !canBlockBreak(use.player(), dug.location())
        || !ProtectionProbes.attemptBlockBreakProbe(use.player(), dug)) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().dryTicksByLevel, use.level());
    String key = key(dug);
    dry.put(key, System.currentTimeMillis() + (ticks * 50L));
    if (ExcavationDeclarations.DRY_AIR.place(dug, ticks)) {
      AdaptApi.scheduler().runAt(dug.location(), () -> dry.remove(key), ticks + 1L);
      ExcavationFidelity.cue(this, dug.center(), "dry_dig", FxArgs.builder().integer("ticks", ticks).build(),
          FxPriority.AMBIENT, FxKind.AESTHETIC, use.player(), (FxEmitter ignored) -> {
          });
      rollTreasure(use, dug);
      return Outcome.INSTANT;
    }
    AdaptApi.scheduler().runAt(dug.location(), () -> {
      if (dug.type().equals(WATER)) {
        dug.setType(Id.minecraft("air"), false);
      }
    }, 1L);
    AdaptApi.scheduler().runAt(dug.location(), () -> {
      dry.remove(key);
      if (dug.isAir()) {
        dug.setState(dug.state(), true);
      }
    }, ticks + 1L);
    rollTreasure(use, dug);
    return Outcome.INSTANT;
  }

  private void rollTreasure(BlockUse use, BlockRef dug) {
    if (use.level() >= getConfig().treasureLevel && ExcavationFinds.isTreasureBlock(dug.type())
        && ThreadLocalRandom.current().nextDouble() < getConfig().treasureChance) {
      ExcavationLoot.Roll roll = loot.roll(getConfig().lootTable, ThreadLocalRandom.current());
      if (roll != null) {
        ExcavationFinds.unearthTreasure(this, use.player(), dug.center(), roll);
      }
    }
  }

  /** Whether water touches {@code block} from above or a side. */
  static boolean wet(BlockRef block) {
    for (BlockFace face : List.of(BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST)) {
      if (WATER.equals(block.relative(face).type())) {
        return true;
      }
    }
    return false;
  }

  private static String key(BlockRef block) {
    return block.world().uid() + ":" + block.x() + ":" + block.y() + ":" + block.z();
  }

  @ConfigDescription("Shovel digs under water leave dry air the water cannot fill for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the dug cell stays dry at levels 1, 2 and 3.", impact = "Higher values keep the tunnel open longer.")
    int[] dryTicksByLevel = {400, 800, 1200};
    @ConfigDoc(value = "Level from which dry digs of loose ground roll treasure.", impact = "Lower values roll treasure sooner; above 3 turns it off.")
    int treasureLevel = 3;
    @ConfigDoc(value = "Chance a dry dig of loose ground rolls treasure.", impact = "Higher values find more.")
    double treasureChance = 0.06D;
    @ConfigDoc(value = "Weighted treasure formatted as MATERIAL:weight:min:max.", impact = "Changes what dry digs find.")
    List<String> lootTable = new ArrayList<>(ExcavationFinds.TREASURE_TABLE);
  }
}
