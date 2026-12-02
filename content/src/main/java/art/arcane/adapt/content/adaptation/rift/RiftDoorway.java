package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * A rift doorway that exists at both ends while it is open: an anchor holds each end through chunk reloads, the
 * channel fills the near end's ring, then a field at each end stands open. Whoever walks into the near end comes out
 * of the far one; the caster's own crossing is handed back so the ability can settle its cost.
 */
public final class RiftDoorway {
  private static final Rgb CHANNEL_TINT = new Rgb(120, 60, 200);
  private static final double RADIUS = 0.9D;
  private static final double HEIGHT = 2.2D;
  private static final Map<UUID, RiftDoorway> BY_CASTER = new ConcurrentHashMap<>();
  private static final List<Consumer<RiftDoorway>> STAND_LISTENERS = new CopyOnWriteArrayList<>();
  private static final Map<Id, Carry> CARRIES = new ConcurrentHashMap<>();

  private final UUID id = UUID.randomUUID();
  private final PlayerRef caster;
  private final Loc near;
  private final Loc far;
  private final Predicate<EntityRef> follower;
  private final Consumer<PlayerRef> casterCrossed;
  private final Runnable expired;
  private final BooleanSupplier settle;
  private final Set<UUID> crossed = ConcurrentHashMap.newKeySet();
  private final List<Anchor> anchors = new ArrayList<>();
  private final List<Field> fields = new ArrayList<>();
  private final Set<UUID> invited = ConcurrentHashMap.newKeySet();
  private final AtomicBoolean closed = new AtomicBoolean();
  private final AtomicInteger channel = new AtomicInteger();
  private volatile int openTicks;
  private volatile int channelTicks;
  private final long placedAt = System.currentTimeMillis();
  private volatile @Nullable Rgb rim;
  private volatile boolean standing;
  private volatile boolean casterThrough;

  private RiftDoorway(PlayerRef caster, Loc near, Loc far, Predicate<EntityRef> follower,
                      Consumer<PlayerRef> casterCrossed, Runnable expired, BooleanSupplier settle) {
    this.caster = caster;
    this.near = near;
    this.far = far;
    this.follower = follower;
    this.casterCrossed = casterCrossed;
    this.expired = expired;
    this.settle = settle;
  }

  /** Decides whether a rider's vehicle crosses with them still seated. */
  @FunctionalInterface
  public interface Carry {
    boolean carries(PlayerRef rider, EntityRef vehicle, Loc destination);
  }

  /** Sets the rule {@code owner} keeps under which a caster's vehicle goes through a doorway with the caster seated. */
  public static void carry(Id owner, Carry rule) {
    CARRIES.put(owner, rule);
  }

  /**
   * Takes a caster who walked through a doorway to {@code destination}: the vehicle they ride goes along with them
   * still seated when a carry rule accepts it, otherwise the caster goes alone.
   */
  public static CompletableFuture<Boolean> move(PlayerRef caster, Loc destination) {
    EntityRef vehicle = caster.vehicle();
    if (vehicle != null && carried(caster, vehicle, destination)) {
      return vehicle.teleport(destination, TeleportCause.PLUGIN, true);
    }
    return caster.teleport(destination, TeleportCause.PLUGIN);
  }

  private static boolean carried(PlayerRef rider, EntityRef vehicle, Loc destination) {
    for (Carry rule : CARRIES.values()) {
      if (rule.carries(rider, vehicle, destination)) {
        return true;
      }
    }
    return false;
  }

  /** Whether doorways can stand here: fields to walk through and anchors to hold the ends. */
  public static boolean available() {
    return FieldPort.current().available() && AnchorPort.current().available();
  }

  /** As the full {@link #open}, for a doorway that costs nothing when others cross it. */
  public static RiftDoorway open(PlayerRef caster, Loc near, Loc far, int channelTicks, int openTicks,
                                 Predicate<EntityRef> follower, Consumer<PlayerRef> casterCrossed,
                                 Runnable expired) {
    return open(caster, near, far, channelTicks, openTicks, follower, casterCrossed, expired, () -> true);
  }

  /**
   * Starts a doorway from {@code near} to {@code far}: a channel of {@code channelTicks}, then {@code openTicks} open.
   * {@code follower} says who besides the caster may follow; {@code expired} runs when it closes without the caster
   * having crossed. {@code settle} runs on the caster's thread before each follower crosses and must pay the trip's
   * cost if it is not paid yet; false turns the follower away. Null when the doorway could not be placed.
   */
  public static RiftDoorway open(PlayerRef caster, Loc near, Loc far, int channelTicks, int openTicks,
                                 Predicate<EntityRef> follower, Consumer<PlayerRef> casterCrossed,
                                 Runnable expired, BooleanSupplier settle) {
    if (!available()) {
      return null;
    }
    RiftDoorway doorway = new RiftDoorway(caster, near, far, follower, casterCrossed, expired, settle);
    doorway.openTicks = openTicks;
    doorway.channelTicks = Math.max(1, channelTicks);
    if (!doorway.anchor("near", near, channelTicks + openTicks) || !doorway.anchor("far", far, channelTicks + openTicks)) {
      doorway.close();
      return null;
    }
    doorway.edgeTint(channelTicks);
    if (!doorway.scheduleStand(channelTicks)) {
      doorway.close();
      return null;
    }
    RiftDoorway previous = BY_CASTER.put(caster.uuid(), doorway);
    if (previous != null && previous != doorway) {
      previous.close();
    }
    return doorway;
  }

  /** The caster's doorway that is channelling or standing now. */
  public static Optional<RiftDoorway> of(PlayerRef caster) {
    RiftDoorway doorway = BY_CASTER.get(caster.uuid());
    return doorway == null || doorway.closed.get() ? Optional.empty() : Optional.of(doorway);
  }

  /**
   * Cuts the caster's channel so the doorway stands {@code channelTicks} from now. False when the caster has no
   * channelling doorway or it would stand sooner already.
   */
  public static boolean shorten(PlayerRef caster, int channelTicks) {
    return of(caster).map((RiftDoorway doorway) -> doorway.cut(channelTicks)).orElse(false);
  }

  /** Runs {@code listener} each time any doorway stands open, on the near end's thread. */
  public static Subscription onStand(Consumer<RiftDoorway> listener) {
    STAND_LISTENERS.add(listener);
    return () -> STAND_LISTENERS.remove(listener);
  }

  public PlayerRef caster() {
    return caster;
  }

  public Loc near() {
    return near;
  }

  public Loc far() {
    return far;
  }

  public boolean standing() {
    return standing && !closed.get();
  }

  /**
   * Decorates both ends; the gate cue reads the colour {@code rim}, such as a flame or clock rim. The ends keep their
   * own args.
   */
  public void decorate(FxArgs args) {
    Rgb colour = args.color("rim", null);
    if (colour != null) {
      rim = colour;
      refreshAnchors();
    }
  }

  /** Whether {@code entity} has come out of the far end. */
  public boolean crossed(UUID entity) {
    return crossed.contains(entity);
  }

  /**
   * Walks {@code mob} into the near end, past the follower check, so it comes out of the far end behind the caster.
   * False when the doorway is not standing or no path reaches it.
   */
  public boolean follow(MobRef mob, double speed) {
    if (!standing()) {
      return false;
    }
    invited.add(mob.uuid());
    return mob.pathTo(near, speed);
  }

  private boolean cut(int channelTicks) {
    if (closed.get() || standing) {
      return false;
    }
    int left = Math.max(1, channelTicks);
    this.channelTicks = Math.max(1, elapsedTicks() + left);
    refreshAnchors();
    ScreenPort.current().stop(caster, AdaptIds.ScreenEffects.SCREEN_EDGE_TINT);
    edgeTint(left);
    return scheduleStand(left);
  }

  private int elapsedTicks() {
    return (int) ((System.currentTimeMillis() - placedAt) / 50L);
  }

  private void edgeTint(int ticks) {
    ScreenPort.current().play(caster, new ScreenFx(AdaptIds.ScreenEffects.SCREEN_EDGE_TINT, 0.55F, 5,
        Math.max(1, ticks - 10), 5, CHANNEL_TINT));
  }

  /**
   * The gate cue's args for one end: {@code ticks} left in the phase it is in, the whole {@code channel} length (it
   * shrinks when the channel is cut), {@code open} once it stands, and the {@code rim} colour when decorated.
   */
  private FxArgs endArgs(String end) {
    boolean open = standing;
    int ticks = open ? openTicks : Math.max(1, channelTicks - elapsedTicks());
    FxArgs.Builder args = FxArgs.builder().text("end", end).vector("to", (end.equals("near") ? far : near).position())
        .integer("ticks", ticks).integer("channel", channelTicks).flag("open", open)
        .vector("direction", caster.location().direction().withY(0D));
    Rgb colour = rim;
    if (colour != null) {
      args.color("rim", colour);
    }
    return args.build();
  }

  private void refreshAnchors() {
    for (int i = 0; i < anchors.size(); i++) {
      anchors.get(i).update(endArgs(i == 0 ? "near" : "far"));
    }
  }

  private boolean scheduleStand(int channelTicks) {
    int generation = channel.incrementAndGet();
    return AdaptApi.scheduler().runAt(near, () -> {
      if (channel.get() == generation) {
        stand(openTicks);
      }
    }, Math.max(1, channelTicks));
  }

  /** Shuts both ends now; the caster's expiry does not run. */
  public void close() {
    if (!closed.compareAndSet(false, true)) {
      return;
    }
    BY_CASTER.remove(caster.uuid(), this);
    for (Field field : fields) {
      field.close();
    }
    for (Anchor anchor : anchors) {
      anchor.remove();
    }
    fields.clear();
    anchors.clear();
    invited.clear();
  }

  private boolean anchor(String end, Loc at, int ticks) {
    FxArgs args = endArgs(end);
    AnchorSpec spec = new AnchorSpec(RiftCues.ANCHOR_CHANNEL, id + ":" + end, new FxCue(RiftCues.GATE, args), ticks,
        false);
    return AnchorPort.current().place(at, spec).map((Anchor anchor) -> anchors.add(anchor)).orElse(false);
  }

  private void stand(int openTicks) {
    if (standing || closed.get() || !caster.isOnline()) {
      expire();
      return;
    }
    Field nearEnd = FieldPort.current().open(near, spec(openTicks, true)).orElse(null);
    Field farEnd = FieldPort.current().open(far, spec(openTicks, false)).orElse(null);
    if (nearEnd == null || farEnd == null) {
      if (nearEnd != null) {
        nearEnd.close();
      }
      if (farEnd != null) {
        farEnd.close();
      }
      expire();
      return;
    }
    fields.add(nearEnd);
    fields.add(farEnd);
    standing = true;
    refreshAnchors();
    if (!AdaptApi.scheduler().runAt(near, this::expire, Math.max(1, openTicks))) {
      expire();
      return;
    }
    for (Consumer<RiftDoorway> listener : STAND_LISTENERS) {
      listener.accept(this);
    }
  }

  private FieldSpec spec(int openTicks, boolean entrance) {
    FieldSpec.Builder builder = FieldSpec.builder(AdaptIds.EntityStyles.RIFT_GATE, RADIUS)
        .shape(FieldSpec.Shape.CYLINDER, HEIGHT)
        .lifetimeTicks(openTicks)
        .owner(caster)
        .args(FxArgs.builder().flag("entrance", entrance).vector("to", (entrance ? far : near).position()).number("alpha", 0D)
            .build());
    return entrance ? builder.onEnter((Field field, EntityRef entity) -> cross(entity)).build() : builder.build();
  }

  private void cross(EntityRef entity) {
    if (closed.get() || !crossed.add(entity.uuid())) {
      return;
    }
    if (entity.uuid().equals(caster.uuid())) {
      casterThrough = true;
      AdaptApi.scheduler().runEntity(caster, () -> casterCrossed.accept(caster));
      return;
    }
    if (riddenByCaster(entity)) {
      return;
    }
    if (!(entity instanceof LivingRef) || (!invited.contains(entity.uuid()) && !follower.test(entity))) {
      crossed.remove(entity.uuid());
      return;
    }
    Vec3 offset = entity.location().position().subtract(near.position()).withY(0D);
    Loc exit = far.add(offset.x(), 0D, offset.z());
    boolean scheduled = AdaptApi.scheduler().runEntity(caster, () -> {
      if (!settle.getAsBoolean()) {
        crossed.remove(entity.uuid());
        return;
      }
      AdaptApi.scheduler().runEntity(entity, () -> entity.teleport(exit, TeleportCause.PLUGIN, true));
    });
    if (!scheduled) {
      crossed.remove(entity.uuid());
    }
  }

  private boolean riddenByCaster(EntityRef entity) {
    for (EntityRef passenger : entity.passengers()) {
      if (passenger.uuid().equals(caster.uuid())) {
        return carried(caster, entity, far);
      }
    }
    return false;
  }

  private void expire() {
    boolean through = casterThrough;
    if (closed.get()) {
      return;
    }
    close();
    if (!through) {
      expired.run();
    }
  }
}
