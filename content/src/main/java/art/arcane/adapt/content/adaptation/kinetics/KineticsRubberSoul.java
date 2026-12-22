package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public class KineticsRubberSoul extends SimpleAdaptation<KineticsRubberSoul.Config> {
  public static final Id ID = Id.adapt("kinetics/rubber_soul");
  public static final PlayerPreference<CommonPreferences.Toggle> BOUNCE = CommonPreferences.toggle("bounce", CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> SPRINGY = CommonPreferences.toggle("springy", CommonPreferences.Toggle.ON);

  private final KineticsLandingWatch landings = new KineticsLandingWatch(playerState(), playerState());
  private final KineticsSprings springs = new KineticsSprings(this);
  private final Map<UUID, Long> springloadUntil = playerState();

  public KineticsRubberSoul() {
    super(ID);
    needs(PlatformNeed.nativeAttribute(Attributes.BOUNCINESS));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("slime_ball"));
    setInterval(1000);
    pulseOwners(this::getInterval, this::maintainOwner);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, BOUNCE, SPRINGY);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    AdaptAttributeService.get().removeAll(player.player(), getId().toString());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getBounciness(level), 2), 1);
    statLore(v, Format.f(getSoftBlockBonus(level), 2), 2);
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    springloadUntil.remove(player.uuid());
    maintainOwner(player);
  }

  @Override
  public void unregister() {
    landings.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    landings.observe(this, e, this::applySpringload);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    if (!e.isCancelled()) {
      landings.forget(e.player().uuid());
    }
  }

  void applySpringload(PlayerRef p, PlayerMoveEvent e) {
    if (!preferenceEnabled(p, SPRINGY) || !springs.canSpringload(p)) {
      return;
    }

    withAdaptedPlayer(p, e, () -> {
      int level = getActiveLevel(p);
      if (level <= 0) {
        return;
      }

      double bonus = getSoftBlockBonus(level);
      if (masterworked(p)) {
        long now = System.currentTimeMillis();
        Long until = springloadUntil.put(p.uuid(), now + (getConfig().bonusWindowTicks * 50L));
        bonus = stackedSpringload(bonus, until != null && now < until);
      }
      springs.springload(p, bonus, getConfig().bonusWindowTicks);
    });
  }

  public static boolean isLanding(boolean onGround, boolean wasAirborne) {
    return onGround && wasAirborne;
  }

  /** A masterwork springload landed while the last one still runs stacks it once: twice the bonus, never more. */
  static double stackedSpringload(double bonus, boolean stillRunning) {
    return stillRunning ? bonus * 2D : bonus;
  }

  public static double bounciness(double base, double factor, double levelPercent) {
    double value = base + (levelPercent * factor);
    if (!Double.isFinite(value)) {
      return 0D;
    }
    return Math.max(0D, value);
  }

  public static double softBlockBonus(double base, double factor, double levelPercent) {
    double value = base + (levelPercent * factor);
    if (!Double.isFinite(value)) {
      return 0D;
    }
    return Math.max(0D, value);
  }

  private void maintainOwner(PlayerRef player) {
    springs.maintainSole(player, hasActiveAdaptation(player) && preferenceEnabled(player, BOUNCE),
        getBounciness(getActiveLevel(player)));
  }

  public double getBounciness(int level) {
    return bounciness(getConfig().bouncinessBase, getConfig().bouncinessFactor, getLevelPercent(level));
  }

  private double getSoftBlockBonus(int level) {
    return softBlockBonus(getConfig().softBlockBonusBase, getConfig().softBlockBonusFactor, getLevelPercent(level));
  }

  /** The ring on the surface landed on, the surface's own landing sound, and the springload window on the HUD. */
  static void springloadFx(Adaptation<?> owner, PlayerRef p, Loc at, Id surface, long windowTicks) {
    HudStatus.duration(p.uuid(), owner, System.currentTimeMillis(), windowTicks * 50L);
    Landing landing = landing(surface);
    Fx.cue(owner, at, new FxCue(KineticsMotionIds.CUE_BOUNCE, FxArgs.builder().id("sound", landing.sound())
            .number("volume", landing.volume()).build()), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, p, (FxEmitter fx) -> fx
        .particle(Particles.ITEM_SLIME, 6, 0, 0.2D, 0, 0.3D, 0.05D)
        .sound(landing.sound(), (float) landing.volume(), 1F));
  }

  /** A landing sound and its volume. */
  record Landing(Id sound, double volume) {
  }

  /** Beds land on wool, honey on honey; slime only tops up the slime landing vanilla already plays. */
  static Landing landing(Id surface) {
    if (surface.path().endsWith("_bed")) {
      return new Landing(Id.minecraft("block.wool.fall"), 0.6D);
    }
    if (surface.path().equals("honey_block")) {
      return new Landing(Id.minecraft("block.honey_block.fall"), 0.6D);
    }
    return new Landing(Id.minecraft("block.slime_block.fall"), 0.25D);
  }

  @ConfigDescription("Passive bounciness preserves landing momentum. Slime, honey, and bed landings grant a short springload bonus.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base passive bounciness bonus applied while the adaptation is active.", impact = "Higher values make every landing springier at every level.")
    double bouncinessBase = 0.15;
    @ConfigDoc(value = "Additional passive bounciness granted at max level.", impact = "Higher values widen the springiness gain from leveling.")
    double bouncinessFactor = 0.35;
    @ConfigDoc(value = "Base extra bounciness granted after landing on a bouncy block before level scaling.", impact = "Higher values make bouncy-block landings launch harder at every level.")
    double softBlockBonusBase = 0.3;
    @ConfigDoc(value = "Additional bouncy-block bounciness granted at max level.", impact = "Higher values widen the bouncy-block launch gain from leveling.")
    double softBlockBonusFactor = 0.5;
    @ConfigDoc(value = "Duration in ticks of the bouncy-block bounciness bonus window.", impact = "Higher values keep the springload bonus active longer after each bouncy landing.")
    long bonusWindowTicks = 40;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 5;
      initialCost = 1;
    }
  }
}
