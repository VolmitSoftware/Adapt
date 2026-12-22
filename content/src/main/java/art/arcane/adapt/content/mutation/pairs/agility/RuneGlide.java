package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.Experience;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Enchanting, first ability: with Skyrunner's mid-air charges spent and no wall in reach, holding sneak
 * in the air glides on runes. The fall is held slow, the body is carried along the look, no fall damage builds, and
 * every few ticks one experience point pays for it. Landing, a hit, letting go of sneak or running out of experience
 * ends it. Where kernels run the client flies the glide; elsewhere a GRAVITY modifier and server velocity do.
 */
public final class RuneGlide extends PairAbility<RuneGlide.Config> {
  private static final Id CUE = Id.adapt("agility/rune_glide");
  private static final Id CUE_FADE = Id.adapt("agility/rune_glide_fade");
  private static final String GRAVITY_SLOT = "rune-glide";
  /** The gravity modifier's own expiry, in case no end ever reaches it; the tick loop always ends it first. */
  private static final long GRAVITY_SAFETY_TICKS = 6_000L;
  private final Map<UUID, Glide> gliding = playerState();
  /** Gliders whose glide ended while sneak was still held: they let go or land before the next one. */
  private final Map<UUID, Boolean> spent = playerState();
  private final MotionGrant kernel = MotionGrant.of(AgilityMotionIds.KERNEL_RUNE_GLIDE);

  public RuneGlide(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("elytra"));
    requires(Skyrunner.ID);
    needs(PlatformNeed.partialAttribute(Attributes.GRAVITY, "vanilla clients glide on server velocity alone"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    kernel.clear(getId());
    for (UUID id : List.copyOf(gliding.keySet())) {
      PlayerRef player = AdaptApi.platform().host().player(id);
      if (player != null) {
        end(player, false);
      }
    }
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().forwardByLevel, level) * 20D, 0), 1);
    statLore(v, Format.f(getConfig().fallSpeed * 20D, 1), 2);
    statLore(v, Format.duration(byLevel(getConfig().ticksPerPointByLevel, level) * 50L, 1), 3);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    UUID id = player.uuid();
    if (gliding.containsKey(id)) {
      return;
    }
    if (player.isOnGround()) {
      spent.remove(id);
      if (MotionGrant.live() && kernel.granted(id)) {
        kernel.arm(player, false);
      }
      return;
    }
    tryStart(player, e);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking()) {
      spent.remove(player.uuid());
      if (gliding.containsKey(player.uuid())) {
        end(player, true);
      }
      return;
    }
    if (!player.isOnGround() && !gliding.containsKey(player.uuid())) {
      tryStart(player, e);
    }
  }

  private void tryStart(PlayerRef player, Object context) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    boolean ready = !spent.containsKey(player.uuid()) && ready(player);
    if (MotionGrant.live()) {
      if (kernel.level(player.uuid()) != level) {
        kernel.sync(player, getId(), tuning(level));
      }
      kernel.arm(player, ready);
    }
    if (ready && player.isSneaking() && (kernel.granted(player.uuid()) || player.velocity().y() <= 0D)) {
      fire(player, null, player.location(), false, context);
    }
  }

  /** Airborne on foot with Skyrunner's charges spent, no wall in reach and experience to pay with. */
  boolean ready(PlayerRef player) {
    if (player.isOnGround() || player.isFlying() || player.isGliding() || player.isInWater() || player.vehicle() != null
        || AgilityMoves.airCharges(player) > 0 || Experience.points(player) < getConfig().pointsPerPayment) {
      return false;
    }
    Skyrunner sky = AgilityMoves.skyrunner();
    return sky == null || sky.latch.findWall(player) == null;
  }

  private MotionTuning tuning(int level) {
    return new MotionTuning(level, Map.of("fall", getConfig().fallSpeed, "speed", byLevel(getConfig().forwardByLevel, level),
        "push", getConfig().push));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    boolean server = !kernel.granted(player.uuid());
    Glide glide = new Glide(use.level(), server);
    gliding.put(player.uuid(), glide);
    if (server) {
      AdaptAttributeService.get().applyTimed(player, getId().toString(), GRAVITY_SLOT, Attributes.GRAVITY,
          getConfig().serverGravityShare - 1D, AttributeOperation.ADD_MULTIPLIED_TOTAL, GRAVITY_SAFETY_TICKS);
    }
    glide.trail = Fx.attach(this, player, new FxCue(CUE, AgilityMoves.args(this)
        .number("speed", byLevel(getConfig().forwardByLevel, use.level())).build()), FxKind.AESTHETIC, player);
    tick(player, glide);
    return Outcome.QUIET;
  }

  private void tick(PlayerRef player, Glide glide) {
    if (gliding.get(player.uuid()) != glide) {
      return;
    }
    if (!player.isOnline() || player.isOnGround() || !player.isSneaking() || player.isFlying() || player.isGliding()
        || player.isInWater() || player.vehicle() != null || getActiveLevel(player) <= 0) {
      end(player, player.isOnline());
      return;
    }
    if (glide.ticks % byLevel(getConfig().ticksPerPointByLevel, glide.level) == 0) {
      int points = Experience.points(player);
      if (points < getConfig().pointsPerPayment) {
        end(player, true);
        return;
      }
      Experience.setPoints(player, points - getConfig().pointsPerPayment);
    }
    player.setFallDistance(0F);
    if (glide.server && glide.ticks % getConfig().serverPushTicks == 0) {
      MotionPush.velocity(player, glideVelocity(player.velocity(), player.location().direction(), glide.level));
    }
    if (!glide.trail.active() && glide.ticks % getConfig().plainTrailTicks == 0) {
      Vec3 back = player.location().direction().withY(0D).multiply(-getConfig().plainTrailBack);
      Fx.now(this, player, FxPriority.TRAIL, FxKind.AESTHETIC, player)
          .particle(Particles.ENCHANT, getConfig().plainTrailGlyphs, back.x(), 1.1D, back.z(), 0.2D, 0.05D);
    }
    glide.ticks++;
    AdaptApi.scheduler().runEntity(player, () -> tick(player, glide), 1L);
  }

  /** Fall held at the glide speed and never upward; level speed eased toward the look and held at the level's top. */
  Vec3 glideVelocity(Vec3 velocity, Vec3 look, int level) {
    Vec3 flatLook = look.withY(0D);
    Vec3 forward = flatLook.lengthSquared() < 1.0E-6D ? Vec3.ZERO : flatLook.normalize();
    Vec3 carried = velocity.withY(0D).add(forward.multiply(getConfig().push));
    double top = byLevel(getConfig().forwardByLevel, level);
    if (carried.length() > top) {
      carried = carried.normalize().multiply(top);
    }
    double fall = Math.min(0D, Math.max(velocity.y(), -getConfig().fallSpeed));
    return new Vec3(carried.x(), fall, carried.z());
  }

  /** Whether the player glides now. */
  boolean gliding(PlayerRef player) {
    return gliding.containsKey(player.uuid());
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && gliding.containsKey(player.uuid())) {
      end(player, true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    end(e.player(), false);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerQuitEvent e) {
    end(e.player(), false);
    spent.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    end(e.player(), false);
  }

  private void end(PlayerRef player, boolean show) {
    Glide glide = gliding.remove(player.uuid());
    if (glide == null) {
      return;
    }
    if (player.isSneaking() && !player.isOnGround()) {
      spent.put(player.uuid(), true);
    }
    if (MotionGrant.live() && kernel.granted(player.uuid())) {
      kernel.arm(player, false);
    }
    if (glide.server) {
      AdaptAttributeService.get().remove(player, getId().toString(), GRAVITY_SLOT, Attributes.GRAVITY);
    }
    if (glide.trail != null) {
      glide.trail.end();
    }
    if (show) {
      cue(player, AgilityMoves.cue(CUE_FADE, this), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
          .particle(Particles.ENCHANT, getConfig().plainTrailGlyphs, 0D, 1.1D, 0D, 0.3D, 0.1D)
          .particle(Particles.dust(SkillMaterial.ENCHANTING_INK, 0.6F), 2, 0D, 1.1D, 0D, 0.2D, 0D)
          .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.3F, 1.8F));
    }
  }

  private static final class Glide {
    private final int level;
    private final boolean server;
    private FxAttach trail;
    private int ticks;

    private Glide(int level, boolean server) {
      this.level = level;
      this.server = server;
    }
  }

  @ConfigDescription("With no air charges left, hold sneak in the air to glide on runes, paying experience as you go.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fastest fall while gliding, in blocks per tick.", impact = "Higher values glide down more steeply.")
    double fallSpeed = 0.08D;
    @ConfigDoc(value = "Top forward speed along your look at levels 1, 2 and 3, in blocks per tick.", impact = "Higher values glide farther and faster.")
    double[] forwardByLevel = {0.4D, 0.5D, 0.6D};
    @ConfigDoc(value = "Forward speed added each push toward your look, in blocks per tick.", impact = "Higher values reach top speed sooner and turn sharper.")
    double push = 0.04D;
    @ConfigDoc(value = "Ticks of gliding each experience payment buys at levels 1, 2 and 3.", impact = "Higher values glide longer on the same experience.")
    int[] ticksPerPointByLevel = {6, 8, 10};
    @ConfigDoc(value = "Experience points one payment costs.", impact = "Higher values drain experience faster.")
    int pointsPerPayment = 1;
    @ConfigDoc(value = "Share of normal gravity on the server glide, for clients without the kernel.", impact = "Lower values let vanilla clients drift more smoothly.")
    double serverGravityShare = 0.1D;
    @ConfigDoc(value = "Ticks between server velocity top-ups for clients without the kernel.", impact = "Lower values hold the glide tighter but send more packets.")
    int serverPushTicks = 2;
    @ConfigDoc(value = "Ticks between glyph puffs on plain clients.", impact = "Lower values draw a denser tail.")
    int plainTrailTicks = 3;
    @ConfigDoc(value = "Enchant glyphs in each plain puff.", impact = "Higher values draw a busier tail.")
    int plainTrailGlyphs = 4;
    @ConfigDoc(value = "Blocks behind the back the plain tail sits.", impact = "Higher values trail the glyphs farther back.")
    double plainTrailBack = 0.6D;
  }
}
