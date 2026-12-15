package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.content.skill.KineticsDeclarations;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;

public class KineticsMeteorCadence extends SimpleAdaptation<KineticsMeteorCadence.Config> {
  public static final Id ID = Id.adapt("kinetics/meteor_cadence");
  public static final PlayerPreference<Control> CONTROL = PlayerPreference.of("control", Control.class, Control.SNEAK, List.of(
          new PlayerPreference.Choice<>(Control.SNEAK, Text.key("adapt.kineticsmeteorcadence.preferences.preference_control_sneak"), Id.minecraft("leather_boots"), 1),
          new PlayerPreference.Choice<>(Control.AUTOMATIC, Text.key("adapt.kineticsmeteorcadence.preferences.preference_control_automatic"), Id.minecraft("mace"), 1))).labelled(Text.key("adapt.kineticsmeteorcadence.preferences.preference_control"));

  private static final String SLOT_SAFE_FALL = "dive-safe-fall";
  /** Ticks the masterwork safe fall outlasts the last dive refresh, so it still covers the landing tick. */
  private static final long SAFE_FALL_TICKS = 10L;

  private final KineticsDive dive = new KineticsDive(this, playerState(), playerState());
  private Subscription diveKey = Subscription.NONE;

  public KineticsMeteorCadence() {
    super(ID);
    needs(PlatformNeed.item("mace"), PlatformNeed.nativeAttribute(Attributes.GRAVITY));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("anvil"));
    setInterval(9999);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, CONTROL);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    dive.end(player.player());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getGravityBoost(level), 0), 1);
    statLore(v, Format.pc(getDragCut(level), 0), 2);
    statLore(v, Format.f(getDownwardAcceleration(level), 2), 3);
    statLore(v, Format.f(getTerminalFallSpeed(), 2), 4);
  }

  @Override
  protected void onRuntimeActivated() {
    super.onRuntimeActivated();
    diveKey.cancel();
    diveKey = BindingRoute.hold(this, KineticsDeclarations.METEOR_DIVE, (PlayerRef p) -> diveKey(p, true),
        (PlayerRef p) -> diveKey(p, false));
  }

  @Override
  public void unregister() {
    diveKey.cancel();
    diveKey = Subscription.NONE;
    super.unregister();
  }

  @Handle
  public void on(PlayerToggleSneakEvent e) {
    if (BindingRoute.vanilla(e.player(), KineticsDeclarations.METEOR_DIVE)) {
      diveKey(e.player(), e.isSneaking());
    }
  }

  private void diveKey(PlayerRef p, boolean down) {
    if (!down && preference(p, CONTROL) == Control.SNEAK) {
      dive.removeModifiers(p);
      AdaptAttributeService.get().remove(p, getId().toString(), SLOT_SAFE_FALL, Attributes.SAFE_FALL_DISTANCE);
      return;
    }

    refreshDive(p, verticalDelta(p));
  }

  /** Whether the player holds the dive: sneak while the binding follows it, else the binding on its own key. */
  public static boolean holdsDive(PlayerRef p) {
    return BindingRoute.vanilla(p, KineticsDeclarations.METEOR_DIVE) ? p.isSneaking()
        : BindingRoute.down(p, KineticsDeclarations.METEOR_DIVE);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    Loc to = e.to();
    if (to == null) {
      return;
    }

    PlayerRef p = e.player();
    if (p.isOnGround() || p.vehicle() != null) {
      dive.end(p);
      return;
    }

    refreshDive(p, to.y() - e.from().y());
  }

  public static boolean isDiving(boolean onGround, double deltaY, boolean sneaking, boolean holdingMace) {
    return !onGround && deltaY < 0D && sneaking && holdingMace;
  }

  public static double scaledDownwardAcceleration(double base, double factor, double levelPercent) {
    double acceleration = base + (factor * levelPercent);
    if (!Double.isFinite(acceleration)) {
      return 0D;
    }
    return Math.min(2D, Math.max(0D, acceleration));
  }

  private void refreshDive(PlayerRef p, double deltaY) {
    if (!isDiving(p.isOnGround(), deltaY, (holdsDive(p) || preference(p, CONTROL) == Control.AUTOMATIC), ItemKinds.isMace(p.inventory().mainHand()))) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    KineticsDive.Pull pull = new KineticsDive.Pull(getGravityBoost(level), getDragCut(level),
        getDownwardAcceleration(level), getTerminalFallSpeed());
    if (dive.refresh(p, pull)) {
      addStat(p, "kinetics.meteor.dives", 1);
      if (!MotionGrant.live()) {
        cue(p, new FxCue(KineticsMotionIds.CUE_METEOR, FxArgs.builder().number("cap", pull.terminalFallSpeed()).build()),
            FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fallback) ->
                fallback.particle(Particles.CLOUD, 2, 0, 1.25D, 0, (0.65D) * 0.24, 0.012).column(Particles.FLAME, 5, 1.8D));
      }
    }
    if (masterworked(p) && p.hasAttribute(Attributes.SAFE_FALL_DISTANCE)) {
      AdaptAttributeService.get().applyTimed(p, getId().toString(), SLOT_SAFE_FALL, Attributes.SAFE_FALL_DISTANCE,
          getConfig().masterworkSafeFallDistance, AttributeOperation.ADD_VALUE, SAFE_FALL_TICKS);
    }
  }

  private double verticalDelta(PlayerRef p) {
    return p.movement().y();
  }

  private double getGravityBoost(int level) {
    return getConfig().gravityBoostBase + (getLevelPercent(level) * getConfig().gravityBoostFactor);
  }

  private double getDragCut(int level) {
    return getConfig().dragCutBase + (getLevelPercent(level) * getConfig().dragCutFactor);
  }

  public double getDownwardAcceleration(int level) {
    return scaledDownwardAcceleration(getConfig().downwardAccelerationBase,
        getConfig().downwardAccelerationFactor, getLevelPercent(level));
  }

  private double getTerminalFallSpeed() {
    double terminalFallSpeed = getConfig().terminalFallSpeed;
    if (!Double.isFinite(terminalFallSpeed)) {
      return 0D;
    }
    return Math.min(10D, Math.max(0D, terminalFallSpeed));
  }

  @ConfigDescription("Sneak while falling with a mace to accelerate sharply downward into your smash.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base gravity multiplier bonus while diving at level 1.", impact = "Higher values make dives accelerate downward faster.")
    double gravityBoostBase = 0.3;
    @ConfigDoc(value = "Additional gravity multiplier bonus granted at max level.", impact = "Higher values make max-level dives accelerate downward faster.")
    double gravityBoostFactor = 0.6;
    @ConfigDoc(value = "Base air drag reduction while diving at level 1.", impact = "Higher values let dives keep more speed through the air.")
    double dragCutBase = 0.2;
    @ConfigDoc(value = "Additional air drag reduction granted at max level.", impact = "Higher values let max-level dives keep more speed through the air.")
    double dragCutFactor = 0.4;
    @ConfigDoc(value = "Downward velocity added once per game tick while diving at level 1.", impact = "Higher values make every meteor dive gain fall speed more aggressively.")
    double downwardAccelerationBase = 0.2;
    @ConfigDoc(value = "Additional downward acceleration granted at max level.", impact = "Higher values make maximum-level meteor dives reach terminal speed sooner.")
    double downwardAccelerationFactor = 0.3;
    @ConfigDoc(value = "Fastest downward velocity Meteor Cadence itself can produce in blocks per tick.", impact = "Higher values allow the dive acceleration to reach a faster terminal fall speed.")
    double terminalFallSpeed = 3.5;
    @ConfigDoc(value = "Masterwork: extra safe fall distance in blocks held while diving.", impact = "Higher values let longer dives that miss their smash land without damage.")
    double masterworkSafeFallDistance = 64;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 5;
      initialCost = 2;
    }
  }

  public enum Control { SNEAK, AUTOMATIC }
}
