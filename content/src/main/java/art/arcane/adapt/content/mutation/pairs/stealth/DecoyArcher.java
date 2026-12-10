package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Ranged, first ability: your Shadow Decoy shoots arrows from your inventory at the mobs it draws, as
 * your own shots, so your Ranged adaptations ride on them. Arrows that miss come back to you.
 */
public final class DecoyArcher extends PairAbility<DecoyArcher.Config> {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id BOW = Id.minecraft("bow");
  private static final int FULL_DRAW_TICKS = 18;

  private final DecoyWatch watch = new DecoyWatch();
  private Subscription decoyKey = Subscription.NONE;
  private final Map<UUID, UUID> shots = new ConcurrentHashMap<>();

  public DecoyArcher(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
    requires(PhantomDecoy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().shotMillisByLevel, level), 1), 1);
    statLore(v, byLevel(getConfig().arrowsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    spotted(e.player());
  }

  @Override
  protected void onRuntimeActivated() {
    decoyKey = DecoyWatch.onKey(this, this::spotted);
  }

  private void spotted(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    EntityRef decoy = watch.spawned(player);
    if (decoy != null && player.inventory().contains(ARROW, 1)) {
      fire(player, null, decoy.location(), false, decoy);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    UUID owner = shots.remove(e.projectile().uuid());
    PlayerRef player = StealthKit.online(owner);
    if (player == null || e.hitEntity() != null) {
      return;
    }
    Loc landed = e.projectile().location();
    e.projectile().remove();
    ItemRef refund = AdaptApi.platform().host().items().create(ARROW);
    UnarmedFx.flyIn(refund, landed, player);
    for (ItemRef left : player.inventory().addItem(refund)) {
      player.world().dropItem(player.location().position(), left);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    watch.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityRef decoy = context(EntityRef.class);
    if (decoy == null) {
      return Outcome.MISSED;
    }
    int every = (int) Math.max(1L, byLevel(getConfig().shotMillisByLevel, use.level()) / 50L);
    volley(use.player(), decoy, byLevel(getConfig().arrowsByLevel, use.level()), every);
    return Outcome.lasting(decoy, every * byLevel(getConfig().arrowsByLevel, use.level()));
  }

  private void volley(PlayerRef owner, EntityRef decoy, int left, int every) {
    EntityRef standing = StealthKit.decoy(owner);
    if (standing == null || !standing.uuid().equals(decoy.uuid()) || !owner.isOnline()) {
      return;
    }
    if (left <= 0) {
      StealthKit.hold(decoy, Hand.MAIN_HAND, null);
      return;
    }
    LivingRef mark = drawn(decoy, owner);
    if (mark != null && owner.inventory().contains(ARROW, 1) && StealthKit.registeredDecoy(decoy)) {
      draw(owner, decoy, left, every);
      return;
    }
    int remaining = left;
    if (mark != null && owner.inventory().contains(ARROW, 1) && shoot(owner, decoy, mark)) {
      remaining--;
    }
    int next = remaining;
    AdaptApi.scheduler().runEntity(decoy, () -> volley(owner, decoy, next, every), every);
  }

  /**
   * The registered decoy takes a bow in hand and draws it; the arrow leaves on the release, aimed at whoever still
   * targets the decoy then.
   */
  private void draw(PlayerRef owner, EntityRef decoy, int left, int every) {
    int drawTicks = Math.max(1, Math.min(FULL_DRAW_TICKS, every - 2));
    StealthKit.hold(decoy, Hand.MAIN_HAND, BOW);
    StealthKit.useItem(decoy, Hand.MAIN_HAND, drawTicks);
    AdaptApi.scheduler().runEntity(decoy, () -> {
      EntityRef standing = StealthKit.decoy(owner);
      if (standing == null || !standing.uuid().equals(decoy.uuid()) || !owner.isOnline()) {
        return;
      }
      LivingRef mark = drawn(decoy, owner);
      int remaining = left;
      if (mark != null && owner.inventory().contains(ARROW, 1) && shoot(owner, decoy, mark)) {
        remaining--;
      }
      int next = remaining;
      AdaptApi.scheduler().runEntity(decoy, () -> volley(owner, decoy, next, every), Math.max(1, every - drawTicks));
    }, drawTicks);
  }

  /**
   * A mob the decoy draws: one targeting it, or one a registered decoy lures, which clears the mob's target and walks
   * it over instead.
   */
  private @Nullable LivingRef drawn(EntityRef decoy, PlayerRef owner) {
    Decoy registered = StealthKit.registered(decoy);
    double lure = registered == null ? 0D : registered.spec().lureRadius();
    Loc at = decoy.location();
    for (EntityRef entity : StealthCore.nearbyEntities(at, getConfig().range,
        (EntityRef candidate) -> candidate instanceof MobRef)) {
      MobRef mob = (MobRef) entity;
      if (mob.isDead()) {
        continue;
      }
      LivingRef target = mob.target();
      Loc where = mob.location();
      boolean lured = withinLure(where.x() - at.x(), where.y() - at.y(), where.z() - at.z(), lure)
          && registered.spec().lures().test(mob);
      if (draws(target == null ? null : target.uuid(), decoy.uuid(), owner.uuid(), lured)) {
        return mob;
      }
    }
    return null;
  }

  /** Whether a mob with {@code target} is drawn by the decoy; {@code lured} when the decoy's lure reaches it. */
  static boolean draws(@Nullable UUID target, UUID decoy, UUID owner, boolean lured) {
    if (decoy.equals(target)) {
      return true;
    }
    return lured && (target == null || target.equals(owner));
  }

  /** Whether an offset from the decoy lies in the box a registered decoy lures from; never for a radius of 0. */
  static boolean withinLure(double dx, double dy, double dz, double radius) {
    return radius > 0D && Math.abs(dx) <= radius && Math.abs(dz) <= radius
        && Math.abs(dy) <= Math.max(3D, radius / 2D);
  }

  private boolean shoot(PlayerRef owner, EntityRef decoy, LivingRef mark) {
    Loc from = decoy.location().add(0, 1.5D, 0);
    Vec3 aim = mark.eyeLocation().position().subtract(from.position());
    if (aim.lengthSquared() < 1.0E-4D || owner.inventory().removeItem(ARROW, 1) < 1) {
      return false;
    }
    Vec3 direction = aim.normalize();
    Loc launch = from.add(direction.x(), direction.y(), direction.z());
    EntityRef spawned = from.world().spawn(ARROW, launch, (EntityRef arrow) -> {
      if (arrow instanceof ProjectileRef projectile) {
        projectile.setShooter(owner);
        projectile.setCanPickup(false);
      }
    });
    if (spawned == null) {
      ItemRef refund = AdaptApi.platform().host().items().create(ARROW);
      UnarmedFx.flyIn(refund, from, owner);
      owner.inventory().addItem(refund);
      return false;
    }
    spawned.setVelocity(direction.multiply(getConfig().arrowSpeed));
    if (!StealthKit.registeredDecoy(decoy)) {
      StealthKit.swingBack(decoy, Hand.MAIN_HAND);
    }
    shots.put(spawned.uuid(), owner.uuid());
    cue(from, FxCue.of(StealthDeclarations.cue("decoy_draw")), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx.burst(Particles.CRIT, 3, 0.1D));
    return true;
  }

  @Override
  public void unregister() {
    decoyKey.cancel();
    watch.clear();
    shots.clear();
    super.unregister();
  }

  @ConfigDescription("Your decoy shoots your arrows at the mobs it draws; misses come back to you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time between the decoy's shots at levels 1, 2 and 3, in milliseconds.", impact = "Lower values shoot faster.")
    long[] shotMillisByLevel = {2_000L, 1_500L, 1_000L};
    @ConfigDoc(value = "Most arrows the decoy shoots at levels 1, 2 and 3.", impact = "Higher values shoot more of your arrows.")
    int[] arrowsByLevel = {3, 5, 8};
    @ConfigDoc(value = "Reach in blocks of the mobs the decoy shoots at.", impact = "Higher values shoot farther mobs.")
    double range = 16D;
    @ConfigDoc(value = "Arrow speed in blocks per tick.", impact = "Higher values hit harder and farther.")
    double arrowSpeed = 2.5D;
  }
}
