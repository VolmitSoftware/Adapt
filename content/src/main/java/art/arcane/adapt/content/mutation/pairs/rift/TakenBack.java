package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.UUID;

/**
 * Rift leading Chronos, second ability: a Phase Step blink or pearl landing undoes the damage you just took. Your
 * health climbs back toward its recent peak, and damage players dealt counts at half and costs a longer cooldown.
 */
public final class TakenBack extends PairAbility<TakenBack.Config> {
  private static final Id CUE = Id.adapt("rift/taken_back");
  private static final Id ANCHOR_CHARGE = Id.minecraft("block.respawn_anchor.charge");
  private static final double EPSILON = 1.0E-6D;
  private static final long MILLIS_PER_TICK = 50L;
  private static final int MAX_ENTRIES = 64;

  private final Map<UUID, Record> records = playerState();
  private final Map<UUID, Long> lockedUntil = playerState();

  public TakenBack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glistering_melon_slice"));
  }

  @Override
  public void unregister() {
    records.clear();
    lockedUntil.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  /** Remembers the health the player had just before each hit and how much of it the hit took. */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    double before = player.health();
    double lost = Math.min(before, e.finalDamage());
    if (!(lost > 0D)) {
      return;
    }
    boolean byPlayer = e instanceof EntityDamageByEntityEvent hit && fromOtherPlayer(player, hit.causingEntity());
    records.computeIfAbsent(player.uuid(), (UUID id) -> new Record()).add(
        new Entry(AdaptApi.clock().tick(), before, lost, byPlayer), keepTicks());
  }

  private static boolean fromOtherPlayer(PlayerRef victim, EntityRef cause) {
    return cause instanceof PlayerRef other && !other.uuid().equals(victim.uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0 || RiftMoves.isVoidSave(e)
        || !(RiftMoves.isPhase(e) || RiftMoves.isPearl(e))) {
      return;
    }
    fire(player, null, RiftMoves.from(e), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    Record record = records.get(player.uuid());
    Long locked = lockedUntil.get(player.uuid());
    if (record == null || blocked(player) || (locked != null && AdaptApi.clock().millis() < locked)) {
      return Outcome.MISSED;
    }
    long window = byLevel(getConfig().windowMillisByLevel, level) / MILLIS_PER_TICK;
    double current = player.health();
    Restore plan = record.plan(AdaptApi.clock().tick() - window, current, byLevel(getConfig().capByLevel, level),
        getConfig().playerDamageShare);
    if (!(plan.amount > EPSILON)) {
      return Outcome.MISSED;
    }
    player.heal(plan.amount);
    double gained = player.health() - current;
    if (!(gained > EPSILON)) {
      return Outcome.MISSED;
    }
    record.clear();
    long cooldown = cooldownMillis(level);
    if (plan.fromPlayers) {
      cooldown = Math.round(cooldown * getConfig().playerCooldownFactor);
      lockedUntil.put(player.uuid(), AdaptApi.clock().millis() + cooldown);
    }
    HudStatus.cooldown(player, this, cooldown);
    Loc at = player.location().add(0D, 1D, 0D);
    FxArgs args = FxArgs.builder().number("amount", gained).build();
    cue(at, new FxCue(CUE, args), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      fx.ring(Particles.END_ROD, 0.9D, 12, 0D).burst(Particles.HEART, 4, 0.4D)
          .chord(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.7F, 0.6F, ANCHOR_CHARGE, 0.4F, 1.6F);
      ChronosCues.marksRig(this, player.location(), FxKind.AESTHETIC, player, 0.5D, 1.1D);
      RiftCues.ringRig(this, player.location(), player, 1.1D, 0.4D);
    });
    return Outcome.QUIET;
  }

  private boolean blocked(PlayerRef player) {
    for (String name : getConfig().blockingEffects) {
      if (player.hasEffect(Id.parse(name))) {
        return true;
      }
    }
    return false;
  }

  private long keepTicks() {
    long longest = 0L;
    for (long millis : getConfig().windowMillisByLevel) {
      longest = Math.max(longest, millis);
    }
    return longest / MILLIS_PER_TICK;
  }

  private record Entry(long tick, double healthBefore, double lost, boolean byPlayer) {
  }

  private record Restore(double amount, boolean fromPlayers) {
  }

  /** One player's recent hits, oldest first. */
  private static final class Record {
    private final ArrayDeque<Entry> entries = new ArrayDeque<>();

    synchronized void add(Entry entry, long keepTicks) {
      entries.addLast(entry);
      while (entries.size() > MAX_ENTRIES || (!entries.isEmpty() && entries.peekFirst().tick < entry.tick - keepTicks)) {
        entries.removeFirst();
      }
    }

    synchronized void clear() {
      entries.clear();
    }

    /** What health to give back for the hits since {@code sinceTick}: at most the climb to the peak and the cap. */
    synchronized Restore plan(long sinceTick, double current, double cap, double playerShare) {
      double peak = current;
      double environment = 0D;
      double players = 0D;
      for (Entry entry : entries) {
        if (entry.tick < sinceTick) {
          continue;
        }
        peak = Math.max(peak, entry.healthBefore);
        if (entry.byPlayer) {
          players += entry.lost;
        } else {
          environment += entry.lost;
        }
      }
      double amount = Math.min(cap, Math.min(peak - current, environment + playerShare * players));
      boolean fromPlayers = playerShare > 0D && amount > environment + EPSILON;
      return new Restore(Math.max(0D, amount), fromPlayers);
    }
  }

  @ConfigDescription("A Phase Step blink or pearl landing restores the health you had a few seconds before.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far back the health peak is looked up at levels 1, 2 and 3, in milliseconds.", impact = "Higher values undo older damage.")
    long[] windowMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "Most health one blink restores at levels 1, 2 and 3, in health points.", impact = "Higher values undo bigger bursts.")
    double[] capByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Share of damage other players dealt that counts toward the restore.", impact = "Higher values undo more of what players did to you; 0 undoes none of it.")
    double playerDamageShare = 0.5D;
    @ConfigDoc(value = "Factor on the cooldown when any restored health came from player damage.", impact = "Higher values make player damage costlier to undo.")
    double playerCooldownFactor = 2D;
    @ConfigDoc(value = "Effects that stop the restore while you carry them.", impact = "Adding an effect makes it block the restore; removing one lets it through.")
    String[] blockingEffects = {"minecraft:wither"};

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 16_000L, 12_000L};
    }
  }
}
