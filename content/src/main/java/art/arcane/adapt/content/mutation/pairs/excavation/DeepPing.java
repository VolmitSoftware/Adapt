package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Excavation leading Pickaxes, second ability: a shovel dig pings the ground around it further than Seismic Ping and
 * colors each ore it finds the way Quarry Sense does, so you know iron from diamond before you dig.
 */
public final class DeepPing extends PairAbility<DeepPing.Config> {
  public DeepPing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, getConfig().baseRange + byLevel(getConfig().extraRangeByLevel, level), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (Digging.shovelDig(e) && getActiveLevel(e.player()) > 0) {
      fire(e.player(), null, e.block().location(), false, e.block());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef dug = context(BlockRef.class);
    if (dug == null) {
      return Outcome.MISSED;
    }
    int range = Math.min(8, getConfig().baseRange + byLevel(getConfig().extraRangeByLevel, use.level()));
    List<BlockRef> ores = Ores.near(dug, range, getConfig().maxMarks);
    if (ores.isEmpty()) {
      return Outcome.MISSED;
    }
    Ores.show(this, use.player(), ores, Math.max(1, getConfig().pulses) * 20);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Shovel digs ping the ores around them and color each by what it is.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ping range in blocks before the level bonus.", impact = "Higher values reach farther.")
    int baseRange = 0;
    @ConfigDoc(value = "Blocks of range at levels 1, 2 and 3; the sweep caps at 8.", impact = "Higher values reach farther.")
    int[] extraRangeByLevel = {6, 8, 10};
    @ConfigDoc(value = "Most ores one ping outlines.", impact = "Higher values show more ores.")
    int maxMarks = 8;
    @ConfigDoc(value = "Seconds the outline stays up.", impact = "Higher values keep it up longer.")
    int pulses = 3;

    public Config() {
      cooldownMillisByLevel = new long[]{2500L, 2000L, 1500L};
    }
  }
}
