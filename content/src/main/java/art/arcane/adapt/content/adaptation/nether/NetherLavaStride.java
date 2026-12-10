package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** The lava stride Lava Walker runs: a push across the lava surface paid for with hunger. */
public final class NetherLavaStride {
  private static final Id LAVA = Id.minecraft("lava");
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final String HUNGRY = "adapt.nether.lava_walker.hungry";
  private static final long HUNGRY_GAP_MILLIS = 10_000L;
  private static final Map<UUID, Long> HUNGRY_AT = new ConcurrentHashMap<>();

  private NetherLavaStride() {
  }

  /** Whether the player can be pushed at all: on foot, not flying, and with food left. */
  public static boolean canStride(PlayerRef p) {
    return onFoot(p) && p.foodLevel() > 0;
  }

  /** Tells the player above the hotbar that lava no longer holds or spares them for want of food, at most every 10 s. */
  public static void hungry(PlayerRef p) {
    long now = System.currentTimeMillis();
    Long last = HUNGRY_AT.get(p.uuid());
    if (last != null && now - last < HUNGRY_GAP_MILLIS) {
      return;
    }
    HUNGRY_AT.put(p.uuid(), now);
    HudStatus.show(p, TextFormat.GRAY + Text.key(HUNGRY).resolve(p));
  }

  public static void forget(UUID player) {
    HUNGRY_AT.remove(player);
  }

  /** Whether the player is on foot: not flying, gliding or riding. */
  public static boolean onFoot(PlayerRef p) {
    return !p.isFlying() && !p.isGliding() && p.vehicle() == null;
  }

  public static boolean onLava(PlayerRef p) {
    Loc at = p.location();
    return p.world().blockAt(at).type().equals(LAVA) || p.world().blockAt(at.add(0, -1, 0)).type().equals(LAVA);
  }

  /** Pushes the player along their look direction, shields them from the lava and takes the hunger cost. */
  public static void stride(Adaptation<?> owner, PlayerRef p, double stride, int hungerCost, int fireResistTicks) {
    Vec3 velocity = p.velocity();
    Vec3 dir = horizontalStride(p.location().yaw(), stride);
    p.setVelocity(new Vec3(dir.x(), Math.max(0.16, velocity.y()), dir.z()));
    p.setFallDistance(0);
    p.setFireTicks(0);
    boolean hadFireResistance = p.hasEffect(FIRE_RESISTANCE);
    p.addEffect(EffectInstance.of(FIRE_RESISTANCE, fireResistTicks, 0).withParticles(false).withIcon(false));
    p.setFoodLevel(Math.max(0, p.foodLevel() - hungerCost));
    NetherLavaWalker.strideFx(owner, p, dir, hadFireResistance);
  }

  /** The facing flattened to the ground and scaled to the stride; looking straight up or down keeps the facing. */
  private static Vec3 horizontalStride(float yaw, double stride) {
    Vec3 facing = Vec3.fromRotation(yaw, 0F);
    return new Vec3(facing.x() * stride, 0D, facing.z() * stride);
  }
}
