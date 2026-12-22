package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class KineticsDeadZone extends SimpleAdaptation<KineticsDeadZone.Config> {
  public static final Id ID = Id.adapt("kinetics/dead_zone");
  public static final PlayerPreference<CommonPreferences.Toggle> HOSTILES = CommonPreferences.toggle("hostiles", Text.key("adapt.kineticsdeadzone.preferences.preference_hostiles"), CommonPreferences.Toggle.OFF);
  public static final PlayerPreference<CommonPreferences.Toggle> SNEAK = CommonPreferences.toggle("sneak", Text.key("adapt.kineticsdeadzone.preferences.preference_sneak"), CommonPreferences.Toggle.OFF);

  static final double SHOVE_DAMPING = 0.2D;
  /** The shove lands on the attacker's next tick: a hit with knockback slows its attacker right after the damage event. */
  private static final long SHOVE_DELAY_TICKS = 1L;
  private static final int MASTERWORK_CROWD_CAP = 16;
  private static final double SHOVE_LIFT = 0.25D;
  /** Push speed per block of travel: the 0.25 lift keeps a mob airborne about seven ticks before it skids. */
  private static final double FORCE_PER_BLOCK = 0.18D;
  private static final Rgb ZONE = Rgb.of(0xC9D9E8);
  private final Map<UUID, Long> riposteUntil = playerState();
  private final Map<UUID, FxAttach> windowCues = new ConcurrentHashMap<>();
  private final Cooldowns shoveCooldown = cooldowns();
  private final Map<UUID, Shove> lastShove = playerState();
  private final Map<UUID, Double> riposteExtra = playerState();

  private record Shove(UUID attacker, long tick) {
  }

  public KineticsDeadZone() {
    super(ID);
    needs(PlatformNeed.item("iron_spear"));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("armor_stand"));
    setInterval(9999);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, HOSTILES, SNEAK);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    riposteUntil.remove(player.player().uuid());
    riposteExtra.remove(player.player().uuid());
    closeWindow(player.player().uuid());
    HudStatus.clear(player.player().uuid(), this, HudGlyph.DURATION);
  }

  /** Shows the riposte window on the defender until the riposte lands or the window runs out. */
  private void openWindow(PlayerRef defender, int ticks) {
    closeWindow(defender.uuid());
    FxAttach window = Fx.attach(this, defender, new FxCue(KineticsMotionIds.CUE_RIPOSTE,
        FxArgs.builder().integer("ticks", ticks).build()), FxKind.AESTHETIC, defender);
    if (!window.active()) {
      return;
    }
    UUID id = defender.uuid();
    windowCues.put(id, window);
    Runnable close = () -> {
      if (windowCues.remove(id, window)) {
        window.end();
      }
    };
    AdaptApi.scheduler().runEntity(defender, close, ticks, close);
  }

  private void closeWindow(UUID player) {
    FxAttach window = windowCues.remove(player);
    if (window != null) {
      window.end();
    }
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getDeadZoneRange(level), 1), 1);
    statLore(v, Format.pc(getRiposteBonus(level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    handleShove(e);
    handleRiposte(e);
  }

  static boolean inDeadZone(double distance, double range) {
    if (!Double.isFinite(distance) || !Double.isFinite(range)) {
      return false;
    }

    return distance >= 0D && range > 0D && distance <= range;
  }

  static boolean riposteActive(long nowMs, long deadlineMs) {
    return deadlineMs > 0L && nowMs <= deadlineMs;
  }

  public static Vec3 shoveVector(Vec3 defenderPosition, Vec3 attackerPosition, double force) {
    Vec3 away = attackerPosition.subtract(defenderPosition).withY(0);
    if (away.lengthSquared() < 1.0E-6D) {
      away = new Vec3(0, 0, 1);
    } else {
      away = away.normalize();
    }

    return away.multiply(Math.max(0D, force)).withY(SHOVE_LIFT);
  }

  /** True when Dead Zone shoved {@code attacker} off {@code defender} on the current tick. */
  public boolean shoved(PlayerRef defender, LivingRef attacker) {
    Shove shove = lastShove.get(defender.uuid());
    return shove != null && shove.attacker().equals(attacker.uuid())
        && shove.tick() == AdaptApi.platform().host().currentTick();
  }

  private void handleShove(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef defender)) {
      return;
    }

    if (!(e.damager() instanceof LivingRef attacker) || attacker.uuid().equals(defender.uuid())) {
      return;
    }

    if ((preferenceEnabled(defender, HOSTILES) && !attacker.has(EntityTrait.MONSTER))
        || (preferenceEnabled(defender, SNEAK) && !defender.isSneaking())) {
      return;
    }
    int level = getActiveLevel(defender);
    if (level <= 0 || !KineticsSpears.holds(defender, defender.inventory().mainHand())) {
      return;
    }

    double distance = defender.location().distance(attacker.location());
    if (!inDeadZone(distance, getDeadZoneRange(level))) {
      return;
    }

    if (!shoveCooldown.isReady(defender.uuid(), getConfig().cooldownMs)) {
      return;
    }

    boolean allowed = attacker instanceof PlayerRef
        ? canPVP(defender, attacker.location())
        : canPVE(defender, attacker.location());
    if (!allowed) {
      return;
    }

    shoveCooldown.mark(defender.uuid(), getConfig().cooldownMs);
    lastShove.put(defender.uuid(), new Shove(attacker.uuid(), AdaptApi.platform().host().currentTick()));
    Vec3 shove = shoveVector(defender.location().position(), attacker.location().position(), getShoveForce(level));
    KineticsShockwave.recordThrow(attacker.uuid(), defender.uuid());
    AdaptApi.scheduler().runEntity(attacker, () -> {
      if (!isRuntimeRegistered() || !attacker.isValid()) {
        return;
      }

      attacker.setVelocity(attacker.velocity().multiply(SHOVE_DAMPING).add(shove));
    }, SHOVE_DELAY_TICKS);
    if (masterworked(defender)) {
      shoveCrowd(defender, attacker, level);
    }
    arm(defender, 0D);
    shoveFx(defender, shove);
  }

  /** Opens the riposte window; the riposte gains {@code extra} on top of its own bonus. */
  private void arm(PlayerRef defender, double extra) {
    long now = System.currentTimeMillis();
    riposteUntil.put(defender.uuid(), now + (getConfig().riposteWindowTicks * 50L));
    if (extra > 0D) {
      riposteExtra.put(defender.uuid(), extra);
    } else {
      riposteExtra.remove(defender.uuid());
    }
    HudStatus.duration(defender.uuid(), this, now, getConfig().riposteWindowTicks * 50L);
    openWindow(defender, getConfig().riposteWindowTicks);
  }

  private void shoveFx(PlayerRef defender, Vec3 shove) {
    ShockPort.current().shock(defender.location(), new ShockSpec(1.5D, 0.6D, 4, defender));
    cue(defender.location().add(0, 1, 0), new FxCue(KineticsMotionIds.CUE_DEAD_ZONE, FxArgs.builder().vector("direction", shove).build()), FxPriority.COMBAT, FxKind.AESTHETIC, defender, (FxEmitter fx) -> fx
        .particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0, 0)
        .dustBurst(ZONE, 5, 0.4D, 1.0F)
        .chord(Sounds.ITEM_SHIELD_BLOCK, 0.4F, 1.5F, Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.5F, 0.8F));
  }

  /** Masterwork: every other mob inside the dead zone is shoved out with the attacker. */
  private void shoveCrowd(PlayerRef defender, LivingRef attacker, int level) {
    Loc center = defender.location();
    double range = getDeadZoneRange(level);
    double force = getShoveForce(level);
    boolean hostilesOnly = preferenceEnabled(defender, HOSTILES);
    int shoved = 0;
    for (EntityRef entity : center.world().entitiesIn(Box.around(center.position(), range, range, range),
        (EntityRef candidate) -> candidate instanceof LivingRef && !(candidate instanceof PlayerRef))) {
      if (shoved >= MASTERWORK_CROWD_CAP) {
        return;
      }
      LivingRef mob = (LivingRef) entity;
      if (mob.uuid().equals(attacker.uuid()) || mob.isDead() || (hostilesOnly && !mob.has(EntityTrait.MONSTER))
          || defender.uuid().equals(mob.tameOwner()) || isProtectedFriendly(defender, mob)) {
        continue;
      }
      Loc at = mob.location();
      if (!inDeadZone(center.distance(at), range) || !canPVE(defender, at)) {
        continue;
      }
      Vec3 push = shoveVector(center.position(), at.position(), force);
      KineticsShockwave.recordThrow(mob.uuid(), defender.uuid());
      AdaptApi.scheduler().runEntity(mob, () -> {
        if (isRuntimeRegistered() && mob.isValid()) {
          mob.setVelocity(mob.velocity().multiply(SHOVE_DAMPING).add(push));
        }
      });
      shoved++;
    }
  }

  private void handleRiposte(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef attacker)) {
      return;
    }

    Long deadline = riposteUntil.get(attacker.uuid());
    if (deadline == null || !riposteActive(System.currentTimeMillis(), deadline)) {
      return;
    }

    MeleeContext combat = resolveMeleeContext(e, (ItemRef item) -> KineticsSpears.holds(attacker, item));
    if (combat == null || (preferenceEnabled(attacker, HOSTILES) && !combat.target().has(EntityTrait.MONSTER))
        || (preferenceEnabled(attacker, SNEAK) && !attacker.isSneaking())) {
      return;
    }

    riposteUntil.remove(combat.attacker().uuid());
    Double extra = riposteExtra.remove(combat.attacker().uuid());
    closeWindow(combat.attacker().uuid());
    HudStatus.clear(combat.attacker().uuid(), this, HudGlyph.DURATION);
    e.setDamage(e.damage() * (1D + getRiposteBonus(combat.level()) + (extra == null ? 0D : extra)));
    Vec3 thrust = combat.target().location().position().subtract(attacker.location().position()).withY(0);
    cue(combat.target().location().add(0, 1, 0), new FxCue(KineticsMotionIds.CUE_GLINT,
        FxArgs.builder().vector("direction", thrust).build()), FxPriority.COMBAT, FxKind.AESTHETIC, attacker, (FxEmitter fx) -> fx
        .particle(Particles.CRIT, 8, 0, 0, 0, 0.25D, 0.05D)
        .dustBurst(ZONE, 3, 0.3D, 1.0F)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.6F, 1.3F));
  }

  /**
   * Dead Zone's push on a chosen creature, about {@code blocks} far, cut by its knockback resistance; never the
   * defender's pets, protected creatures or anything the defender may not harm. False when refused.
   */
  public boolean shove(PlayerRef defender, LivingRef target, double blocks) {
    if (blocks <= 0D || !mayShove(defender, target)) {
      return false;
    }
    push(defender, target, shoveVector(defender.location().position(), target.location().position(),
        blocks * FORCE_PER_BLOCK));
    return true;
  }

  /**
   * Shoves {@code mob} out from {@code from} with the owner's Dead Zone force and arms the owner's riposte with
   * {@code bonusExtra} on top of its own bonus; the same protection and preference checks as a shove from a hit.
   */
  public boolean shoveAndArm(PlayerRef owner, LivingRef mob, Loc from, double bonusExtra) {
    int level = getActiveLevel(owner);
    if (level <= 0 || (preferenceEnabled(owner, HOSTILES) && !mob.has(EntityTrait.MONSTER))
        || (preferenceEnabled(owner, SNEAK) && !owner.isSneaking()) || !mayShove(owner, mob)
        || !from.sameWorld(mob.location())) {
      return false;
    }
    Vec3 shove = shoveVector(from.position(), mob.location().position(), getShoveForce(level));
    push(owner, mob, shove);
    arm(owner, Math.max(0D, bonusExtra));
    shoveFx(owner, shove);
    return true;
  }

  private boolean mayShove(PlayerRef defender, LivingRef target) {
    return target.isValid() && !target.isDead() && !target.uuid().equals(defender.uuid())
        && !defender.uuid().equals(target.tameOwner()) && target.location().sameWorld(defender.location())
        && canDamageTarget(defender, target);
  }

  private void push(PlayerRef defender, LivingRef target, Vec3 shove) {
    KineticsShockwave.recordThrow(target.uuid(), defender.uuid());
    AdaptApi.scheduler().runEntity(target, () -> {
      if (!isRuntimeRegistered() || !target.isValid()) {
        return;
      }
      double held = target.hasAttribute(Attributes.KNOCKBACK_RESISTANCE)
          ? target.attributeValue(Attributes.KNOCKBACK_RESISTANCE) : 0D;
      double resistance = Double.isFinite(held) ? Math.min(1D, Math.max(0D, held)) : 0D;
      target.setVelocity(target.velocity().multiply(SHOVE_DAMPING).add(shove.multiply(1D - resistance)));
    });
  }

  public double getDeadZoneRange(int level) {
    return getConfig().deadZoneRangeBase + (getLevelPercent(level) * getConfig().deadZoneRangeFactor);
  }

  public double getShoveForce(int level) {
    return getConfig().shoveForceBase + (getLevelPercent(level) * getConfig().shoveForceFactor);
  }

  private double getRiposteBonus(int level) {
    return getConfig().riposteBonusBase + (getLevelPercent(level) * getConfig().riposteBonusFactor);
  }

  @ConfigDescription("While you hold a spear, an enemy that hits you from inside your dead zone is shoved out, arming a riposte.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base radius of the dead zone around you while holding a spear.", impact = "Higher values shove attackers from farther away.")
    double deadZoneRangeBase = 2.0;
    @ConfigDoc(value = "Additional dead zone radius granted at max level.", impact = "Higher values widen the dead zone as the adaptation levels.")
    double deadZoneRangeFactor = 1.0;
    @ConfigDoc(value = "Base force of the shove applied to crowding attackers.", impact = "Higher values throw attackers farther out of the dead zone.")
    double shoveForceBase = 0.5;
    @ConfigDoc(value = "Additional shove force granted at max level.", impact = "Higher values make leveled shoves much stronger.")
    double shoveForceFactor = 0.6;
    @ConfigDoc(value = "How long the riposte window stays armed after a shove, in ticks.", impact = "Higher values give more time to land the boosted counterattack.")
    int riposteWindowTicks = 30;
    @ConfigDoc(value = "Base damage bonus applied to a riposte strike.", impact = "Higher values make counterattacks hit harder at minimum level.")
    double riposteBonusBase = 0.2;
    @ConfigDoc(value = "Additional riposte damage bonus granted at max level.", impact = "Higher values scale counterattack damage with levels.")
    double riposteBonusFactor = 0.4;
    @ConfigDoc(value = "Minimum milliseconds between dead zone shoves.", impact = "Higher values space out shoves; lower values trigger them more often.")
    long cooldownMs = 3000;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 3;
      initialCost = 1;
    }
  }
}
