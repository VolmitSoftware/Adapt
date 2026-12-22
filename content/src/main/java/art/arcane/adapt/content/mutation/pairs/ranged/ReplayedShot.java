package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranged leading Chronos, first ability: a full-draw bow shot is followed by an echo that leaves the archer's bow a
 * moment later and flies at the creature the first arrow hit, or along the original path when it hit nothing. The echo
 * is the archer's own shot, so it pays XP and sets off Ranged effects, but it never hurts its archer or anything the
 * archer may not hurt, cannot be picked up, cannot echo and is ignored by arrow recovery.
 */
public final class ReplayedShot extends PairAbility<ReplayedShot.Config> {
  private static final ProjectileMemo<UUID> REPLAYS = ProjectileMemo.create();
  private static final ProjectileMemo<Shot> TRACKED = ProjectileMemo.create();
  private static final double TARGET_HEIGHT_SHARE = 0.5D;
  private static final double MUZZLE = 0.6D;
  private final SeekingArrows seekers = new SeekingArrows();
  private final Map<UUID, ProjectileRef> live = playerState();

  public ReplayedShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().damageShareByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().delayTicks * 50D, 1), 2);
    statLore(v, Format.duration(cooldownMillis(level), 1), 3);
  }

  @Override
  public boolean hasTickDemand() {
    return !seekers.isEmpty();
  }

  @Override
  public void onTick() {
    seekers.steer();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (e.isCancelled() || !(e.shooter() instanceof PlayerRef player) || !(e.projectile() instanceof ProjectileRef arrow)
        || !ShotFilter.launcher(getConfig().launchers, e.bow()) || e.force() < getConfig().fullDrawForce
        || !ShotFilter.projectile(getConfig().projectiles, arrow) || RangedProjectiles.TRIDENT.equals(arrow.type())
        || REPLAYS.has(arrow) || RangedProjectiles.isCopy(arrow) || getActiveLevel(player) <= 0
        || holdsTime(player)) {
      return;
    }
    Shot shot = new Shot(arrow.type(), arrow.velocity(), arrow.damage(), arrow.arrowPotion());
    TRACKED.set(arrow, shot);
    fire(player, null, player.location(), false, shot);
  }

  /** One volley loosed from a stopped moment counts as a single shot: one echo at the first creature any of it hits. */
  void reportVolley(PlayerRef player, List<ProjectileRef> arrows) {
    if (arrows.isEmpty() || getActiveLevel(player) <= 0) {
      return;
    }
    ProjectileRef first = arrows.get(0);
    Shot shot = new Shot(first.type(), first.velocity(), first.damage(), first.arrowPotion());
    for (ProjectileRef arrow : arrows) {
      TRACKED.set(arrow, shot);
    }
    fire(player, null, player.location(), false, shot);
  }

  private boolean holdsTime(PlayerRef player) {
    StoppedVolley volley = PairAbility.owned(sibling(), StoppedVolley.class);
    return volley != null && volley.holding(player);
  }

  private Id sibling() {
    return Signature.id(new MutationSlot(getSlot().pair(), AbilitySlot.SECOND));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onHit(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef target) || !(e.damager() instanceof ProjectileRef arrow)) {
      return;
    }
    Shot shot = TRACKED.get(arrow);
    if (shot != null && shot.hit == null) {
      shot.hit = target;
    }
  }

  @Handle(priority = EventPriority.LOW)
  public void on(EntityDamageByEntityEvent e) {
    UUID ownerId = REPLAYS.get(e.damager());
    if (ownerId == null) {
      return;
    }
    PlayerRef owner = AdaptApi.platform().host().player(ownerId);
    EntityRef target = e.entity();
    if (owner == null || !owner.isOnline() || target.uuid().equals(ownerId) || !canDamageTarget(owner, target)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    live.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Shot shot = context(Shot.class);
    if (shot == null || shot.velocity().lengthSquared() <= 0D) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double damage = shot.damage() * byLevel(getConfig().damageShareByLevel, use.level());
    AdaptApi.scheduler().runEntity(player, () -> echo(player, shot, damage), Math.max(1, getConfig().delayTicks));
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.INSTANT;
  }

  private void echo(PlayerRef player, Shot shot, double damage) {
    ProjectileRef standing = live.get(player.uuid());
    if (!player.isOnline() || !player.isValid() || (standing != null && standing.isValid() && !standing.isInBlock())) {
      return;
    }
    Loc eye = player.eyeLocation();
    LivingRef target = aimed(player, shot, eye);
    Vec3 heading = target == null ? shot.velocity() : target.location()
        .add(0D, target.height() * TARGET_HEIGHT_SHARE, 0D).position().subtract(eye.position());
    if (heading.lengthSquared() < 1.0E-6D) {
      heading = shot.velocity();
    }
    Vec3 velocity = heading.normalize().multiply(shot.velocity().length());
    Loc from = eye.add(velocity.normalize().multiply(MUZZLE));
    cue(from, new FxCue(RangedFidelity.CUE_REPLAYED_SHOT, FxArgs.builder().vector("velocity", velocity).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.dust(SkillMaterial.CHRONOS_SAND, 0.7F), 4, 0.1D, 0.1D, 0.1D, 0.02D, 0D)
            .particle(Particles.END_ROD, 6, 0.1D, 0.1D, 0.1D, 0.01D, 0D));
    if (flyBolt(player, from, velocity, damage)) {
      return;
    }
    EntityRef spawned = from.world().spawn(shot.type(), from, (EntityRef added) -> {
      if (added instanceof ProjectileRef replay) {
        REPLAYS.set(replay, player.uuid());
        RangedProjectiles.markCopy(replay);
        replay.setCritical(false);
        replay.setDamage(damage);
        replay.setVelocity(velocity);
        replay.setArrowPotion(shot.potion());
      }
    });
    // Owned only once it is in the world, so launch handlers never take the echo for a fresh shot; the owner makes an
    // arrow collectable, so pickup is shut after.
    if (spawned instanceof ProjectileRef replay) {
      replay.setShooter(player);
      replay.setPickupRule(ArrowPickup.DISALLOWED);
      live.put(player.uuid(), replay);
      if (target != null) {
        seekers.track(replay, target, Math.toRadians(getConfig().turnDegreesPerTick), getConfig().seekTicks,
            getConfig().range, this);
      }
    }
  }

  private @Nullable LivingRef aimed(PlayerRef player, Shot shot, Loc eye) {
    LivingRef hit = shot.hit;
    double range = getConfig().range;
    if (hit == null || !hit.isValid() || hit.isDead() || !hit.world().uid().equals(player.world().uid())
        || hit.location().distanceSquared(eye) > range * range
        || !canDamageTarget(player, hit)) {
      return null;
    }
    return hit;
  }

  /** The echo as a translucent bolt flown the same way on both sides, where bolts exist. */
  private boolean flyBolt(PlayerRef player, Loc from, Vec3 velocity, double damage) {
    BoltPort bolts = BoltPort.current();
    return bolts.available() && bolts.fire(player, from, velocity, BoltSpec.builder(RangedFidelity.STYLE_ECHO_BOLT)
        .damage(damage)
        .trail(Id.adapt("afterimage"))
        .build()).isPresent();
  }

  /** The shot an echo repeats: its kind, flight, damage and the first creature it struck. */
  private static final class Shot {
    private final Id type;
    private final Vec3 velocity;
    private final double damage;
    private final PotionContents potion;
    private volatile @Nullable LivingRef hit;

    private Shot(Id type, Vec3 velocity, double damage, PotionContents potion) {
      this.type = type;
      this.velocity = velocity;
      this.damage = damage;
      this.potion = potion;
    }

    Id type() {
      return type;
    }

    Vec3 velocity() {
      return velocity;
    }

    double damage() {
      return damage;
    }

    PotionContents potion() {
      return potion;
    }
  }

  @ConfigDescription("A full-draw bow shot is followed by an echo that flies at the creature the shot hit, spending no arrow.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the shot's damage the echo deals at levels 1, 2 and 3.", impact = "Higher values make the echo hit harder.")
    double[] damageShareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Ticks between the shot and its echo.", impact = "Higher values make the echo come later.")
    int delayTicks = 12;
    @ConfigDoc(value = "Draw strength a shot needs, from 0 to 1.", impact = "Lower values echo shots that were not fully drawn.")
    float fullDrawForce = 1F;
    @ConfigDoc(value = "Furthest the echo aims at the creature the shot hit, in blocks.", impact = "Higher values let the echo follow targets further away.")
    double range = 48D;
    @ConfigDoc(value = "Largest turn of the echo per tick toward its target, in degrees.", impact = "Higher values let the echo curve harder onto moving targets.")
    double turnDegreesPerTick = 5D;
    @ConfigDoc(value = "Ticks the echo keeps turning toward its target after it leaves the bow.", impact = "Higher values let it correct for longer.")
    int seekTicks = 30;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS);

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 2_000L, 1_500L};
    }
  }
}
