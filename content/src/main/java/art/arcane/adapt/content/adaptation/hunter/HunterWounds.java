package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.platform.PlatformHost;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Wounded prey and the private blood trail each one draws for its hunter, kept per owning adaptation. */
public final class HunterWounds {
  private static final Id TRAIL_BLOCK = Id.minecraft("red_stained_glass");
  private static final Id DROP_BLOCK = Id.minecraft("nether_wart_block");
  private static final double DROP_LIFT = 0.02D;
  private static final double DROP_SPACING_SQUARED = 0.55D * 0.55D;
  private static final double DROP_SIZE = 0.09D;
  private static final double DROP_HEIGHT = 0.03D;
  private static final int DROP_SLOTS = 64;
  private final Adaptation<?> owner;
  private final Consumer<PlayerRef> onFollowed;
  private final Map<UUID, Wound> wounds = new ConcurrentHashMap<>();
  private volatile Tracking tracking;

  public HunterWounds(Adaptation<?> owner, Consumer<PlayerRef> onFollowed) {
    this.owner = owner;
    this.onFollowed = onFollowed;
  }

  /** {@code lingerTicks} is how long each blood drop stays where it fell on a client that draws marks. */
  public record Style(double thickness, int displayDurationTicks, int lingerTicks) {
    /** Drops linger nine segment lengths. */
    public Style(double thickness, int displayDurationTicks) {
      this(thickness, displayDurationTicks, displayDurationTicks * 9);
    }
  }

  /** Rules for the bonus a hunter builds by following a trail, and where its readout goes. */
  interface Tracking {
    HunterTrack.Rules rules(PlayerRef hunter);

    /** The hunter's best bonus across their trails, as a fraction of damage, with its cap. */
    void show(PlayerRef hunter, double bonus, double max);
  }

  /** Turns on the tracking bonus for these trails. */
  void tracking(Tracking tracking) {
    this.tracking = tracking;
  }

  /** Spends the bonus {@code hunter} built on {@code preyId}'s trail, as a fraction of damage; 0 without one. */
  double consumeBonus(PlayerRef hunter, UUID preyId) {
    Tracking rules = tracking;
    Wound wound = wounds.get(preyId);
    if (rules == null || wound == null || !wound.hunterId.equals(hunter.uuid())) {
      return 0D;
    }
    long now = System.currentTimeMillis();
    HunterTrack.Rules current = rules.rules(hunter);
    double spent = wound.track.consume(now, current);
    if (spent > 0D) {
      rules.show(hunter, bestBonus(hunter.uuid(), now, current), current.max());
    }
    return spent;
  }

  private double bestBonus(UUID hunterId, long now, HunterTrack.Rules rules) {
    double best = 0D;
    for (Wound wound : wounds.values()) {
      if (wound.hunterId.equals(hunterId) && wound.expiresAt > now) {
        best = Math.max(best, wound.track.bonus(now, rules));
      }
    }
    return best;
  }

  public static boolean isWounded(double healthAfter, double maxHealth, double fraction) {
    return healthAfter > 0 && maxHealth > 0 && healthAfter <= maxHealth * fraction;
  }

  /**
   * Starts or refreshes the trail behind {@code victim}. Returns true when the wound is new to this hunter.
   */
  public boolean mark(PlayerRef hunter, LivingRef victim, long durationTicks, double range, int maxTracked) {
    long expiresAt = System.currentTimeMillis() + (durationTicks * 50L);
    Wound fresh = new Wound(hunter.uuid(), expiresAt, range, victim.world().uid());
    Wound previous = wounds.put(victim.uuid(), fresh);
    if (previous != null && previous.hunterId.equals(hunter.uuid())) {
      fresh.track.inherit(previous.track);
    }
    if (wounds.size() > Math.max(1, maxTracked)) {
      pruneOldest();
    }
    return previous == null || !previous.hunterId.equals(hunter.uuid());
  }

  public boolean isEmpty() {
    return wounds.isEmpty();
  }

  public void tick(int maxTracked, Style style) {
    long now = System.currentTimeMillis();
    int processed = 0;
    int limit = Math.max(1, maxTracked);
    Iterator<Map.Entry<UUID, Wound>> iterator = wounds.entrySet().iterator();
    while (iterator.hasNext() && processed < limit) {
      Map.Entry<UUID, Wound> entry = iterator.next();
      Wound wound = entry.getValue();
      if (wound.expiresAt <= now) {
        iterator.remove();
        continue;
      }
      processed++;
      render(entry.getKey(), wound, style);
    }
  }

  /** Whether {@code preyId} carries a live trail drawn for {@code hunterId}. */
  public boolean trails(UUID hunterId, UUID preyId) {
    Wound wound = wounds.get(preyId);
    return wound != null && wound.hunterId.equals(hunterId) && wound.expiresAt > System.currentTimeMillis();
  }

  /** The nearest live prey whose trail {@code hunter} can see, or null. */
  public EntityRef nearestPrey(PlayerRef hunter) {
    PlatformHost host = AdaptApi.platform().host();
    Loc at = hunter.location();
    long now = System.currentTimeMillis();
    EntityRef best = null;
    double bestSquared = Double.MAX_VALUE;
    for (Map.Entry<UUID, Wound> entry : wounds.entrySet()) {
      Wound wound = entry.getValue();
      if (!wound.hunterId.equals(hunter.uuid()) || wound.expiresAt <= now || !hunter.world().uid().equals(wound.worldId)) {
        continue;
      }
      EntityRef prey = host.entity(entry.getKey());
      if (prey == null || !prey.isValid() || prey.isDead()) {
        continue;
      }
      double squared = at.distanceSquared(prey.location());
      if (squared <= wound.range * wound.range && squared < bestSquared) {
        best = prey;
        bestSquared = squared;
      }
    }
    return best;
  }

  public void forget(UUID playerId) {
    wounds.entrySet().removeIf((Map.Entry<UUID, Wound> entry) -> entry.getValue().hunterId.equals(playerId));
    displays().clearViewer(owner.getId().toString(), playerId);
  }

  public void clear() {
    wounds.clear();
    displays().clearChannel(owner.getId().toString());
  }

  private void pruneOldest() {
    UUID oldestKey = null;
    long oldestExpiry = Long.MAX_VALUE;
    for (Map.Entry<UUID, Wound> entry : wounds.entrySet()) {
      if (entry.getValue().expiresAt < oldestExpiry) {
        oldestExpiry = entry.getValue().expiresAt;
        oldestKey = entry.getKey();
      }
    }
    if (oldestKey != null) {
      wounds.remove(oldestKey);
    }
  }

  private void render(UUID entityId, Wound wound, Style style) {
    PlatformHost host = AdaptApi.platform().host();
    EntityRef mob = host.entity(entityId);
    PlayerRef hunter = host.player(wound.hunterId);
    if (mob == null || hunter == null) {
      wounds.remove(entityId);
      return;
    }

    AdaptApi.scheduler().runEntity(mob, () -> {
      if (!mob.isValid()) {
        wounds.remove(entityId);
        return;
      }
      boolean drops = MarkPort.current().renders(hunter);
      Loc feet = mob.location();
      Loc current = drops ? feet : feet.add(0, mob.height() * 0.35D, 0);
      boolean grounded = mob.isOnGround();
      AdaptApi.scheduler().runEntity(hunter, () -> emitTrail(hunter, entityId, wound, feet, current, grounded, style));
    });
  }

  private void emitTrail(PlayerRef hunter, UUID entityId, Wound wound, Loc feet, Loc current, boolean grounded,
                         Style style) {
    if (!hunter.isOnline() || wounds.get(entityId) != wound || owner.getActiveLevel(hunter) <= 0
        || !owner.preferenceEnabled(hunter, HunterPreferences.TRAIL)) {
      return;
    }

    WorldRef hunterWorld = hunter.world();
    if (!hunterWorld.uid().equals(wound.worldId) || current.world() == null || !hunterWorld.equals(current.world())) {
      wound.lastRender = null;
      return;
    }

    Loc hunterLocation = hunter.location();
    if (hunterLocation.distanceSquared(current) > wound.range * wound.range) {
      wound.lastRender = null;
      return;
    }

    if (!wound.followed) {
      wound.followed = true;
      onFollowed.accept(hunter);
    }

    Tracking rules = tracking;
    if (rules != null) {
      follow(hunter, wound, feet, grounded, rules);
    }

    if (MarkPort.current().renders(hunter)) {
      drip(hunter, entityId, wound, current, grounded, style);
      return;
    }

    Loc previous = wound.lastRender;
    if (previous != null && previous.world() != null && previous.world().equals(current.world())) {
      if (previous.distanceSquared(current) > 1.0E-5D) {
        displays().showLine(
            owner.getId().toString(),
            "wound-" + entityId,
            hunter,
            previous,
            current,
            AdaptApi.platform().host().items().blockState(TRAIL_BLOCK),
            owner.preference(hunter, HunterPreferences.GLOW).color(),
            style.thickness(),
            style.displayDurationTicks()
        );
      }
    }
    wound.lastRender = current;
  }

  private void follow(PlayerRef hunter, Wound wound, Loc feet, boolean grounded, Tracking rules) {
    HunterTrack.Rules current = rules.rules(hunter);
    long now = System.currentTimeMillis();
    if (grounded) {
      wound.track.drop(feet.x(), feet.y(), feet.z(), now, current);
    }
    Loc at = hunter.location();
    wound.track.follow(at.x(), at.y(), at.z(), now, current);
    rules.show(hunter, bestBonus(hunter.uuid(), now, current), current.max());
  }

  /**
   * Leaves one owner-only blood drop where the mob stands on the ground, once it has moved a drop's spacing from the
   * last. Each drop is a small solid block resting just above the surface and keeps its own key, so the trail
   * shortens from its oldest end as drops expire.
   */
  private void drip(PlayerRef hunter, UUID entityId, Wound wound, Loc at, boolean grounded, Style style) {
    Loc last = wound.lastDrop;
    if (!grounded || (last != null && last.world() != null && last.world().equals(at.world())
        && last.distanceSquared(at) < DROP_SPACING_SQUARED)) {
      return;
    }
    int slot = wound.segments++;
    double scale = 0.75D + 0.5D * scatter(entityId, slot, 0);
    double size = DROP_SIZE * scale;
    double offsetX = (scatter(entityId, slot, 1) - 0.5D) * 0.3D;
    double offsetZ = (scatter(entityId, slot, 2) - 0.5D) * 0.3D;
    Loc corner = at.add(offsetX - size / 2.0D, DROP_LIFT, offsetZ - size / 2.0D);
    MarkPort.current().solid(owner.getId().toString(), "drop-" + entityId + "-" + (slot % DROP_SLOTS), hunter, corner,
        new Vec3(size, DROP_HEIGHT, size), AdaptApi.platform().host().items().blockState(DROP_BLOCK),
        Math.max(1, style.lingerTicks()));
    wound.lastDrop = at;
  }

  /** A stable 0..1 value per wound, drop and channel, so a drop never shifts when its key is re-sent. */
  static double scatter(UUID entityId, int slot, int channel) {
    long mixed = entityId.getLeastSignificantBits() ^ (slot * 0x9E3779B97F4A7C15L) ^ (channel * 0xC2B2AE3D27D4EB4FL);
    mixed ^= mixed >>> 33;
    mixed *= 0xFF51AFD7ED558CCDL;
    mixed ^= mixed >>> 33;
    return (mixed >>> 11) / (double) (1L << 53);
  }

  private static ViewerDisplayPort displays() {
    return ViewerDisplayPort.current();
  }

  private static final class Wound {
    private final UUID hunterId;
    private final long expiresAt;
    private final double range;
    private final UUID worldId;
    private volatile Loc lastRender;
    private volatile Loc lastDrop;
    private volatile boolean followed;
    private final HunterTrack track = new HunterTrack();
    private int segments;

    private Wound(UUID hunterId, long expiresAt, double range, UUID worldId) {
      this.hunterId = hunterId;
      this.expiresAt = expiresAt;
      this.range = range;
      this.worldId = worldId;
    }
  }
}
