package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemCooldowns;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Skull Toss's throw: a right click with a wither skeleton skull spends it and launches a wither skull. */
public final class NetherSkullToss {
  public static final Id WITHER_SKELETON_SKULL = Id.minecraft("wither_skeleton_skull");
  public static final Id WITHER_SKULL = Id.minecraft("wither_skull");

  /**
   * Thrown skulls by entity id, mapped to the adaptation that threw them. Kept like plugin metadata: in memory only,
   * kept across chunk unloads, dropped once the skull leaves the world for good.
   */
  private static final Map<UUID, String> THROWN_SKULLS = new ConcurrentHashMap<>();

  private static final Map<String, Consumer<Impact>> IMPACTS = new ConcurrentHashMap<>();
  private static final Map<String, BiConsumer<PlayerRef, Thrown>> THROWS = new ConcurrentHashMap<>();
  private static final Map<String, BiConsumer<Impact, List<LivingRef>>> BLASTS = new ConcurrentHashMap<>();
  /** Item-free skulls in flight as plain wither skulls, with the blast filter their vanilla explosion must honour. */
  private static final Map<UUID, Predicate<LivingRef>> FREE_SKULLS = new ConcurrentHashMap<>();
  private static final Map<Id, NetherSkullToss> FREE_TOSSES = new ConcurrentHashMap<>();
  private static final Map<UUID, Struck> STRUCK = new ConcurrentHashMap<>();
  private static final long STRUCK_MILLIS = 1000L;
  private static final Id WITHER = Id.minecraft("wither");
  /** Launch speed and per-tick gravity of a real skull. */
  public static final double SPEED = 1.1D;
  public static final double GRAVITY = 0.01D;
  /** The damage a real skull deals to the creature it strikes. */
  public static final double DIRECT_DAMAGE = 8D;
  private static final double BLAST_DAMAGE = 6D;
  private static final double BLAST_RADIUS = 2.5D;
  private static final int WITHER_TICKS = 200;

  private final Adaptation<?> owner;
  private BooleanSupplier sparePassive = () -> false;
  private BiConsumer<PlayerRef, LivingRef> killed = (PlayerRef thrower, LivingRef dead) -> {
  };
  private BiConsumer<PlayerRef, EntityRef> launched = (PlayerRef thrower, EntityRef skull) -> {
  };

  /**
   * The skull is both the ability trigger and the ammunition, so the sweep and the gate share one state on the whole
   * material.
   */
  private final ItemCooldowns cooldowns;

  public NetherSkullToss(Adaptation<?> owner) {
    this.owner = owner;
    this.cooldowns = ItemCooldowns.forMaterial(WITHER_SKELETON_SKULL).ownedBy(owner);
  }

  /** A thrown skull's hit, on a platform that throws the real skull entity. */
  public record Impact(Adaptation<?> owner, PlayerRef thrower, Thrown skull, @Nullable EntityRef entity,
                       @Nullable BlockRef block, Loc at, Vec3 velocity) {
  }

  /** Whether skulls fly as Adapt's own spinning skull entity, which every skull ability hangs off. */
  public static boolean real() {
    return ThrownPort.current().available();
  }

  /** Runs {@code impact} on every real skull's hit, replacing an earlier listener under {@code key}. */
  public static void onImpact(String key, Consumer<Impact> impact) {
    IMPACTS.put(key, impact);
  }

  /** Runs {@code thrown} on every real skull as it leaves the hand, replacing an earlier listener under {@code key}. */
  public static void onThrow(String key, BiConsumer<PlayerRef, Thrown> thrown) {
    THROWS.put(key, thrown);
  }

  /**
   * Runs {@code victims} on every real thrown skull's blast with the creatures it hurt, the struck one first, replacing an
   * earlier listener under {@code key}. Item-free launches report only to their own callback.
   */
  public static void onBlast(String key, BiConsumer<Impact, List<LivingRef>> victims) {
    BLASTS.put(key, victims);
  }

  /** The shared item-free toss for {@code owner}, used for skulls that no throw paid for. */
  public static NetherSkullToss free(Adaptation<?> owner) {
    return FREE_TOSSES.computeIfAbsent(owner.getId(), (Id id) -> new NetherSkullToss(owner));
  }

  /**
   * Launches a wither skull along the thrower's current look, credited to them, spending nothing and paying no XP; its
   * blast breaks no blocks. Null when nothing could be launched.
   */
  public static @Nullable EntityRef launchEcho(Adaptation<?> owner, PlayerRef thrower) {
    Loc eye = thrower.eyeLocation();
    Vec3 dir = eye.direction();
    return free(owner).launchFree(thrower, eye.add(dir), dir, 0D, 0D, null);
  }

  /** Whether the real skulls this toss throws spare passive and neutral mobs from their blast. */
  public NetherSkullToss sparing(BooleanSupplier passive) {
    this.sparePassive = passive;
    return this;
  }

  /** Runs {@code kill} when a real skull this toss threw kills a creature. */
  public NetherSkullToss onKill(BiConsumer<PlayerRef, LivingRef> kill) {
    this.killed = kill;
    return this;
  }

  /** Runs {@code launch} with each skull a paid or free throw of this toss puts in flight. */
  public NetherSkullToss onLaunch(BiConsumer<PlayerRef, EntityRef> launch) {
    this.launched = launch;
    return this;
  }

  /** Whether the throw cooldown of {@code cooldownMillis} has run out for the player. */
  public boolean ready(PlayerRef p, long cooldownMillis) {
    return cooldowns.isReady(p, cooldownMillis);
  }

  /** Starts the throw cooldown of {@code cooldownMillis} for the player. */
  public void markThrown(PlayerRef p, long cooldownMillis) {
    cooldowns.mark(p, cooldownMillis);
  }

  public static boolean isThrownSkull(EntityRef entity) {
    return entity != null && THROWN_SKULLS.containsKey(entity.uuid());
  }

  public static boolean thrownBy(EntityRef entity, Adaptation<?> owner) {
    return entity != null && owner.getId().toString().equals(THROWN_SKULLS.get(entity.uuid()));
  }

  /**
   * Handles a right click; returns whether a skull was thrown. Gives {@code xpOnThrow} skill XP once the skull spawns.
   */
  public boolean toss(PlayerInteractEvent e, PlayerRef p, long cooldownMillis, double xpOnThrow) {
    return toss(e, p, cooldownMillis, xpOnThrow, false);
  }

  /**
   * {@link #toss(PlayerInteractEvent, PlayerRef, long, double)}; a {@code free} throw spends no skull and ignores the
   * cooldown, which it still starts.
   */
  public boolean toss(PlayerInteractEvent e, PlayerRef p, long cooldownMillis, double xpOnThrow, boolean free) {
    if (!e.action().isRightClick()) {
      return false;
    }
    ItemRef item = e.item();
    if (e.hand() != Hand.MAIN_HAND || item == null || item.isEmpty() || !item.type().equals(WITHER_SKELETON_SKULL)) {
      return false;
    }

    if (!e.startsItemUse()) {
      e.setCancelled(true);
      return false;
    }

    if (!free && !cooldowns.isReady(p, cooldownMillis)) {
      e.setCancelled(true);
      NetherSkullYeet.tossDeniedFx(owner, p);
      return false;
    }

    e.setCancelled(true);
    if (!free && p.gameMode() != GameMode.CREATIVE
        && !owner.payItemCost(p, "skull", AdaptApi.platform().host().items().create(WITHER_SKELETON_SKULL), 1, () -> {
          item.setAmount(item.amount() - 1);
          p.inventory().setMainHand(item);
          return true;
        })) {
      return false;
    }

    cooldowns.mark(p, cooldownMillis);
    throwNow(p, xpOnThrow);
    return true;
  }

  /**
   * Throws a paid-for skull from the player's eye now, ignoring the right click, cooldown and cost, which the caller
   * settles; gives {@code xpOnThrow} once it flies. Null when nothing could be thrown.
   */
  public @Nullable EntityRef throwNow(PlayerRef p, double xpOnThrow) {
    Loc eye = p.eyeLocation();
    Vec3 dir = eye.direction();
    return launch(p, eye.add(dir), muzzle(eye), eye, dir, standard(), xpOnThrow, false);
  }

  /** Where the wither skull that stands in for a real one leaves a thrower looking along {@code eye}. */
  public static Loc muzzle(Loc eye) {
    return eye.add(.5, -.5, .5).add(eye.direction());
  }

  /**
   * Launches a skull from {@code spawn} along {@code dir}, credited to {@code credited}, with the toss's own blast rules
   * plus {@code damageBonus} on the direct and blast hits and {@code radiusBonus} on the blast. Spends no skull, starts
   * no cooldown, pays no XP and breaks no blocks. Null when nothing could be launched.
   */
  public @Nullable EntityRef launchFree(PlayerRef credited, Loc spawn, Vec3 dir, double damageBonus, double radiusBonus,
                                        @Nullable Consumer<Impact> onImpact) {
    Shot shot = new Shot(DIRECT_DAMAGE + damageBonus, BLAST_DAMAGE + damageBonus, Math.max(0D, BLAST_RADIUS + radiusBonus),
        1, WITHER_TICKS, (LivingRef living) -> AdaptationDamageTargets.allows(living, sparePassive.getAsBoolean()), onImpact);
    return launch(credited, spawn, spawn, spawn, dir, shot, 0D, true);
  }

  /**
   * {@link #launchFree(PlayerRef, Loc, Vec3, double, double, Consumer)} with every number given outright: the struck
   * creature takes {@code directDamage} and Wither at {@code witherAmplifier} for {@code witherTicks}, and only creatures
   * {@code blastFilter} accepts take the blast.
   */
  public @Nullable EntityRef launchFree(PlayerRef credited, Loc spawn, Vec3 dir, double directDamage, double blastRadius,
                                        int witherAmplifier, int witherTicks, Predicate<LivingRef> blastFilter,
                                        @Nullable Consumer<Impact> onImpact) {
    Shot shot = new Shot(directDamage, BLAST_DAMAGE, Math.max(0D, blastRadius), Math.max(0, witherAmplifier),
        Math.max(0, witherTicks), blastFilter, onImpact);
    return launch(credited, spawn, spawn, spawn, dir, shot, 0D, true);
  }

  private Shot standard() {
    return new Shot(DIRECT_DAMAGE, BLAST_DAMAGE, BLAST_RADIUS, 1, WITHER_TICKS,
        (LivingRef living) -> AdaptationDamageTargets.allows(living, sparePassive.getAsBoolean()), null);
  }

  private record Shot(double directDamage, double blastDamage, double blastRadius, int witherAmplifier, int witherTicks,
                      Predicate<LivingRef> blastFilter, @Nullable Consumer<Impact> onImpact) {
  }

  private @Nullable EntityRef launch(PlayerRef p, Loc realSpawn, Loc spawn, Loc facing, Vec3 dir, Shot shot,
                                     double xpOnThrow, boolean free) {
    if (real()) {
      Thrown thrown = throwReal(p, realSpawn, dir, shot, xpOnThrow, free);
      if (thrown != null) {
        launched.accept(p, thrown.entity());
        return thrown.entity();
      }
    }
    EntityRef skull = p.world().spawn(WITHER_SKULL, spawn, (EntityRef entity) -> {
      if (entity instanceof ProjectileRef projectile) {
        projectile.setRotation(facing.yaw(), facing.pitch());
        projectile.setVelocity(dir.normalize());
        projectile.setShooter(p);
      }
      THROWN_SKULLS.put(entity.uuid(), owner.getId().toString());
      if (free) {
        FREE_SKULLS.put(entity.uuid(), shot.blastFilter());
      } else {
        owner.xp(p, xpOnThrow);
      }
    });
    if (skull == null) {
      return null;
    }
    NetherSkullYeet.tossFx(owner, p, spawn, dir, skull);
    launched.accept(p, skull);
    return skull;
  }

  /** Throws the real skull: end over end on a slight arc, whistling, detonating on what it hits. */
  private @Nullable Thrown throwReal(PlayerRef p, Loc spawn, Vec3 dir, Shot shot, double xpOnThrow, boolean free) {
    ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_SKULL)
        .spin(25D)
        .gravity(GRAVITY)
        .drag(0D)
        .lifetimeTicks(100)
        .onHit((ThrownHit hit) -> detonate(p, hit, shot, free))
        .build();
    ItemRef ammo = AdaptApi.platform().host().items().create(WITHER_SKELETON_SKULL);
    Optional<Thrown> thrown = ThrownPort.current().throwItem(p, ammo, spawn, dir.normalize().multiply(SPEED), spec);
    if (thrown.isEmpty()) {
      return null;
    }
    if (!free) {
      owner.xp(p, xpOnThrow);
    }
    FxAttach wake = Fx.attach(owner, thrown.get().entity(), new FxCue(NetherDeclarations.Cues.SKULL,
        FxArgs.builder().id("sound", NetherDeclarations.SKULL_WHISTLE.id()).build()), FxKind.AESTHETIC, p);
    if (!wake.active()) {
      NetherSkullYeet.tossFx(owner, p, spawn, dir, thrown.get().entity());
    }
    if (!free) {
      for (BiConsumer<PlayerRef, Thrown> listener : THROWS.values()) {
        listener.accept(p, thrown.get());
      }
    }
    return thrown.get();
  }

  /** The skull's hit: the struck creature takes the direct hit and Wither, everything near takes the blast. */
  private void detonate(PlayerRef p, ThrownHit hit, Shot shot, boolean free) {
    Loc at = hit.at();
    double radius = shot.blastRadius();
    List<LivingRef> victims = new ArrayList<>();
    if (hit.entity() instanceof LivingRef struck && !struck.uuid().equals(p.uuid())
        && !owner.isProtectedFriendly(p, struck)) {
      STRUCK.put(struck.uuid(), new Struck(p, System.currentTimeMillis()));
      AbilityDamage.deal(struck, shot.directDamage(), p);
      if (shot.witherTicks() > 0) {
        struck.addEffect(EffectInstance.of(WITHER, shot.witherTicks(), shot.witherAmplifier()));
      }
      victims.add(struck);
      credit(p, struck);
    }
    List<EntityRef> nearby = radius <= 0D ? List.of() : at.world().entitiesIn(
        Box.around(at.position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.isDead());
    for (EntityRef near : nearby) {
      LivingRef living = (LivingRef) near;
      double distance = living.location().position().distance(at.position());
      if (hit.entity() != null && living.uuid().equals(hit.entity().uuid()) || distance > radius
          || living.uuid().equals(p.uuid()) && free || owner.isProtectedFriendly(p, living)
          || !shot.blastFilter().test(living)) {
        continue;
      }
      STRUCK.put(living.uuid(), new Struck(p, System.currentTimeMillis()));
      AbilityDamage.deal(living, shot.blastDamage() * (1D - (distance / radius)), p);
      victims.add(living);
      credit(p, living);
    }
    FxCue blast = new FxCue(NetherDeclarations.Cues.SKULL_IMPACT, FxArgs.builder()
        .vector("velocity", hit.velocity())
        .flag("block", hit.block() != null)
        .number("radius", radius)
        .build());
    Fx.cue(owner, at, blast, FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .particle(Particles.EXPLOSION, 1, 0D, 0D, 0D, 0D, 0D)
        .particle(Particles.SOUL, 8, 0D, 0D, 0D, 0.4D, 0.04D)
        .sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.8F, 1.2F));
    Impact impact = new Impact(owner, p, hit.thrown(), hit.entity(), hit.block(), at, hit.velocity());
    if (shot.onImpact() != null) {
      shot.onImpact().accept(impact);
    }
    if (!free) {
      for (Consumer<Impact> listener : IMPACTS.values()) {
        listener.accept(impact);
      }
      List<LivingRef> hurt = List.copyOf(victims);
      for (BiConsumer<Impact, List<LivingRef>> listener : BLASTS.values()) {
        listener.accept(impact, hurt);
      }
    }
    hit.thrown().remove();
  }

  /** The player whose real skull struck {@code victim} within the last second, or null. */
  public static @Nullable PlayerRef lastThrower(LivingRef victim) {
    Struck struck = STRUCK.get(victim.uuid());
    if (struck == null || System.currentTimeMillis() - struck.at() > STRUCK_MILLIS) {
      STRUCK.remove(victim.uuid());
      return null;
    }
    return struck.thrower();
  }

  private record Struck(PlayerRef thrower, long at) {
  }

  private void credit(PlayerRef p, LivingRef victim) {
    if (victim.isDead()) {
      killed.accept(p, victim);
    }
  }

  /** Whether a blast or hit from a skull {@code owner} threw must spare the victim. */
  public static boolean spares(Adaptation<?> owner, EntityDamageByEntityEvent e, boolean ignorePassiveMobs) {
    Predicate<LivingRef> free = FREE_SKULLS.get(e.damager().uuid());
    if (free != null && e.damager() instanceof ProjectileRef skull && skull.shooter() instanceof PlayerRef thrower) {
      return e.entity().uuid().equals(thrower.uuid()) || owner.isProtectedFriendly(thrower, e.entity())
          || e.cause() == DamageCause.ENTITY_EXPLOSION && !(e.entity() instanceof LivingRef living && free.test(living));
    }
    return e.damager().type().equals(WITHER_SKULL)
        && e.damager() instanceof ProjectileRef skull
        && thrownBy(skull, owner)
        && skull.shooter() instanceof PlayerRef thrower
        && (owner.isProtectedFriendly(thrower, e.entity())
        || (e.cause() == DamageCause.ENTITY_EXPLOSION
        && !AdaptationDamageTargets.allows(e.entity(), ignorePassiveMobs)));
  }

  /** Keeps every block a skull {@code owner} threw may not break: those its thrower may not break, or all of them. */
  public static void protectBlocks(Adaptation<?> owner, EntityExplodeEvent e) {
    if (e.entity() != null && FREE_SKULLS.containsKey(e.entity().uuid())) {
      e.blocks().clear();
      return;
    }
    if (!thrownBy(e.entity(), owner)) {
      return;
    }
    if (!(e.entity() instanceof ProjectileRef skull) || !(skull.shooter() instanceof PlayerRef thrower)) {
      e.blocks().clear();
      return;
    }
    e.blocks().removeIf((BlockRef block) -> !owner.canBlockBreak(thrower, block.location()));
  }

  public static void forget(EntityRemoveEvent e) {
    STRUCK.remove(e.entity().uuid());
    if (e.cause() != EntityRemoveEvent.Cause.UNLOAD && e.cause() != EntityRemoveEvent.Cause.CHANGED_DIMENSION
        && !THROWN_SKULLS.isEmpty()) {
      THROWN_SKULLS.remove(e.entity().uuid());
      FREE_SKULLS.remove(e.entity().uuid());
    }
  }
}
