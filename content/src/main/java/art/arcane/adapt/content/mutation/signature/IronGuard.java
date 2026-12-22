package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirrorBlock;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingPerfectGuard;
import art.arcane.adapt.content.adaptation.blocking.BlockingRetaliation;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Blocking, first ability: raising empty hands just before a hit parries it like
 * Mirror Guard without a shield, sends half of it back, staggers the attacker and loads the next bare-hand hit.
 */
public final class IronGuard extends Signature<IronGuard.Config> {
  private static final Set<ParryListener> PARRY_LISTENERS = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Long> raised = playerState();
  private final BlockingMirror mirror = new BlockingMirror(this, "iron-guard-damage-factor", this::reflected);
  private final BlockingRetaliation retaliation = new BlockingRetaliation(this);
  private final Map<UUID, EntityDamageByEntityEvent> pending = new ConcurrentHashMap<>();
  private final Map<UUID, Long> ripostes = playerState();
  private final Map<UUID, FxAttach> wraps = new ConcurrentHashMap<>();
  private Subscription raiseKey = Subscription.NONE;

  /** Told on each successful parry, on the defender's thread. */
  @FunctionalInterface
  public interface ParryListener {
    /** {@code damage} is what the parry stopped; {@code attacker} is null when a projectile had no living shooter. */
    void parried(PlayerRef defender, @Nullable LivingRef attacker, double damage);
  }

  public static Subscription onParry(ParryListener listener) {
    PARRY_LISTENERS.add(listener);
    return () -> PARRY_LISTENERS.remove(listener);
  }

  public IronGuard(MutationSlot slot) {
    super(slot);
    setLocalizationKey(PairMessages.signatureKey(slot));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("iron_bars"));
  }

  @Override
  protected void onRuntimeActivated() {
    raiseKey = BindingRoute.on(this, UnarmedDeclarations.IRON_GUARD, this::raise);
    mirror.activate();
    retaliation.activate();
  }

  @Override
  public void unregister() {
    raiseKey.cancel();
    mirror.close();
    retaliation.close();
    pending.clear();
    wraps.values().forEach(FxAttach::end);
    wraps.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(windowMillis(level), 2), 1);
    statLore(v, Format.pc(getConfig().reflectShare, 0), 2);
    statLore(v, Format.pc(riposteBonus(level), 0), 3);
  }

  @Override
  public long cooldownMillis(int level) {
    return Math.max(0L, Math.round(PairAbility.scaled(level, getMaxLevel(), getConfig().cooldownMillisAtFirstLevel, getConfig().cooldownMillisAtTopLevel)));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if ((action == InteractAction.RIGHT_CLICK_AIR || action == InteractAction.RIGHT_CLICK_BLOCK)
        && BindingRoute.vanilla(e.player(), UnarmedDeclarations.IRON_GUARD)) {
      raise(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEntityEvent e) {
    if (BindingRoute.vanilla(e.player(), UnarmedDeclarations.IRON_GUARD)) {
      raise(e.player());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (retaliation.consume(e.damager(), e.entity())) {
      return;
    }
    if (e.damager() instanceof ProjectileRef projectile) {
      mirror.applyReflectedDamage(e, projectile);
    }
    riposte(e);
    if (!(e.entity() instanceof PlayerRef defender) || e.isCancelled() || !bareHanded(defender)) {
      return;
    }
    int level = getActiveLevel(defender);
    if (level <= 0 || !timed(defender, windowMillis(level), System.currentTimeMillis())
        || !BlockingParry.faces(defender, e.damager(), getConfig().minFacingAlignment)) {
      return;
    }
    pending.put(defender.uuid(), e);
    try {
      fire(defender, BlockingParry.attacker(e.damager()), null, false);
    } finally {
      pending.remove(defender.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pending.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef defender = use.player();
    EntityDamageByEntityEvent hit = pending.remove(defender.uuid());
    if (hit == null || hit.isCancelled()) {
      return Outcome.MISSED;
    }
    double damage = hit.damage();
    hit.setCancelled(true);
    raised.remove(defender.uuid());
    ripostes.put(defender.uuid(), System.currentTimeMillis());
    if (UnarmedFx.registered()) {
      Loc fists = defender.location().add(0D, 1.2D, 0D);
      Loc back = use.target() == null ? fists : use.target().location().add(0D, use.target().height() * 0.6D, 0D);
      Vec3 toward = flat(back.position().subtract(fists.position()), defender.location().direction());
      Vec3 contact = toward.multiply(0.45D);
      Fx.cue(this, defender, new FxCue(UnarmedDeclarations.cue("iron_parry"), UnarmedFx.offset(FxArgs.builder(), fists, back)
              .entity("attacker", use.target() == null ? defender.uuid() : use.target().uuid()).build()), FxPriority.COMBAT,
          FxKind.FUNCTIONAL, defender, (FxEmitter fx) -> fx.particle(Particles.CRIT, 3, contact.x(), 1.2D, contact.z(), 0.1D,
              0.1D));
    } else {
      BlockingPerfectGuard.parryFlash(this, defender);
    }
    loadRiposte(defender);
    LivingRef attacker = use.target();
    for (ParryListener listener : PARRY_LISTENERS) {
      listener.parried(defender, attacker, damage);
    }
    if (attacker != null) {
      BlockingPerfectGuard.stagger(attacker, defender.location(), staggerTicks(use.level()), 0, getConfig().knockback);
    }
    double share = getConfig().reflectShare;
    if (hit.damager() instanceof ProjectileRef projectile) {
      if (mirror.accepting() && !BlockingMirror.reflected(projectile)) {
        mirror.reflect(defender, projectile, new BlockingMirror.Shot(1D, share, 0L, 0.08D, 1.2D));
        if (!RangedProjectiles.TRIDENT.equals(projectile.type())) {
          BoltPort.current().adopt(projectile, BoltSpec.builder(AdaptIds.EntityStyles.BOLT)
              .trail(AdaptParticles.KNUCKLE_SPARK.type()).build());
        }
      }
    } else if (attacker != null && retaliation.accepting()) {
      retaliation.strike(defender, attacker, damage * share, () -> {
      }, (Loc at) -> retort(defender, attacker));
    }
    return Outcome.INSTANT;
  }

  /** Wraps the defender's main hand for the riposte window and shows the window on their HUD. */
  private void loadRiposte(PlayerRef defender) {
    long now = System.currentTimeMillis();
    int ticks = (int) (getConfig().riposteWindowMillis / 50L);
    FxAttach wrap = Fx.attachForClients(this, defender, new FxCue(UnarmedDeclarations.cue("riposte_wrap"),
        FxArgs.builder().integer("ticks", ticks).build()), FxKind.AESTHETIC, defender);
    endWrap(wraps.put(defender.uuid(), wrap));
    HudStatus.duration(defender.uuid(), this, now, getConfig().riposteWindowMillis);
    AdaptApi.scheduler().runEntity(defender, () -> {
      if (wraps.remove(defender.uuid(), wrap)) {
        wrap.end();
      }
    }, ticks);
  }

  private static void endWrap(FxAttach wrap) {
    if (wrap != null) {
      wrap.end();
    }
  }

  /** The returned blow landing on {@code attacker}: a small ring on the side of its body facing {@code defender}. */
  void retort(PlayerRef defender, LivingRef attacker) {
    Vec3 away = flat(attacker.location().position().subtract(defender.location().position()), defender.location().direction());
    Loc contact = attacker.location().add(away.multiply(-0.3D)).add(0D, attacker.height() * 0.6D, 0D);
    Fx.cue(this, contact, new FxCue(UnarmedDeclarations.cue("iron_retort"), FxArgs.builder().vector("direction", away).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, defender, (FxEmitter fx) -> fx.particle(Particles.CRIT, 3, 0D, 0D, 0D, 0.1D, 0.1D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.5F, 1.1F));
  }

  /** {@code v} levelled and of unit length, or {@code fallback} levelled when {@code v} is vertical. */
  private static Vec3 flat(Vec3 v, Vec3 fallback) {
    Vec3 level = new Vec3(v.x(), 0D, v.z());
    if (level.lengthSquared() < 1.0E-6D) {
      level = new Vec3(fallback.x(), 0D, fallback.z());
    }
    return level.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : level.normalize();
  }

  private void raise(PlayerRef p) {
    if (bareHanded(p) && getActiveLevel(p) > 0) {
      raised.put(p.uuid(), System.currentTimeMillis());
      UnarmedFx.cue(this, p, AdaptIds.Cues.UNARMED_IRON_GUARD, UnarmedFx.facing(FxArgs.builder(), p.location().direction(), 140D)
          .integer("windowTicks", (int) (windowMillis(getActiveLevel(p)) / 50L)).build(), p, (FxEmitter fx) -> {
          });
    }
  }

  private boolean timed(PlayerRef p, long windowMillis, long now) {
    Long at = raised.get(p.uuid());
    return at != null && now - at <= windowMillis;
  }

  private void riposte(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef striker) || e.isCancelled() || AbilityDamage.fixed(e)) {
      return;
    }
    Long parried = ripostes.get(striker.uuid());
    if (parried == null || !bareHanded(striker)) {
      return;
    }
    ripostes.remove(striker.uuid());
    int level = getActiveLevel(striker);
    if (level <= 0 || !usable() || System.currentTimeMillis() - parried > getConfig().riposteWindowMillis
        || !canDamageTarget(striker, e.entity())) {
      return;
    }
    endWrap(wraps.remove(striker.uuid()));
    HudStatus.clear(striker.uuid(), this, HudGlyph.DURATION);
    e.setDamage(e.damage() * (1D + riposteBonus(level)));
  }

  private void reflected(PlayerRef defender, BlockingMirror.Reflection reflection) {
    BlockingMirrorBlock.mirrorFlash(this, defender);
  }

  static boolean bareHanded(PlayerRef p) {
    return p.inventory().mainHand().isEmpty() && p.inventory().offHand().isEmpty();
  }

  long windowMillis(int level) {
    return Math.round(PairAbility.scaled(level, getMaxLevel(), getConfig().windowMillisAtFirstLevel, getConfig().windowMillisAtTopLevel));
  }

  double riposteBonus(int level) {
    return PairAbility.scaled(level, getMaxLevel(), getConfig().riposteBonusAtFirstLevel, getConfig().riposteBonusAtTopLevel);
  }

  int staggerTicks(int level) {
    return (int) Math.round(PairAbility.scaled(level, getMaxLevel(), getConfig().staggerTicksAtFirstLevel, getConfig().staggerTicksAtTopLevel));
  }

  @ConfigDescription("Raising empty hands just before a hit parries it, sends half back and loads the next punch.")
  public static class Config extends Signature.Config {
    @ConfigDoc(value = "Time after raising empty hands that a hit is still parried at level 1, in milliseconds; half of Mirror Guard's.", impact = "Higher values make the parry easier to land.")
    double windowMillisAtFirstLevel = 175;
    @ConfigDoc(value = "Parry window at the top level, in milliseconds.", impact = "Higher values make the parry easier to land.")
    double windowMillisAtTopLevel = 275;
    @ConfigDoc(value = "Lowest dot product between your view and the attacker's direction that still counts as facing it.", impact = "Higher values require the attacker to be more directly in front of you.")
    double minFacingAlignment = 0.15;
    @ConfigDoc(value = "Share of a parried hit sent back to the attacker or on the returned projectile.", impact = "Higher values make parries hurt more.")
    double reflectShare = 0.5;
    @ConfigDoc(value = "Ticks a parried attacker is slowed and weakened at level 1.", impact = "Higher values leave a longer opening.")
    double staggerTicksAtFirstLevel = 20;
    @ConfigDoc(value = "Ticks a parried attacker is slowed and weakened at the top level.", impact = "Higher values leave a longer opening.")
    double staggerTicksAtTopLevel = 40;
    @ConfigDoc(value = "Push given to a parried attacker.", impact = "Higher values knock attackers further back.")
    double knockback = 0.45;
    @ConfigDoc(value = "Extra damage on the first bare-hand hit after a parry at level 1.", impact = "Higher values make counters hit harder.")
    double riposteBonusAtFirstLevel = 0.25;
    @ConfigDoc(value = "Extra damage on the first bare-hand hit after a parry at the top level.", impact = "Higher values make counters hit harder.")
    double riposteBonusAtTopLevel = 0.55;
    @ConfigDoc(value = "Time after a parry that the counter stays loaded, in milliseconds.", impact = "Higher values give more time to answer.")
    long riposteWindowMillis = 3000;
    @ConfigDoc(value = "Time between parries at level 1, in milliseconds.", impact = "Higher values make parries rarer.")
    double cooldownMillisAtFirstLevel = 3000;
    @ConfigDoc(value = "Time between parries at the top level, in milliseconds.", impact = "Higher values make parries rarer.")
    double cooldownMillisAtTopLevel = 2000;
  }
}
