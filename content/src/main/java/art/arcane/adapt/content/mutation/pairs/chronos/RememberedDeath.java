package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLastRites;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Trag'oul, third ability: after Last Rites saves you, Deja Vu holds on to the hit that nearly killed
 * you, and that kind of damage hurts you far less for a while.
 */
public final class RememberedDeath extends PairAbility<RememberedDeath.Config> {
  private final Set<UUID> ready = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Memory> memories = new ConcurrentHashMap<>();

  public RememberedDeath(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_lantern"));
    requires(TragoulLastRites.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().cutByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().memoryMillisByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    if (TragoulLastRites.DEATH_SAVE.isReady(player, System.currentTimeMillis())) {
      ready.add(player.uuid());
    } else {
      ready.remove(player.uuid());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Memory memory = memories.get(player.uuid());
    if (memory == null || memory.cause() != e.cause()) {
      return;
    }
    if (memory.until() < System.currentTimeMillis()) {
      memories.remove(player.uuid(), memory);
      return;
    }
    e.setDamage(e.damage() * (1D - memory.cut()));
    ChronosFidelity.layer(player, ChronosFidelity.DOUBLE_LAYER, 1, ChronosFidelity.CHRONO, 6);
    long left = memory.until() - System.currentTimeMillis();
    showCause(player, memory.cause(), (int) (left / 50L), left / (double) Math.max(1L, memory.span()), true);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && ready.remove(player.uuid()) && getActiveLevel(player) > 0
        && !TragoulLastRites.DEATH_SAVE.isReady(player, System.currentTimeMillis())) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    long millis = byLevel(getConfig().memoryMillisByLevel, use.level());
    memories.put(use.player().uuid(), new Memory(e.cause(), byLevel(getConfig().cutByLevel, use.level()),
        System.currentTimeMillis() + millis, millis));
    showCause(use.player(), e.cause(), (int) (millis / 50L), 1.0D, false);
    return Outcome.lasting(use.player(), (int) (millis / 50L));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    ready.remove(e.player().uuid());
    memories.remove(e.player().uuid());
  }

  /**
   * The remembered cause as a HUD icon by the hotbar for {@code ticks}, its ring draining from {@code left} to empty;
   * {@code pulse} flashes a ring around it once on a cut hit.
   */
  private static void showCause(PlayerRef player, DamageCause cause, int ticks, double left, boolean pulse) {
    ChronosFidelity.hud(player, HudWidgets.ICON, "remembered_death", ticks, FxArgs.builder()
        .id(HudWidgets.ICON_ID, causeIcon(cause))
        .number(HudWidgets.FROM, Math.max(0.0D, Math.min(1.0D, left)))
        .number(HudWidgets.VALUE, 0.0D)
        .flag(HudWidgets.PULSE, pulse)
        .color(HudWidgets.COLOR, ChronosFidelity.CHRONO));
  }

  private static Id causeIcon(DamageCause cause) {
    return Id.minecraft(switch (cause) {
      case ENTITY_ATTACK, ENTITY_SWEEP_ATTACK, THORNS -> "iron_sword";
      case PROJECTILE -> "arrow";
      case FALL, FLY_INTO_WALL -> "feather";
      case FIRE, FIRE_TICK, HOT_FLOOR, CAMPFIRE -> "blaze_powder";
      case LAVA -> "lava_bucket";
      case DROWNING, DRYOUT -> "water_bucket";
      case BLOCK_EXPLOSION, ENTITY_EXPLOSION -> "tnt";
      case POISON, MAGIC, DRAGON_BREATH -> "potion";
      case WITHER -> "wither_rose";
      case STARVATION -> "rotten_flesh";
      case FREEZE -> "powder_snow_bucket";
      case LIGHTNING -> "lightning_rod";
      case FALLING_BLOCK, SUFFOCATION, CRAMMING -> "anvil";
      case CONTACT -> "sweet_berries";
      case SONIC_BOOM -> "echo_shard";
      case VOID -> "ender_pearl";
      default -> "skeleton_skull";
    });
  }

  private record Memory(DamageCause cause, double cut, long until, long span) {
  }

  @ConfigDescription("After Last Rites saves you, the kind of damage that nearly killed you hurts far less for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of that damage taken away at levels 1, 2 and 3.", impact = "Higher values make the remembered damage weaker.")
    double[] cutByLevel = {0.4D, 0.55D, 0.7D};
    @ConfigDoc(value = "How long the memory lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the protection longer.")
    long[] memoryMillisByLevel = {20_000L, 35_000L, 50_000L};
  }
}
