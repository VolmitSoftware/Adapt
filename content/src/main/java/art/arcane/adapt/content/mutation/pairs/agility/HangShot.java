package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Ranged, first ability: drawing a bow or crossbow in midair holds you there while the draw lasts, up
 * to a hang budget per airtime, and the arrow loosed from the hang flies straight along your aim. A wall latch or wall
 * jump refills the budget; a hit, a release, landing or the budget running out lets you drop with no fall built up.
 * Kernel clients hang on the client; elsewhere a GRAVITY modifier and clamped server velocity hold the body.
 */
public final class HangShot extends PairAbility<HangShot.Config> {
  static final Id CUE = Id.adapt("agility/hang_shot");
  private static final String GRAVITY_SLOT = "hang-shot";
  /** The gravity modifier's own expiry, in case no end ever reaches it; the tick loop always ends it first. */
  private static final long GRAVITY_SAFETY_TICKS = 400L;
  private static final long TICK_MILLIS = 50L;
  private final Map<UUID, Hang> hanging = playerState();
  /** Hang time left this airtime, in milliseconds; gone on landing, so the next airtime starts full. */
  private final Map<UUID, Long> left = playerState();
  private final MotionGrant kernel = MotionGrant.of(AgilityMotionIds.KERNEL_HANG);
  private Subscription wallJumps = Subscription.NONE;

  public HangShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
    needs(PlatformNeed.partialAttribute(Attributes.GRAVITY, "vanilla clients hang on clamped server velocity alone"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    wallJumps = Skyrunner.onMove((PlayerRef player, Skyrunner.Move move) -> {
      if (move == Skyrunner.Move.WALL_JUMP) {
        left.remove(player.uuid());
      }
    });
  }

  @Override
  public void unregister() {
    wallJumps.cancel();
    kernel.clear(getId());
    for (UUID id : List.copyOf(hanging.keySet())) {
      PlayerRef player = AdaptApi.platform().host().player(id);
      if (player != null) {
        end(player);
      }
    }
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().hangMillisByLevel, level), 1), 1);
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    ItemRef item = e.item();
    PlayerRef player = e.player();
    if (!e.startsItemUse() || !ShotFilter.launcher(getConfig().launchers, item) || hanging.containsKey(player.uuid())
        || !aloft(player) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  /** In the air on foot: not on the ground, flying, gliding, swimming or riding. */
  static boolean aloft(PlayerRef player) {
    return !player.isOnGround() && !player.isFlying() && !player.isGliding() && !player.isInWater()
        && player.vehicle() == null;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long budget = left.getOrDefault(player.uuid(), byLevel(getConfig().hangMillisByLevel, use.level()));
    if (budget < TICK_MILLIS) {
      return Outcome.MISSED;
    }
    boolean server = !kernel.granted(player.uuid());
    Hang hang = new Hang(server, budget);
    hanging.put(player.uuid(), hang);
    left.put(player.uuid(), budget);
    if (server) {
      AdaptAttributeService.get().applyTimed(player, getId().toString(), GRAVITY_SLOT, Attributes.GRAVITY,
          getConfig().serverGravityShare - 1D, AttributeOperation.ADD_MULTIPLIED_TOTAL, GRAVITY_SAFETY_TICKS);
    } else {
      kernel.sync(player, getId(), new MotionTuning(use.level(), Map.of("ticks", (double) (budget / TICK_MILLIS),
          "maxFall", getConfig().maxFall)));
      kernel.arm(player, true);
    }
    MotionPush.velocity(player, Vec3.ZERO);
    player.setFallDistance(0F);
    hang.trail = Fx.attach(this, player, new FxCue(CUE, AgilityMoves.args(this)
        .number("seconds", budget / 1000D).build()), FxKind.AESTHETIC, player);
    tick(player, hang);
    return Outcome.QUIET;
  }

  private void tick(PlayerRef player, Hang hang) {
    if (hanging.get(player.uuid()) != hang) {
      return;
    }
    if (!player.isOnline() || !aloft(player) || getActiveLevel(player) <= 0 || hang.budget < TICK_MILLIS
        || (hang.ticks >= getConfig().drawGraceTicks && !drawing(player))) {
      end(player);
      return;
    }
    hang.budget -= TICK_MILLIS;
    left.put(player.uuid(), hang.budget);
    player.setFallDistance(0F);
    if (hang.server && hang.ticks % getConfig().serverPushTicks == 0) {
      MotionPush.velocity(player, held(player.velocity()));
    }
    if ((hang.trail == null || !hang.trail.active()) && hang.ticks % getConfig().plainPuffTicks == 0) {
      Fx.now(this, player, FxPriority.TRAIL, FxKind.AESTHETIC, player)
          .particle(Particles.dust(SkillMaterial.RANGED_FLETCHING, 0.6F), 2, 0D, 0.9D, 0D, 0.25D, 0D)
          .particle(Particles.dust(SkillMaterial.AGILITY_AIR, 0.5F), 1, 0D, 0.1D, 0D, 0.2D, 0D);
    }
    hang.ticks++;
    AdaptApi.scheduler().runEntity(player, () -> tick(player, hang), 1L);
  }

  /** No sideways drift and no fall past the hang's limit; never upward. */
  Vec3 held(Vec3 velocity) {
    return new Vec3(0D, Math.min(0D, Math.max(velocity.y(), -getConfig().maxFall)), 0D);
  }

  private boolean drawing(PlayerRef player) {
    return ShotFilter.launcher(getConfig().launchers, player.activeItem());
  }

  /** Whether the player hangs now. */
  boolean hanging(PlayerRef player) {
    return hanging.containsKey(player.uuid());
  }

  /** Hang time the player has left this airtime, in milliseconds; the full level's time when none was spent. */
  long left(PlayerRef player) {
    return left.getOrDefault(player.uuid(), byLevel(getConfig().hangMillisByLevel, Math.max(1, getActiveLevel(player))));
  }

  /** The shot from a hang flies along the aim at its own speed: no spread. */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityShootBowEvent e) {
    if (!(e.shooter() instanceof PlayerRef player) || !hanging.containsKey(player.uuid())) {
      return;
    }
    if (e.projectile() instanceof ProjectileRef arrow && ShotFilter.launcher(getConfig().launchers, e.bow())) {
      Vec3 aim = player.eyeLocation().direction();
      double speed = arrow.velocity().length();
      if (aim.lengthSquared() > 1.0E-6D && speed > 0D) {
        arrow.setVelocity(aim.normalize().multiply(speed));
      }
    }
    end(player);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerStopUsingItemEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (player.isOnGround() || player.isInWater()) {
      left.remove(player.uuid());
      return;
    }
    if (!hanging.containsKey(player.uuid()) && left.containsKey(player.uuid()) && AgilityMoves.latched(player)) {
      left.remove(player.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (e.isSneaking()) {
      end(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player) {
      end(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    end(e.player());
    left.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerQuitEvent e) {
    end(e.player());
    left.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    end(e.player());
    left.remove(e.player().uuid());
  }

  private void end(PlayerRef player) {
    Hang hang = hanging.remove(player.uuid());
    if (hang == null) {
      return;
    }
    if (hang.server) {
      AdaptAttributeService.get().remove(player, getId().toString(), GRAVITY_SLOT, Attributes.GRAVITY);
    } else if (MotionGrant.live()) {
      kernel.arm(player, false);
    }
    if (hang.trail != null) {
      hang.trail.end();
    }
    player.setFallDistance(0F);
  }

  private static final class Hang {
    private final boolean server;
    private long budget;
    private FxAttach trail;
    private int ticks;

    private Hang(boolean server, long budget) {
      this.server = server;
      this.budget = budget;
    }
  }

  @ConfigDescription("Drawing a bow in midair holds you in place while you aim, and shots from the hang fly true.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hang time per airtime at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold you aloft longer each jump.")
    long[] hangMillisByLevel = {1_500L, 2_500L, 3_500L};
    @ConfigDoc(value = "Fastest fall while hanging, in blocks per tick.", impact = "Higher values let the hang sink.")
    double maxFall = 0.01D;
    @ConfigDoc(value = "Share of normal gravity on the server hang, for clients without the kernel.", impact = "Higher values let vanilla clients sink between velocity updates.")
    double serverGravityShare = 0D;
    @ConfigDoc(value = "Ticks between server velocity updates for clients without the kernel.", impact = "Lower values hold the hang tighter but send more packets.")
    int serverPushTicks = 2;
    @ConfigDoc(value = "Ticks after the draw starts before the server checks that the bow is still drawn.", impact = "Higher values forgive a slow use update.")
    int drawGraceTicks = 3;
    @ConfigDoc(value = "Ticks between feather puffs players without the Adapt client see while hanging.", impact = "Lower values puff more often.")
    int plainPuffTicks = 6;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOWS);
  }
}
