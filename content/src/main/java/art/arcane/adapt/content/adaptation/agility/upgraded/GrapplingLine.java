package art.arcane.adapt.content.adaptation.agility.upgraded;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.mutation.MutationTool;
import art.arcane.adapt.api.mutation.ToolUse;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.item.ToolItems;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.RayHit;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Skyrunner's grappling line: right-click a block in sight to hook it and be reeled in along an arc; right-click again
 * to let go and keep the momentum. Each grapple costs one durability and one of Skyrunner's mid-air charges.
 */
public final class GrapplingLine extends MutationTool<CustomItem.Plain> {
  public static final CustomItem.Definition<CustomItem.Plain> ITEM =
      ToolItems.plain(Id.adapt("agility/tool/grappling_line"), Id.minecraft("fishing_rod")).build();
  private static final double ARRIVAL_DISTANCE = 1.5D;
  private static final double PLAYER_RAY_SIZE = 0.3D;
  static final String OUT_OF_REACH = "adapt.tool.agility.grappling_line.out_of_reach";
  static final String BLOCKED = "adapt.tool.agility.grappling_line.blocked";
  static final String PROTECTED = "adapt.tool.agility.grappling_line.protected";
  static final String NO_CHARGES = "adapt.tool.agility.grappling_line.no_charges";

  private final Skyrunner owner;
  private final Map<UUID, Reel> reels;

  GrapplingLine(Skyrunner owner, Map<UUID, Reel> reels) {
    super(ITEM, owner, 1);
    this.owner = owner;
    this.reels = reels;
  }

  @Override
  public List<RecipeSpec> recipes() {
    return List.of(RecipeSpec.shapeless(Id.adapt("agility/tool/grappling_line"), List.of(Ingredient.of(Id.minecraft("fishing_rod")), Ingredient.of(Id.minecraft("string")),
            Ingredient.of(Id.minecraft("iron_ingot"))), create(CustomItem.Plain.INSTANCE)).withRequiredLevel(1));
  }

  @Override
  public void applyLore(CustomItem.Plain data, List<String> lines) {
    String usage = MotionGrant.live() ? "adapt.tool.agility.grappling_line.usage_held" : "adapt.tool.agility.grappling_line.usage";
    lines.add(TextFormat.GRAY + Text.key(usage).resolve());
  }

  @Override
  public void use(ToolUse use) {
    if (!use.rightClick() || MotionGrant.live()) {
      return;
    }
    PlayerRef p = use.player();
    if (release(p)) {
      return;
    }
    if (!eligible(p)) {
      return;
    }
    Aim aim = aim(p, owner.getGrappleRange(use.level()));
    if (aim.point() == null) {
      refuse(p, aim.refusal());
      return;
    }
    if (!owner.spendGrappleCharge(p)) {
      refuse(p, NO_CHARGES);
      return;
    }
    owner.damageHand(p, owner.getConfig().grappleDurabilityCost);
    start(p, aim.point(), use.level());
  }

  /** The point on the first block in sight within {@code range}, or null when nothing is hooked or it may not be. */
  Vec3 hookPoint(PlayerRef p, double range) {
    return aim(p, range).point();
  }

  private Aim aim(PlayerRef p, double range) {
    Loc eye = p.eyeLocation();
    Vec3 direction = eye.direction();
    if (direction.lengthSquared() <= 1.0E-6D) {
      return new Aim(null, OUT_OF_REACH);
    }
    direction = direction.normalize();
    BlockHit hit = eye.world().rayTraceBlockHit(eye.position(), direction, range, false);
    if (hit == null) {
      return new Aim(null, OUT_OF_REACH);
    }
    double distance = hit.position().subtract(eye.position()).length();
    RayHit blocker = eye.world().rayTraceEntityHit(eye.position(), direction, distance, PLAYER_RAY_SIZE,
        (EntityRef entity) -> entity instanceof PlayerRef other && !other.uuid().equals(p.uuid()));
    if (blocker != null) {
      return new Aim(null, BLOCKED);
    }
    return mayHook(p, hit.position(), hit.block()) ? new Aim(hit.position(), null) : new Aim(null, PROTECTED);
  }

  /** Tells the player why the line did not hook, in a few words. */
  void refuse(PlayerRef p, String reason) {
    HudStatus.show(p, owner, Text.key(reason));
  }

  /** Whether {@code p} may hook {@code block} at {@code point}: build rights, region and a protected block use. */
  boolean mayHook(PlayerRef p, Vec3 point, BlockRef block) {
    Loc at = new Loc(p.world(), point.x(), point.y(), point.z());
    return owner.canInteract(p, at) && owner.checkRegion(p, at) && ProtectionProbes.attemptBlockUse(p, block);
  }

  boolean reeling(UUID id) {
    return !reels.isEmpty() && reels.containsKey(id);
  }

  /** Lets go of the line, keeping the current momentum; false when the player was not reeling. */
  boolean release(PlayerRef p) {
    Reel reel = reels.remove(p.uuid());
    if (reel == null) {
      return false;
    }
    if (reel.task != null) {
      reel.task.cancel();
    }
    return true;
  }

  private void start(PlayerRef p, Vec3 hook, int level) {
    double speed = owner.getReelSpeed(level);
    double distance = hook.subtract(p.location().position()).length();
    int maxTicks = Math.max(4, Math.min(owner.getConfig().maxReelTicks, (int) Math.ceil(distance / speed) + 10));
    Reel reel = new Reel(p.world().uid(), hook, maxTicks);
    reels.put(p.uuid(), reel);
    TaskHandle task = AdaptApi.scheduler().repeatEntity(p, () -> pull(p, reel), 1, 1, () -> reels.remove(p.uuid(), reel));
    if (task == null) {
      reels.remove(p.uuid(), reel);
      return;
    }
    reel.task = task;
    Loc anchor = new Loc(p.world(), hook.x(), hook.y(), hook.z());
    Fx.cue(owner, p, new FxCue(AgilityMotionIds.CUE_GRAPPLE_FIRE, FxArgs.builder().vector("anchor", hook).build()),
        FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, p, (FxEmitter fx) -> {
          MotionRigs.impact(owner, anchor, 0.7D, Rgb.of(0xFFFFFF), 6, FxKind.FUNCTIONAL, p);
          fx.chord(Sounds.ENTITY_FISHING_BOBBER_THROW, 0.7F, 1.4F, Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.4F, 1.8F);
        });
    owner.grappled(p);
  }

  private void pull(PlayerRef p, Reel reel) {
    if (reels.get(p.uuid()) != reel) {
      if (reel.task != null) {
        reel.task.cancel();
      }
      return;
    }
    Vec3 toHook = reel.hook.subtract(p.location().add(0D, p.height() * 0.5D, 0D).position());
    double distance = toHook.length();
    reel.ticks++;
    if (!eligible(p) || !reel.world.equals(p.world().uid()) || distance <= ARRIVAL_DISTANCE
        || reel.ticks > reel.maxTicks) {
      release(p);
      return;
    }
    double speed = owner.getReelSpeed(owner.getActiveLevel(p));
    Vec3 pull = toHook.normalize().multiply(speed);
    Vec3 current = p.velocity();
    double carry = owner.getConfig().reelMomentumCarry;
    double lift = owner.getConfig().reelArcLift * Math.min(1D, distance / 8D);
    p.setVelocity(new Vec3((current.x() * carry) + (pull.x() * (1D - carry)),
        (current.y() * carry) + (pull.y() * (1D - carry)) + lift,
        (current.z() * carry) + (pull.z() * (1D - carry))));
    p.setFallDistance(0F);
  }

  private static boolean eligible(PlayerRef p) {
    GameMode mode = p.gameMode();
    return (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) && !p.isDead() && !p.isFlying()
        && !p.isGliding() && p.vehicle() == null;
  }

  private record Aim(Vec3 point, String refusal) {
  }

  /** A running reel toward {@code hook}; {@code ticks} counts the pulls so far. */
  static final class Reel {
    private final UUID world;
    private final Vec3 hook;
    private final int maxTicks;
    private int ticks;
    private TaskHandle task;

    Reel(UUID world, Vec3 hook, int maxTicks) {
      this.world = world;
      this.hook = hook;
      this.maxTicks = maxTicks;
    }
  }
}
