package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Discovery leading Kinetics, third ability: the first hard landing after arriving in a biome you have been away from
 * for a while takes away fall damage and gives a Trailblazer speed burst. Walking and landing keep a biome's time fresh,
 * so staying at home never counts. The times are kept in the player's data, so a relog does not make home fresh.
 */
public final class FirstFootfall extends PairAbility<FirstFootfall.Config> {
  private static final long POLL_MILLIS = 1000L;
  private static final DataKey<String> SEEN_KEY = DataKey.adapt("first_footfall_biomes", DataCodecs.STRING);

  final Map<UUID, Map<Id, Long>> seen = playerState();
  private final Map<UUID, Id> arrival = playerState();
  private final Map<UUID, Long> polled = playerState();
  private final Map<UUID, Id> polledBiome = playerState();
  private final BiomeArrivals arrivals = new BiomeArrivals(seen, arrival);

  public FirstFootfall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(cut(level), 0), 1);
    statLore(v, Format.duration(burstTicks(level) * 50D, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    PlayerRef player = e.player();
    Id biome = biomeAt(player.location());
    if (biome != null && getActiveLevel(player) > 0) {
      load(player);
      arrivals.seed(player.uuid(), biome, System.currentTimeMillis());
      save(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (!e.changedBlock()) {
      return;
    }
    PlayerRef player = e.player();
    long now = System.currentTimeMillis();
    Long last = polled.get(player.uuid());
    if (last != null && now - last < POLL_MILLIS) {
      return;
    }
    polled.put(player.uuid(), now);
    Id biome = getActiveLevel(player) > 0 ? biomeAt(e.to()) : null;
    if (biome != null) {
      load(player);
      arrivals.walk(player.uuid(), biome, now, getConfig().biomeWindowMillis);
      // Saved on a biome change, which writes the time the player left the last one.
      if (!biome.equals(polledBiome.put(player.uuid(), biome))) {
        save(player);
      }
    }
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    Id biome = biomeAt(player.location());
    if (biome == null) {
      return;
    }
    load(player);
    boolean fresh = arrivals.land(player.uuid(), biome, System.currentTimeMillis(), getConfig().biomeWindowMillis);
    save(player);
    if (fresh) {
      fire(player, null, player.location(), false, e);
    }
  }

  private void load(PlayerRef player) {
    seen.computeIfAbsent(player.uuid(), (UUID id) -> decode(player.data().get(SEEN_KEY)));
  }

  private void save(PlayerRef player) {
    Map<Id, Long> times = seen.get(player.uuid());
    if (times != null) {
      player.data().set(SEEN_KEY, encode(times));
    }
  }

  private static String encode(Map<Id, Long> times) {
    StringBuilder out = new StringBuilder();
    for (Map.Entry<Id, Long> entry : times.entrySet()) {
      if (!out.isEmpty()) {
        out.append(';');
      }
      out.append(entry.getKey()).append('=').append(entry.getValue());
    }
    return out.toString();
  }

  private static Map<Id, Long> decode(@Nullable String stored) {
    Map<Id, Long> times = new ConcurrentHashMap<>();
    if (stored == null || stored.isBlank()) {
      return times;
    }
    for (String entry : stored.split(";")) {
      int split = entry.lastIndexOf('=');
      Id biome = split <= 0 ? null : Id.tryParse(entry.substring(0, split));
      if (biome == null) {
        continue;
      }
      try {
        times.put(biome, Long.parseLong(entry.substring(split + 1)));
      } catch (NumberFormatException ignored) {
        // A damaged entry is dropped; that biome only counts as fresh again.
      }
    }
    return times;
  }

  private static @Nullable Id biomeAt(Loc at) {
    WorldRef world = at.world();
    return world == null ? null : world.blockAt(at).biome();
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double left = e.damage() * (1D - cut(use.level()));
    if (left <= 0.01D) {
      e.setCancelled(true);
    } else {
      e.setDamage(left);
    }
    AdaptAttributeService.get().applyTimed(player, getId().toString(), "speed", Attributes.MOVEMENT_SPEED,
        getConfig().speedBonus, AttributeOperation.ADD_MULTIPLIED_TOTAL, burstTicks(use.level()));
    cue(player.location(), new FxCue(DiscoveryDeclarations.CUE_FIRST_FOOTFALL,
        FxArgs.builder().vector("direction", player.location().direction()).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, fx -> fx
            .particle(Particles.dust(new Rgb(173, 221, 120), 0.65F), 3, 0, 0.1, 0, 0.28, 0)
            .sound(Sounds.BLOCK_WOOL_FALL, 0.55F, 0.75F));
    return Outcome.INSTANT;
  }

  double cut(int level) {
    return Math.max(0D, Math.min(1D, byLevel(getConfig().fallCutByLevel, level)));
  }

  int burstTicks(int level) {
    return (int) Math.round(getConfig().burstTicks * Math.max(0D, byLevel(getConfig().burstMultiplierByLevel, level)));
  }

  @ConfigDescription("The first hard landing after arriving in a biome you have been away from takes away fall damage and gives a speed burst.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you must stay out of a biome before arriving there counts again, in milliseconds.", impact = "Higher values make arrivals rarer.")
    long biomeWindowMillis = 600_000L;
    @ConfigDoc(value = "Share of the fall damage taken away at levels 1, 2 and 3.", impact = "Higher values make first landings safer; 1 removes the damage.")
    double[] fallCutByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Speed burst length before the level's multiplier, in ticks.", impact = "Higher values keep the burst longer.")
    int burstTicks = 100;
    @ConfigDoc(value = "Speed burst length multiplier at levels 1, 2 and 3.", impact = "Higher values keep the burst longer.")
    double[] burstMultiplierByLevel = {1.5D, 2D, 3D};
    @ConfigDoc(value = "Movement speed added during the burst, as a share.", impact = "Higher values make the burst faster.")
    double speedBonus = 0.4D;
  }
}
