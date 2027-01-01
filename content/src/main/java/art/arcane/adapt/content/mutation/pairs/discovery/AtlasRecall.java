package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFindEvent;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.content.adaptation.rift.RiftVoidEscape;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.rift.RiftSaveReactions;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

/**
 * Discovery leading Rift, third ability: when Void Skin saves you from a monster pack, where its short hop would drop
 * you back among them, or falls back to world spawn, it blinks you to the nearest structure spot you have charted
 * instead. Entering a new chunk while standing in a structure charts your feet there. Near your bed the local hop stays.
 */
public final class AtlasRecall extends PairAbility<AtlasRecall.Config> {
  private static final String CHARTED_KEY = "charted";
  private static final double SAME_REFUGE = 48D;
  /** Void Skin's hop reaches at most 16 blocks, so monsters inside that box are where it would land. */
  private static final double HOP_REACH = 16D;
  private static final double HOP_HEIGHT = 8D;

  private final Map<UUID, Lethal> lethal = playerState();
  private final Map<UUID, List<Charted>> charted = playerState();

  public AtlasRecall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("respawn_anchor"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, reach(level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(DiscoveryFindEvent e) {
    PlayerRef player = e.player();
    if (!e.chunk() || getActiveLevel(player) <= 0) {
      return;
    }
    chart(player);
  }

  /** Mark an already explored refuge with a book, or take a bearing when outside the structure. */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(PlayerInteractEvent event) {
    PlayerRef player = event.player();
    if (event.hand() != Hand.MAIN_HAND || event.action() != InteractAction.LEFT_CLICK_AIR || !player.isSneaking()
        || !Id.minecraft("book").equals(player.inventory().mainHand().type()) || !usable()) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || player.world().environment() == Environment.NETHER || !canInteract(player, player.location())) {
      return;
    }
    boolean written = chart(player);
    Loc refuge = nearestFound(charted(player), player.location(), reach(level));
    if (refuge == null) {
      return;
    }
    player.setCompassTarget(refuge);
    Loc at = player.location();
    double dx = refuge.x() - at.x();
    double dz = refuge.z() - at.z();
    double distance = Math.hypot(dx, dz);
    if (!written && distance > 1D) {
      DiscoverySixthSense.pointTowards(this, player, dx / distance, dz / distance, distance);
    } else {
      cue(at, FxCue.of(DiscoveryDeclarations.CUE_PAGE_FLUTTER), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
          (FxEmitter ignored) -> {
          });
    }
  }

  private boolean chart(PlayerRef player) {
    Loc feet = player.location();
    WorldRef world = feet.world();
    if (world == null || !player.isOnGround() || world.blockAt(feet).isLiquid()
        || FirstVisits.structuresAround(feet).isEmpty()) {
      return false;
    }
    List<Charted> spots = charted(player);
    spots.removeIf((Charted spot) -> spot.world().equals(world.uid())
        && horizontalSquared(spot, feet.x(), feet.z()) <= SAME_REFUGE * SAME_REFUGE);
    spots.add(new Charted(world.uid(), feet.x(), feet.y(), feet.z()));
    while (spots.size() > Math.max(1, getConfig().chartedCap)) {
      spots.removeFirst();
    }
    Adaptation<?> ability = ability();
    if (ability != null) {
      ability.setStorage(player, CHARTED_KEY, encode(spots));
    }
    return true;
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && e.finalDamage() >= player.health() && getActiveLevel(player) > 0) {
      lethal.put(player.uuid(), new Lethal(System.currentTimeMillis(), fromCreature(e), swarmed(player)));
    }
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    Lethal hit = lethal.remove(player.uuid());
    Loc to = e.to();
    if (hit == null || to == null || e.cause() != TeleportCause.PLUGIN
        || System.currentTimeMillis() - hit.at() > getConfig().windowMillis || to.world() == null
        || !RiftSaveReactions.escaping(player)) {
      return;
    }
    if (!((hit.fromCreature() && hit.swarmed()) || nearSpawn(to))
        || nearHome(player.bedSpawnLocation(), e.from(), getConfig().homeRadius)) {
      return;
    }
    fire(player, null, e.from(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent e = context(PlayerTeleportEvent.class);
    PlayerRef player = use.player();
    Loc refuge = e == null ? null : nearestFound(charted(player), e.from(), reach(use.level()));
    if (refuge == null) {
      return Outcome.MISSED;
    }
    e.setTo(refuge.withRotation(e.to().yaw(), e.to().pitch()));
    AdaptApi.scheduler().runEntity(player, () -> settle(player, refuge), 1L);
    cue(e.from(), FxCue.of(DiscoveryDeclarations.CUE_FOLD_OUT), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter ignored) -> {
    });
    cue(refuge, FxCue.of(DiscoveryDeclarations.CUE_PAGE_FLUTTER), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter ignored) -> {
    });
    return Outcome.INSTANT;
  }

  /**
   * After arrival, lifts the player onto the nearest standing room when something was built over the charted spot since.
   * With no room the player stays put under Void Skin's resistance.
   */
  private static void settle(PlayerRef player, Loc refuge) {
    Loc at = player.location();
    if (!at.sameWorld(refuge) || at.distanceSquared(refuge) > 4D) {
      return;
    }
    Loc standable = RiftVoidEscape.resolveStandable(at.world().blockAt(at), 4);
    if (standable != null && (standable.blockX() != at.blockX() || standable.blockY() != at.blockY()
        || standable.blockZ() != at.blockZ())) {
      player.teleport(standable.withRotation(at.yaw(), at.pitch()), TeleportCause.PLUGIN);
    }
  }

  private static boolean fromCreature(EntityDamageEvent e) {
    if (!(e instanceof EntityDamageByEntityEvent byEntity)) {
      return false;
    }
    EntityRef damager = byEntity.damager();
    if (damager instanceof ProjectileRef projectile) {
      damager = projectile.shooter();
    }
    return damager instanceof LivingRef && !(damager instanceof PlayerRef);
  }

  private boolean swarmed(PlayerRef player) {
    int monsters = 0;
    for (EntityRef near : player.nearbyEntities(HOP_REACH, HOP_HEIGHT, HOP_REACH)) {
      if (near instanceof LivingRef living && !living.isDead() && near.has(EntityTrait.MONSTER)
          && ++monsters >= getConfig().swarmCount) {
        return true;
      }
    }
    return false;
  }

  private static boolean nearSpawn(Loc to) {
    Loc spawn = to.world().spawnLocation();
    return spawn != null && spawn.sameWorld(to) && spawn.distanceSquared(to) <= 4D;
  }

  /** Whether the player's bed is in the same world within {@code radius} of {@code from}. */
  static boolean nearHome(@Nullable Loc bed, Loc from, double radius) {
    return bed != null && bed.sameWorld(from) && bed.distanceSquared(from) <= radius * radius;
  }

  /**
   * The nearest charted spot in {@code from}'s world within {@code reach} across. Nothing is read at the destination
   * before the teleport; the Nether is skipped because a charted spot may sit under its ceiling.
   */
  static @Nullable Loc nearestFound(List<Charted> spots, Loc from, int reach) {
    WorldRef world = from.world();
    if (world == null || world.environment() == Environment.NETHER) {
      return null;
    }
    Charted best = null;
    double bestSquared = (double) reach * reach;
    for (Charted spot : spots) {
      double squared = horizontalSquared(spot, from.x(), from.z());
      if (spot.world().equals(world.uid()) && squared <= bestSquared) {
        best = spot;
        bestSquared = squared;
      }
    }
    return best == null ? null : new Loc(world, best.x(), best.y(), best.z());
  }

  private static double horizontalSquared(Charted spot, double x, double z) {
    double dx = spot.x() - x;
    double dz = spot.z() - z;
    return (dx * dx) + (dz * dz);
  }

  private List<Charted> charted(PlayerRef player) {
    return charted.computeIfAbsent(player.uuid(), (UUID id) -> {
      Adaptation<?> ability = ability();
      return decode(ability == null ? null : ability.getStorageString(player, CHARTED_KEY, null));
    });
  }

  /** The mutation ability this signature fills; its storage keeps the charted spots across sessions. */
  private @Nullable Adaptation<?> ability() {
    MutationSlot slot = getSlot();
    return AdaptApi.content().adaptation(slot.pair().child(slot.adaptationKey())).orElse(null);
  }

  private static String encode(List<Charted> spots) {
    StringBuilder out = new StringBuilder();
    for (Charted spot : spots) {
      if (!out.isEmpty()) {
        out.append(';');
      }
      out.append(spot.world()).append(',').append(spot.x()).append(',').append(spot.y()).append(',').append(spot.z());
    }
    return out.toString();
  }

  private static List<Charted> decode(@Nullable String stored) {
    List<Charted> spots = new ArrayList<>();
    if (stored == null || stored.isBlank()) {
      return spots;
    }
    for (String entry : stored.split(";")) {
      String[] parts = entry.split(",");
      if (parts.length != 4) {
        continue;
      }
      try {
        spots.add(new Charted(UUID.fromString(parts[0]), Double.parseDouble(parts[1]), Double.parseDouble(parts[2]),
            Double.parseDouble(parts[3])));
      } catch (IllegalArgumentException ignored) {
        // A damaged entry is dropped; the rest of the chart still counts.
      }
    }
    return spots;
  }

  int reach(int level) {
    return Math.max(1, byLevel(getConfig().reachByLevel, level));
  }

  /** A killing hit: when, whether a creature dealt it, and whether a monster pack stood within Void Skin's hop. */
  private record Lethal(long at, boolean fromCreature, boolean swarmed) {
  }

  /** A spot the player stood on inside a structure. */
  record Charted(UUID world, double x, double y, double z) {
  }

  @ConfigDescription("Chart a structure with a book. Find it again by compass or escape to it when Void Skin saves you from a swarm.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest charted spot used at levels 1, 2 and 3, in blocks.", impact = "Higher values reach structures farther away.")
    int[] reachByLevel = {300, 600, 1000};
    @ConfigDoc(value = "How soon after the lethal hit the save blink is caught, in milliseconds.", impact = "Higher values tolerate slower teleports.")
    long windowMillis = 1000L;
    @ConfigDoc(value = "Monsters within Void Skin's hop reach that make a creature's killing blow count as a swarm.", impact = "Higher values keep the local hop in more fights.")
    int swarmCount = 3;
    @ConfigDoc(value = "Distance from your bed inside which saves keep Void Skin's local hop, in blocks.", impact = "Higher values keep home fights local over a wider area.")
    double homeRadius = 96D;
    @ConfigDoc(value = "How many charted spots are remembered; the oldest go first.", impact = "Higher values remember more refuges.")
    int chartedCap = 16;
  }
}
