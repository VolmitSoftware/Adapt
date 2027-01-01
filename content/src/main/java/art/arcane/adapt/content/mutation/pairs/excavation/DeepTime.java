package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Excavation leading Chronos, third ability: every counted shovel swing on natural soft ground winds the Chronos tools
 * back up. Each step takes a second off Second Chance's recharge and Frozen Moment's throw recharge and pours seconds
 * into a carried time bottle, all under caps per minute and per hour. A swing counts once however many blocks
 * Landshaper carves with it, and placed blocks never count.
 */
public final class DeepTime extends PairAbility<DeepTime.Config> {
  private static final long MINUTE = 60_000L;
  private static final long HOUR = 3_600_000L;
  private final Map<UUID, Tally> tallies = playerState();

  /** One player's swing count and the three rolling buckets the caps read, in milliseconds or seconds taken. */
  private static final class Tally {
    private int swings;
    private long chanceStart;
    private long chanceTaken;
    private long shardStart;
    private long shardTaken;
    private long bottleStart;
    private double bottleAdded;
  }

  public DeepTime(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_bottle"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().swingsPerStepByLevel, level), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (Digging.naturalSwing(e) && getActiveLevel(player) > 0) {
      fire(player, null, e.block().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    Config c = getConfig();
    Tally tally = tallies.computeIfAbsent(player.uuid(), (UUID id) -> new Tally());
    int step = Math.max(1, byLevel(c.swingsPerStepByLevel, level));
    tally.swings++;
    boolean screens = ExcavationFidelity.screens(player);
    long now = System.currentTimeMillis();
    if (tally.swings < step) {
      if (screens) {
        HudStatus.duration(player.uuid(), this, now, c.meterMillis, tally.swings, step);
      }
      return Outcome.MISSED;
    }
    tally.swings = 0;
    long chance = shortenChance(player, tally, level, now);
    boolean shard = shortenShard(player, tally, level, now);
    double bottle = fillBottle(player, tally, level, now);
    if (chance <= 0L && !shard && bottle <= 0D) {
      return Outcome.MISSED;
    }
    if (screens) {
      HudStatus.duration(player.uuid(), this, now, c.meterMillis, step, step);
    }
    FxArgs args = FxArgs.builder().flag("chance", chance > 0L).flag("shard", shard).flag("bottle", bottle > 0D)
        .integer("ticks", c.cueTicks).build();
    if (!ExcavationFidelity.playOwn(this, player, "deep_time", args, c.cueTicks)) {
      Fx.sound(this, player, FxAnchors.hand(player, Hand.MAIN_HAND), Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 1.2F,
          FxKind.AESTHETIC);
    }
    return Outcome.INSTANT;
  }

  private long shortenChance(PlayerRef player, Tally tally, int level, long now) {
    SecondChance chance = owned(SecondChance.ID, SecondChance.class);
    if (chance == null) {
      return 0L;
    }
    if (now - tally.chanceStart >= MINUTE) {
      tally.chanceStart = now;
      tally.chanceTaken = 0L;
    }
    long room = (long) (byLevel(getConfig().rechargeCapSecondsByLevel, level) * 1000D) - tally.chanceTaken;
    long taken = room <= 0L ? 0L : chance.reduceCooldown(player, Math.min(getConfig().stepMillis, room));
    tally.chanceTaken += taken;
    return taken;
  }

  private boolean shortenShard(PlayerRef player, Tally tally, int level, long now) {
    FrozenMoment moment = owned(FrozenMoment.ID, FrozenMoment.class);
    if (moment == null || Digging.level(FrozenMoment.ID, FrozenMoment.class, player) <= 0) {
      return false;
    }
    if (now - tally.shardStart >= MINUTE) {
      tally.shardStart = now;
      tally.shardTaken = 0L;
    }
    long room = (long) (byLevel(getConfig().rechargeCapSecondsByLevel, level) * 1000D) - tally.shardTaken;
    if (room <= 0L) {
      return false;
    }
    long cut = Math.min(getConfig().stepMillis, room);
    moment.shortenThrow(player.uuid(), cut);
    tally.shardTaken += cut;
    return true;
  }

  private double fillBottle(PlayerRef player, Tally tally, int level, long now) {
    if (now - tally.bottleStart >= HOUR) {
      tally.bottleStart = now;
      tally.bottleAdded = 0D;
    }
    double room = byLevel(getConfig().bottleCapSecondsByLevel, level) - tally.bottleAdded;
    if (room <= 0D) {
      return 0D;
    }
    PlayerInventoryRef inventory = player.inventory();
    int held = inventory.heldSlot();
    for (int i = 0; i < inventory.size(); i++) {
      int slot = (held + i) % inventory.size();
      ItemRef item = inventory.item(slot);
      if (item == null || !ChronoTimeBottle.isBindableItem(item) || item.amount() != 1) {
        continue;
      }
      double stored = ChronoTimeBottle.getStoredSeconds(item);
      double add = Math.min(Math.min(getConfig().bottleSecondsPerStep, room), getConfig().bottleCapacitySeconds - stored);
      if (add <= 0D) {
        continue;
      }
      ChronoTimeBottle.setStoredSeconds(item, stored + add);
      inventory.setItem(slot, item);
      tally.bottleAdded += add;
      return add;
    }
    return 0D;
  }

  @ConfigDescription("Natural soft ground dug with a shovel winds back Second Chance, Frozen Moment and time bottles.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Counted swings per step at levels 1, 2 and 3.", impact = "Lower values step more often.")
    int[] swingsPerStepByLevel = {16, 12, 8};
    @ConfigDoc(value = "Milliseconds one step takes off Second Chance and Frozen Moment.", impact = "Higher values recharge faster per step.")
    long stepMillis = 1000L;
    @ConfigDoc(value = "Most seconds off each recharge per minute at levels 1, 2 and 3.", impact = "Higher values let long digs recharge faster.")
    double[] rechargeCapSecondsByLevel = {15D, 20D, 30D};
    @ConfigDoc(value = "Seconds one step adds to a carried time bottle.", impact = "Higher values fill bottles faster.")
    double bottleSecondsPerStep = 10D;
    @ConfigDoc(value = "Most bottle seconds added per hour at levels 1, 2 and 3.", impact = "Higher values let digging pay for more Chronos tools.")
    double[] bottleCapSecondsByLevel = {120D, 180D, 240D};
    @ConfigDoc(value = "Seconds one bottle can hold.", impact = "Lower values stop filling sooner; keep it at Time in a Bottle's own limit.")
    double bottleCapacitySeconds = 900D;
    @ConfigDoc(value = "Milliseconds the swing meter stays on the HUD after a swing.", impact = "Higher values keep the meter up longer.")
    long meterMillis = 3000L;
    @ConfigDoc(value = "Ticks the step cue lasts.", impact = "Higher values keep the hourglass up longer.")
    int cueTicks = 12;
  }
}
