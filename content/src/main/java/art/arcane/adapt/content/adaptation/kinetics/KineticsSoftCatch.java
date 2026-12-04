package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.skill.kinetics.KineticsMotion;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

public class KineticsSoftCatch extends SimpleAdaptation<KineticsSoftCatch.Config> {
  public static final Id ID = Id.adapt("kinetics/soft_catch");
  private final Map<UUID, Boolean> airborne = playerState();
  private final Map<UUID, Long> lastBounceAtMs = playerState();
  private final KineticsCushion cushion = new KineticsCushion(this, "kinetics:soft-catch");

  public KineticsSoftCatch() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("white_wool"));
    setInterval(9999);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getReduction(level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    UUID id = p.uuid();
    boolean onGround = p.isOnGround();
    Boolean wasAirborne = airborne.put(id, !onGround);
    if (!isLanding(onGround, wasAirborne != null && wasAirborne)) {
      return;
    }

    if (KineticsMotion.isBouncySurface(landingSurface(p))) {
      lastBounceAtMs.put(id, System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef p)) {
      return;
    }

    if (e.damage() <= 0D) {
      return;
    }

    boolean softLanding = KineticsMotion.isSoftLanding(landingSurface(p));
    boolean graced = withinGrace(System.currentTimeMillis(), lastBounceAtMs.getOrDefault(p.uuid(), Long.MIN_VALUE / 2L), getConfig().postBounceGraceTicks);
    boolean sneakCatch = !softLanding && !graced && p.isSneaking();
    if (!softLanding && !graced && !sneakCatch) {
      return;
    }

    withAdaptedPlayer(p, e, () -> {
      int level = getActiveLevel(p);
      if (level <= 0 || (sneakCatch && !masterworked(p))) {
        return;
      }

      // A masterwork sneak catch on a plain block softens the fall but pays no XP: the XP stays with soft blocks.
      double reduction = getReduction(level);
      double xpPerDamage = xpPerDamage(getConfig().xpPerDamagePrevented,
          getReduction(Math.min(level, getLevel(p))), reduction);
      cushion.soften(p, e, new KineticsCushion.Softening(reduction,
          sneakCatch ? 0D : xpPerDamage, getConfig().xpPerEventCap));
    });
  }

  static boolean isLanding(boolean onGround, boolean wasAirborne) {
    return onGround && wasAirborne;
  }

  static boolean withinGrace(long nowMs, long lastBounceAtMs, int graceTicks) {
    return graceTicks > 0 && nowMs - lastBounceAtMs <= graceTicks * 50L;
  }

  public static double reduction(double base, double factor, double levelPercent) {
    double value = base + (levelPercent * factor);
    if (!Double.isFinite(value)) {
      return 0D;
    }
    return Math.min(1D, Math.max(0D, value));
  }

  public static double reducedDamage(double damage, double reduction) {
    if (!Double.isFinite(damage) || damage <= 0D) {
      return 0D;
    }

    double clamped = Double.isFinite(reduction) ? Math.min(1D, Math.max(0D, reduction)) : 0D;
    return Math.max(0D, damage * (1D - clamped));
  }

  /** XP per point of damage prevented at {@code reduction} that pays as if only {@code paidReduction} applied. */
  public static double xpPerDamage(double xpPerDamage, double paidReduction, double reduction) {
    return reduction > 0D ? xpPerDamage * Math.min(paidReduction, reduction) / reduction : 0D;
  }

  public static double rewardXp(double preventedDamage, double xpPerDamage, double cap) {
    if (!Double.isFinite(preventedDamage) || !Double.isFinite(xpPerDamage) || !Double.isFinite(cap)
        || preventedDamage <= 0D || xpPerDamage <= 0D || cap <= 0D) {
      return 0D;
    }
    double reward = preventedDamage * xpPerDamage;
    return Double.isFinite(reward) && reward > 0D ? Math.min(cap, reward) : 0D;
  }

  static Id landingSurface(Id feet, Id below) {
    if (KineticsMotion.isSoftLanding(feet)) {
      return feet;
    }
    return below;
  }

  private Id landingSurface(PlayerRef p) {
    BlockRef feet = p.world().blockAt(p.location());
    BlockRef below = feet.relative(0, -1, 0);
    return landingSurface(feet.type(), below.type());
  }

  private double getReduction(int level) {
    return reduction(getConfig().reductionBase, getConfig().reductionFactor, getLevelPercent(level));
  }

  public static void cushionFx(Adaptation<?> owner, PlayerRef p, Loc at) {
    Fx.cue(owner, at, FxCue.of(KineticsMotionIds.CUE_CUSHION), FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .particle(Particles.CLOUD, 6, 0, 0.1D, 0, 0.3D, 0.02D)
        .sound(Sounds.BLOCK_WOOL_FALL, 0.6F, 1.1F));
  }

  @ConfigDescription("Soft and springy blocks break your fall, and a fresh bounce grants a grace window.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base fraction of fall damage removed on a soft landing before level scaling.", impact = "Higher values absorb more fall damage at every level.")
    double reductionBase = 0.35;
    @ConfigDoc(value = "Additional fall damage reduction granted at max level.", impact = "Higher values widen the absorption gain from leveling.")
    double reductionFactor = 0.45;
    @ConfigDoc(value = "Duration in ticks of the grace window after bouncing off a bouncy block.", impact = "Higher values keep fall protection active longer after a bounce.")
    int postBounceGraceTicks = 30;
    @ConfigDoc(value = "Experience granted per point of fall damage prevented.", impact = "Higher values reward soft landings with more skill xp.")
    double xpPerDamagePrevented = 1.5;
    @ConfigDoc(value = "Maximum experience granted by one softened fall.", impact = "Higher values allow exceptionally large falls to award more xp at once.")
    double xpPerEventCap = 50;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 5;
      initialCost = 1;
    }
  }
}
