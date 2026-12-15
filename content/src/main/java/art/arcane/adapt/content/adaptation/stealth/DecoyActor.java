package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/** The visible body and its hitbox share a stride, a gaze and one active hand. Driven on the anchor's thread. */
public final class DecoyActor {
  private static final Id WATER = Id.minecraft("water");
  private static final Id SHIELD = Id.minecraft("shield");
  private static final int GUARD_TICKS = 16;
  private final EntityRef anchor;
  private final @Nullable PacketPlayerDecoy packet;
  private final @Nullable Decoy registered;
  private final Map<Hand, ItemRef> original = new EnumMap<>(Hand.class);
  private final Map<Hand, Id> overrides = new EnumMap<>(Hand.class);
  private final double eyeHeight;
  private final double side;
  private DecoySpec.Pose pose;
  private Loc home;
  private float yaw;
  private float pitch;
  private int age;
  private int nextStep;
  private int stepUntil;
  private int staggerUntil;
  private int routeUntil;
  private Vec3 stride;
  private Loc focus;
  private UUID target;
  private int focusUntil;
  private int committedUntil;
  private Hand using;
  private int useUntil;
  private boolean guarding;

  DecoyActor(PlayerRef owner, EntityRef anchor, @Nullable PacketPlayerDecoy packet, @Nullable Decoy registered,
             DecoySpec spec, Loc at, double eyeHeight) {
    this.anchor = anchor;
    this.packet = packet;
    this.registered = registered;
    this.eyeHeight = eyeHeight;
    this.pose = spec.pose();
    home = at;
    yaw = at.yaw();
    pitch = at.pitch();
    side = (anchor.uuid().getLeastSignificantBits() & 1L) == 0L ? 1D : -1D;
    for (Hand hand : Hand.values()) {
      original.put(hand, owner.inventory().hand(hand).copy());
    }
    // Finish the step the player was taking, even when nobody has acquired the decoy yet.
    Vec3 motion = owner.velocity().withY(0D);
    stride = motion.lengthSquared() > 0.0025D ? motion.normalize().multiply(0.16D)
        : Vec3.fromRotation(yaw, 0F).multiply(0.105D);
    stepUntil = 9;
    nextStep = 26;
  }

  public void pose(DecoySpec.Pose pose) {
    this.pose = pose;
    if (registered != null) {
      registered.pose(pose);
    }
  }

  /** A recorded path owns the position until the next sample. */
  public void replay(Loc to, int ticks) {
    routeUntil = age + Math.max(1, ticks);
    home = to;
    yaw = to.yaw();
    pitch = to.pitch();
    stepUntil = age;
  }

  public void hold(Hand hand, @Nullable Id item) {
    Id before = held(hand);
    if (item == null) {
      overrides.remove(hand);
    } else {
      overrides.put(hand, item);
    }
    if (before.equals(held(hand))) {
      return;
    }
    if (using == hand) {
      release();
    }
    if (registered != null) {
      registered.hold(hand, item);
      return;
    }
    ItemRef stack = item == null ? original.get(hand) : AdaptApi.platform().host().items().create(item);
    if (packet != null) {
      packet.hold(hand, stack);
    } else if (anchor instanceof LivingRef stand) {
      stand.setEquipment(hand.slot(), stack);
    }
  }

  private Id held(Hand hand) {
    return overrides.getOrDefault(hand, original.get(hand).type());
  }

  public void use(Hand hand, int ticks) {
    if (using != null && using != hand) {
      release();
    }
    using = hand;
    useUntil = age + ticks;
    guarding = SHIELD.equals(held(hand));
    if (packet != null) {
      packet.use(hand);
    } else if (registered != null) {
      registered.useItem(hand, ticks);
    }
  }

  public boolean using(Hand hand, Id item) {
    return using == hand && held(hand).equals(item);
  }

  public void release() {
    if (using != null) {
      using = null;
      guarding = false;
      if (packet != null) {
        packet.use(null);
      } else if (registered != null) {
        registered.stopUsingItem();
      }
    }
  }

  public void swing(Hand hand) {
    release();
    staggerUntil = age + 5;
    if (packet != null) {
      packet.swing(hand);
    } else if (registered != null) {
      registered.swing(hand);
    } else if (anchor instanceof LivingRef stand) {
      stand.swingHand(hand);
    }
  }

  /** Shielded Decoy can supply a shield even when the player did not bring one. */
  public void equipShield() {
    if (shieldHand() == null) {
      hold(Hand.OFF_HAND, SHIELD);
    }
  }

  private @Nullable Hand shieldHand() {
    if (SHIELD.equals(held(Hand.OFF_HAND))) {
      return Hand.OFF_HAND;
    }
    return SHIELD.equals(held(Hand.MAIN_HAND)) ? Hand.MAIN_HAND : null;
  }

  /** Brace against a threat in front. A blow from behind turns the body for the next hit. */
  public boolean block(Loc attacker) {
    Loc feet = anchor.location();
    if (!feet.sameWorld(attacker)) {
      return false;
    }
    equipShield();
    aim(attacker, 10);
    if (!faces(yaw, attacker.position().subtract(feet.position()))) {
      return false;
    }
    use(shieldHand(), GUARD_TICKS);
    return true;
  }

  /** Only hits from the front meet the raised shield. */
  boolean blocks(Loc from) {
    Loc feet = anchor.location();
    return guarding && feet.sameWorld(from) && faces(yaw, from.position().subtract(feet.position()));
  }

  static boolean faces(float yaw, Vec3 toSource) {
    return Vec3.fromRotation(yaw, 0F).dot(toSource.withY(0D)) > 1.0E-5D;
  }

  void flinch(Loc source, Vec3 push) {
    aim(source.add(0D, eyeHeight, 0D), 8);
    staggerUntil = age + 5;
    if (packet != null) {
      packet.hitFrom(source);
    }
    if (mobile() && registered == null) {
      anchor.setVelocity(push);
    }
  }

  /** Prefer the closer hunter. A shot already being lined up keeps its target. */
  void notice(UUID hunter, Loc eyes) {
    Loc here = anchor.location();
    if (!here.sameWorld(eyes)) {
      return;
    }
    if (age < committedUntil) {
      if (hunter.equals(target)) {
        focus = eyes;
      }
      return;
    }
    if (focus == null || age >= focusUntil || hunter.equals(target) || !here.sameWorld(focus)
        || here.distanceSquared(eyes) + 0.5D < here.distanceSquared(focus)) {
      target = hunter;
      focus = eyes;
      focusUntil = age + 12;
    }
  }

  public void track(LivingRef mark, int ticks) {
    aim(mark.eyeLocation(), ticks);
    target = mark.uuid();
  }

  public void aim(Loc eyes, int ticks) {
    target = null;
    focus = eyes;
    committedUntil = age + ticks;
    focusUntil = committedUntil + 4;
  }

  private boolean mobile() {
    return pose == DecoySpec.Pose.STANDING || pose == DecoySpec.Pose.CROUCHING;
  }

  Loc tick(Loc feet) {
    age++;
    if (age >= useUntil) {
      release();
    }
    if (!mobile() || age <= routeUntil) {
      return feet.withRotation(yaw, pitch);
    }
    if (!home.sameWorld(feet) || home.distanceSquared(feet) > 9D) {
      home = feet;
      stepUntil = age;
    }
    if (age >= focusUntil || !feet.sameWorld(focus)) {
      focus = null;
    }
    Vec3 toward = focus == null ? Vec3.ZERO : focus.position().subtract(feet.add(0D, eyeHeight, 0D).position());
    Vec3 flat = toward.withY(0D);
    if (flat.lengthSquared() > 0.01D) {
      yaw = turn(yaw, (float) Math.toDegrees(Math.atan2(-flat.x(), flat.z())), 28F);
      pitch = turn(pitch, (float) -Math.toDegrees(Math.atan2(toward.y(), flat.length())), 14F);
      Hand shield = shieldHand();
      if (shield != null && age >= staggerUntil && (using == null || guarding && useUntil - age < 5)
          && faces(yaw, flat) && toward.lengthSquared() <= 64D) {
        use(shield, GUARD_TICKS);
      }
    }
    if (age >= nextStep) {
      // Short changes of footing with a pause between them. Do not orbit the target or follow the hidden owner.
      Vec3 forward = Vec3.fromRotation(yaw, 0F);
      Vec3 across = new Vec3(-forward.z(), 0D, forward.x());
      double gap = flat.length();
      double advance = focus == null ? 0D : gap > 3D ? 0.075D : gap < 1.5D ? -0.07D : 0D;
      stride = across.multiply(side * (age < 55 ? 0.085D : -0.07D)).add(forward.multiply(advance));
      if (feet.add(stride.multiply(8D)).distanceSquared(home) > 3.24D) {
        stride = home.position().subtract(feet.position()).withY(0D).multiply(0.07D);
      }
      stepUntil = age + (focus == null ? 6 : 9);
      nextStep = age + (focus == null ? 43 : 26);
    }
    Vec3 walk = Vec3.ZERO;
    if (age < stepUntil && age >= staggerUntil && (anchor.isOnGround() || anchor.isInWater())) {
      Vec3 step = using == null ? stride : stride.multiply(0.65D);
      if (safeStep(feet, step)) {
        walk = step;
      } else {
        stepUntil = age;
      }
    }
    if (registered != null) {
      registered.steer(walk, yaw, pitch);
    } else if (walk.lengthSquared() > 0D) {
      anchor.setVelocity(walk.withY(anchor.velocity().y()));
    }
    return feet.withRotation(yaw, pitch);
  }

  static float turn(float from, float to, float limit) {
    float delta = (to - from) % 360F;
    if (delta > 180F) {
      delta -= 360F;
    } else if (delta < -180F) {
      delta += 360F;
    }
    return from + Math.max(-limit, Math.min(limit, delta));
  }

  // Look ahead by the width of a player plus a tick of drift. The server still resolves actual collisions.
  static boolean safeStep(Loc feet, Vec3 step) {
    if (step.lengthSquared() < 1.0E-6D) {
      return false;
    }
    Loc next = feet.add(step.normalize().multiply(0.38D)).add(step.multiply(2D));
    if (!next.world().isChunkLoaded(next.chunkX(), next.chunkZ())
        || AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(next)) {
      return false;
    }
    BlockRef floor = next.world().blockAt(next.add(0D, -0.15D, 0D));
    BlockRef legs = next.world().blockAt(next.add(0D, 0.1D, 0D));
    BlockRef head = next.world().blockAt(next.add(0D, 1.75D, 0D));
    if (!floor.isSolid() || !legs.isPassable() || !head.isPassable()) {
      return false;
    }
    if (!legs.isLiquid() && !head.isLiquid()) {
      return true;
    }
    // A submerged double can wade along the bottom, but will never walk into a pool from shore.
    return WATER.equals(legs.type()) && (!head.isLiquid() || WATER.equals(head.type()))
        && WATER.equals(feet.world().blockAt(feet.add(0D, 0.1D, 0D)).type());
  }
}
