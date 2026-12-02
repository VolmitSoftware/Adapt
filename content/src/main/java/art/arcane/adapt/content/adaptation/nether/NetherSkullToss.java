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
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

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
    if (e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK) {
      return false;
    }
    ItemRef item = e.item();
    if (e.hand() != Hand.MAIN_HAND || item == null || item.isEmpty() || !item.type().equals(WITHER_SKELETON_SKULL)) {
      return false;
    }

    boolean vetoed = e.clickedBlock() != null
        ? e.useBlock() == UseResult.DENY
        : e.useItem() == UseResult.DENY;
    if (vetoed) {
      e.setCancelled(true);
      return false;
    }

    if (!cooldowns.isReady(p, cooldownMillis)) {
      e.setCancelled(true);
      NetherSkullYeet.tossDeniedFx(owner, p);
      return false;
    }

    e.setCancelled(true);
    if (p.gameMode() != GameMode.CREATIVE
        && !owner.payItemCost(p, "skull", AdaptApi.platform().host().items().create(WITHER_SKELETON_SKULL), 1, () -> {
          item.setAmount(item.amount() - 1);
          p.inventory().setMainHand(item);
          return true;
        })) {
      return false;
    }

    cooldowns.mark(p, cooldownMillis);
    launch(p, xpOnThrow);
    return true;
  }

  /**
   * Throws a skull on a press of the toss binding: the held skull when there is one, else the first in the
   * inventory. Returns whether a skull was thrown.
   */
  public boolean press(PlayerRef p, long cooldownMillis, double xpOnThrow) {
    boolean creative = p.gameMode() == GameMode.CREATIVE;
    if (!creative && !p.inventory().contains(WITHER_SKELETON_SKULL, 1)) {
      return false;
    }
    if (!cooldowns.isReady(p, cooldownMillis)) {
      NetherSkullYeet.tossDeniedFx(owner, p);
      return false;
    }
    if (!creative && !owner.payItemCost(p, "skull", AdaptApi.platform().host().items().create(WITHER_SKELETON_SKULL), 1,
        () -> spendSkull(p))) {
      return false;
    }
    cooldowns.mark(p, cooldownMillis);
    launch(p, xpOnThrow);
    return true;
  }

  private static boolean spendSkull(PlayerRef p) {
    ItemRef held = p.inventory().mainHand();
    if (held != null && !held.isEmpty() && held.type().equals(WITHER_SKELETON_SKULL)) {
      held.setAmount(held.amount() - 1);
      p.inventory().setMainHand(held);
      return true;
    }
    return p.inventory().removeItem(WITHER_SKELETON_SKULL, 1) == 1;
  }

  private void launch(PlayerRef p, double xpOnThrow) {
    Loc eye = p.eyeLocation();
    Vec3 dir = eye.direction();
    Loc spawn = eye.add(.5, -.5, .5).add(dir);
    if (real() && throwReal(p, eye.add(dir), dir, xpOnThrow)) {
      return;
    }
    EntityRef skull = p.world().spawn(WITHER_SKULL, spawn, (EntityRef entity) -> {
      if (entity instanceof ProjectileRef projectile) {
        projectile.setRotation(eye.yaw(), eye.pitch());
        projectile.setVelocity(dir.normalize());
        projectile.setShooter(p);
      }
      THROWN_SKULLS.put(entity.uuid(), owner.getId().toString());
      owner.xp(p, xpOnThrow);
    });
    NetherSkullYeet.tossFx(owner, p, spawn, dir, skull);
  }

  /** Throws the real skull: end over end on a slight arc, whistling, detonating on what it hits. */
  private boolean throwReal(PlayerRef p, Loc spawn, Vec3 dir, double xpOnThrow) {
    ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_SKULL)
        .spin(25D)
        .gravity(GRAVITY)
        .drag(0D)
        .lifetimeTicks(100)
        .onHit((ThrownHit hit) -> detonate(p, hit))
        .build();
    ItemRef ammo = AdaptApi.platform().host().items().create(WITHER_SKELETON_SKULL);
    Optional<Thrown> thrown = ThrownPort.current().throwItem(p, ammo, spawn, dir.normalize().multiply(SPEED), spec);
    if (thrown.isEmpty()) {
      return false;
    }
    owner.xp(p, xpOnThrow);
    FxAttach wake = Fx.attach(owner, thrown.get().entity(), new FxCue(NetherDeclarations.Cues.SKULL,
        FxArgs.builder().id("sound", NetherDeclarations.SKULL_WHISTLE.id()).build()), FxKind.AESTHETIC, p);
    if (!wake.active()) {
      NetherSkullYeet.tossFx(owner, p, spawn, dir, thrown.get().entity());
    }
    for (BiConsumer<PlayerRef, Thrown> listener : THROWS.values()) {
      listener.accept(p, thrown.get());
    }
    return true;
  }

  /** The skull's hit: the struck creature takes the direct hit and Wither, everything near takes the blast. */
  private void detonate(PlayerRef p, ThrownHit hit) {
    Loc at = hit.at();
    if (hit.entity() instanceof LivingRef struck && !struck.uuid().equals(p.uuid())
        && !owner.isProtectedFriendly(p, struck)) {
      STRUCK.put(struck.uuid(), new Struck(p, System.currentTimeMillis()));
      AbilityDamage.deal(struck, DIRECT_DAMAGE, p);
      struck.addEffect(EffectInstance.of(WITHER, WITHER_TICKS, 1));
      credit(p, struck);
    }
    for (EntityRef near : at.world().entitiesIn(Box.around(at.position(), BLAST_RADIUS, BLAST_RADIUS, BLAST_RADIUS),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.isDead())) {
      LivingRef living = (LivingRef) near;
      double distance = living.location().position().distance(at.position());
      if (hit.entity() != null && living.uuid().equals(hit.entity().uuid()) || distance > BLAST_RADIUS || owner.isProtectedFriendly(p, living)
          || !AdaptationDamageTargets.allows(living, sparePassive.getAsBoolean())) {
        continue;
      }
      STRUCK.put(living.uuid(), new Struck(p, System.currentTimeMillis()));
      AbilityDamage.deal(living, BLAST_DAMAGE * (1D - (distance / BLAST_RADIUS)), p);
      credit(p, living);
    }
    FxCue blast = new FxCue(NetherDeclarations.Cues.SKULL_IMPACT, FxArgs.builder()
        .vector("velocity", hit.velocity())
        .flag("block", hit.block() != null)
        .number("radius", BLAST_RADIUS)
        .build());
    Fx.cue(owner, at, blast, FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .particle(Particles.EXPLOSION, 1, 0D, 0D, 0D, 0D, 0D)
        .particle(Particles.SOUL, 8, 0D, 0D, 0D, 0.4D, 0.04D)
        .sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.8F, 1.2F));
    Impact impact = new Impact(owner, p, hit.thrown(), hit.entity(), hit.block(), at, hit.velocity());
    for (Consumer<Impact> listener : IMPACTS.values()) {
      listener.accept(impact);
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
    return e.damager().type().equals(WITHER_SKULL)
        && e.damager() instanceof ProjectileRef skull
        && thrownBy(skull, owner)
        && skull.shooter() instanceof PlayerRef thrower
        && (owner.isProtectedFriendly(thrower, e.entity())
        || (e.cause() == DamageCause.ENTITY_EXPLOSION
        && !AdaptationDamageTargets.allows(e.entity(), ignorePassiveMobs)));
  }

  public static void forget(EntityRemoveEvent e) {
    STRUCK.remove(e.entity().uuid());
    if (e.cause() != EntityRemoveEvent.Cause.UNLOAD && e.cause() != EntityRemoveEvent.Cause.CHANGED_DIMENSION
        && !THROWN_SKULLS.isEmpty()) {
      THROWN_SKULLS.remove(e.entity().uuid());
    }
  }
}
