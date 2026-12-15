/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.ToDoubleFunction;

public class SeaborneHydroJet extends SimpleAdaptation<SeaborneHydroJet.Config> {
  public static final Id ID = Id.adapt("seaborne/hydro_jet");
  public static final PlayerPreference<Gesture> GESTURE = PlayerPreference.of("gesture", Gesture.class, Gesture.SINGLE, List.of(
          new PlayerPreference.Choice<>(Gesture.SINGLE, Text.key("adapt.seabornehydrojet.preferences.preference_gesture_single"), Id.minecraft("feather"), 1),
          new PlayerPreference.Choice<>(Gesture.DOUBLE, Text.key("adapt.seabornehydrojet.preferences.preference_gesture_double"), Id.minecraft("rabbit_foot"), 1))).labelled(Text.key("adapt.seabornehydrojet.preferences.preference_gesture"));
  public static final PlayerPreference<Reserve> RESERVE = PlayerPreference.of("reserve", Reserve.class, Reserve.NONE, List.of(
          new PlayerPreference.Choice<>(Reserve.NONE, Text.key("adapt.seabornehydrojet.preferences.preference_reserve_none"), Id.minecraft("bowl"), 1),
          new PlayerPreference.Choice<>(Reserve.FOUR, Text.key("adapt.seabornehydrojet.preferences.preference_reserve_four"), Id.minecraft("bread"), 1),
          new PlayerPreference.Choice<>(Reserve.EIGHT, Text.key("adapt.seabornehydrojet.preferences.preference_reserve_eight"), Id.minecraft("cooked_beef"), 1))).labelled(Text.key("adapt.seabornehydrojet.preferences.preference_reserve"));
  public static final PlayerPreference<Priority> PRIORITY = PlayerPreference.of("priority", Priority.class, Priority.HYDRO, List.of(
          new PlayerPreference.Choice<>(Priority.HYDRO, Text.key("adapt.seabornehydrojet.preferences.preference_priority_hydro"), Id.minecraft("heart_of_the_sea"), 1),
          new PlayerPreference.Choice<>(Priority.TIDE, Text.key("adapt.seabornehydrojet.preferences.preference_priority_tide"), Id.minecraft("trident"), 1))).labelled(Text.key("adapt.seabornehydrojet.preferences.preference_priority"));


  private static final Map<String, BiConsumer<PlayerRef, Vec3>> JET_LISTENERS = new ConcurrentHashMap<>();
  private static volatile ToDoubleFunction<PlayerRef> lavaScale = (PlayerRef player) -> 0D;

  private final Map<UUID, Long> lastTap = playerState();
  private Subscription accepted = Subscription.NONE;
  private final SeaborneCharges charges = new SeaborneCharges(this, playerState(), () -> getConfig().chargeRegenMillis);

  public SeaborneHydroJet() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.seaborn.hydro_jet");
    setIcon(Id.minecraft("prismarine_crystals"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("prismarine_crystals"))
        .key("challenge_seaborne_hydro_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("heart_of_the_sea"))
            .key("challenge_seaborne_hydro_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_seaborne_hydro_200", "seaborne.hydro-jet.jets", 200, 300);
    registerMilestone("challenge_seaborne_hydro_5k", "seaborne.hydro-jet.jets", 5000, 1000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return BindingRoute.preferences(List.of(CommonPreferences.ENABLED, GESTURE, RESERVE, PRIORITY), GESTURE);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    lastTap.remove(player.player().uuid());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getBurstForce(level), 2), 1);
    statLore(v, getMaxCharges(level), 2);
  }

  /**
   * Runs {@code listener} with the player and heading of every jet the server accepts from a predicted client,
   * replacing an earlier listener under {@code key}. A Bukkit server has no predicted jets; its pair abilities watch
   * the sneak itself.
   */
  public static void onJet(String key, BiConsumer<PlayerRef, Vec3> listener) {
    JET_LISTENERS.put(key, listener);
  }

  /** Tells every jet listener that the player jetted along {@code heading}. */
  public static void jetted(PlayerRef p, Vec3 heading) {
    for (BiConsumer<PlayerRef, Vec3> listener : JET_LISTENERS.values()) {
      listener.accept(p, heading);
    }
  }

  /** Sets the share of jet strength a player keeps in lava, 0 for none. */
  public static void lavaScale(ToDoubleFunction<PlayerRef> scale) {
    lavaScale = scale;
  }

  /** The share of jet strength the player keeps in lava, 0 for none. */
  public static double lavaShare(PlayerRef player) {
    return lavaScale.applyAsDouble(player);
  }

  @Override
  protected void onRuntimeActivated() {
    if (PredictedMotion.available()) {
      accepted = MotionLedger.port().onAct(SeaborneDeclarations.Kernels.HYDRO_JET, this::accepted);
    }
  }

  @Override
  public void unregister() {
    accepted.cancel();
    accepted = Subscription.NONE;
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    if (!PredictedMotion.available()) {
      return;
    }
    PlayerRef p = e.player();
    if (Maelstrom.owns(p)) {
      return;
    }
    int level = isPlayerEnabled(p) ? getActiveLevel(p) : 0;
    if (level <= 0) {
      PredictedMotion.sync(p, SeaborneDeclarations.Kernels.HYDRO_JET, null);
      return;
    }
    PredictedMotion.sync(p, SeaborneDeclarations.Kernels.HYDRO_JET, tuning(p, level));
    boolean fed = SeaborneJet.respectsFoodReserve(p.foodLevel(), p.saturation(), p.exhaustion(),
        getConfig().hungerCost, preference(p, RESERVE).ordinal() * 4);
    PredictedMotion.charges(p, SeaborneDeclarations.Kernels.HYDRO_JET, fed ? charges.available(p, getMaxCharges(level)) : 0);
  }

  private MotionTuning tuning(PlayerRef p, int level) {
    boolean yields = preference(p, PRIORITY) == Priority.TIDE && sharesSneak(p) && tideTakesSneak(p);
    return new MotionTuning(level, Map.of("speed", getBurstForce(p, level), "ticks", (double) getConfig().jetTicks,
        "steer", getConfig().jetSteer, "yield", yields ? 1D : 0D, "lava", lavaShare(p)));
  }

  private void accepted(PlayerRef p, MotionResult result) {
    if (result.chargeSpend() <= 0 || result.velocity() == null || Maelstrom.owns(p)) {
      return;
    }
    withPlayerThread(p, () -> {
      int level = getActiveLevel(p);
      if (level <= 0 || !charges.spend(p, getMaxCharges(level))) {
        return;
      }
      p.setExhaustion(p.exhaustion() + (float) getConfig().hungerCost);
      PredictedMotion.charges(p, SeaborneDeclarations.Kernels.HYDRO_JET, charges.available(p, getMaxCharges(level)));
      xp(p, getConfig().jetXp);
      addStat(p, "seaborne.hydro-jet.jets", 1);
      jetted(p, result.velocity().normalize());
    });
  }

  private boolean tideTakesSneak(PlayerRef p) {
    for (Adaptation<?> candidate : getSkill().getAdaptations()) {
      if (candidate instanceof SeaborneTidecaller tide && tide.usesSneakTrigger(p)) {
        return true;
      }
    }
    return false;
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    if (PredictedMotion.available() || !e.isSneaking()) {
      return;
    }

    PlayerRef p = e.player();
    if (!reservesSneak(p)) {
      return;
    }

    if (preference(p, GESTURE) == Gesture.DOUBLE) {
      long now = System.currentTimeMillis();
      Long previous = lastTap.put(p.uuid(), now);
      if (previous == null || now - previous > 350L) {
        return;
      }
      lastTap.remove(p.uuid());
    }
    withAdaptedPlayer(p, () -> tryJet(p));
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerQuitEvent e) {
    charges.forget(e.player().uuid());
    PredictedMotion.forget(e.player().uuid());
  }

  /**
   * Whether Hydro Jet and Tide Dash still answer the same Sneak press, so the priority preference picks one; once the
   * player binds either to a key of its own each fires on its own key.
   */
  public static boolean sharesSneak(PlayerRef p) {
    return BindingRoute.vanilla(p, SeaborneDeclarations.Bindings.HYDRO_JET)
        && BindingRoute.vanilla(p, SeaborneDeclarations.Bindings.TIDE_DASH);
  }

  /** Whether a swimmer's sneak is the player's Hydro Jet rather than Tidecaller's dash. */
  public boolean claimsSwimSneak(PlayerRef p) {
    return isPlayerEnabled(p) && getActiveLevel(p) > 0 && preference(p, PRIORITY) == Priority.HYDRO;
  }

  public boolean reservesSneak(PlayerRef p) {
    if (!isPlayerEnabled(p) || getActiveLevel(p) <= 0 || !p.isSwimming()
        || !BindingRoute.vanilla(p, SeaborneDeclarations.Bindings.HYDRO_JET)) {
      return false;
    }
    if (preference(p, PRIORITY) == Priority.TIDE && sharesSneak(p)) {
      for (Adaptation<?> candidate : getSkill().getAdaptations()) {
        if (candidate instanceof SeaborneTidecaller tide && tide.usesSneakTrigger(p)) {
          return false;
        }
      }
    }
    return true;
  }

  private void tryJet(PlayerRef p) {
    int level = getActiveLevel(p);
    if (level <= 0 || !p.isSwimming()) {
      return;
    }

    if (!SeaborneJet.respectsFoodReserve(p.foodLevel(), p.saturation(), p.exhaustion(), getConfig().hungerCost, preference(p, RESERVE).ordinal() * 4)) {
      FxPresets.failFizzle(this, p);
      return;
    }

    if (!charges.spend(p, getMaxCharges(level))) {
      FxPresets.failFizzle(this, p);
      return;
    }
    Vec3 direction = SeaborneJet.launch(p, getBurstForce(p, level), getConfig().hungerCost);
    xp(p, getConfig().jetXp);
    addStat(p, "seaborne.hydro-jet.jets", 1);
    cue(p.location(), new FxCue(SeaborneDeclarations.Cues.JET, FxArgs.builder().vector("direction", direction).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter wake) -> {
          for (int i = 1; i <= 5; i++) {
            Vec3 point = direction.multiply(-.22D * i);
            wake.particle(Particles.BUBBLE, 1, point.x(), .4D + point.y() - .009D * i * i, point.z(), .025D, .025D);
          }
          wake.chord(Sounds.ENTITY_DOLPHIN_SPLASH, .5F, 1.3F, Sounds.ENTITY_PLAYER_SPLASH, .35F, 1.2F);
        });
  }

  private double getBurstForce(int level) {
    return getConfig().burstForceBase + (getLevelPercent(level) * getConfig().burstForceFactor);
  }

  /** The burst force for this swimmer: masterworked jets push {@code masterworkBurstForceMultiplier} times harder. */
  private double getBurstForce(PlayerRef p, int level) {
    return getBurstForce(level) * (masterworked(p) ? Math.max(1D, getConfig().masterworkBurstForceMultiplier) : 1D);
  }

  private int getMaxCharges(int level) {
    return SeaborneCharges.maxCharges(getConfig().maxChargesBase, getConfig().maxChargesFactor, getLevelPercent(level));
  }

  @ConfigDescription("Tap sneak while swimming to burst forward on a jet of water. Costs hunger and consumes a charge.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base forward burst force applied while swimming.", impact = "Higher values launch you farther at low levels.")
    double burstForceBase = 0.9;
    @ConfigDoc(value = "Additional burst force gained across levels.", impact = "Higher values launch you much farther at higher levels.")
    double burstForceFactor = 0.9;
    @ConfigDoc(value = "Base number of stored jet charges.", impact = "Higher values allow more consecutive bursts at low levels.")
    int maxChargesBase = 2;
    @ConfigDoc(value = "Additional stored charges gained across levels.", impact = "Higher values allow far more consecutive bursts at higher levels.")
    double maxChargesFactor = 3;
    @ConfigDoc(value = "Milliseconds to regenerate one jet charge.", impact = "Lower values refill charges faster.")
    long chargeRegenMillis = 2500;
    @ConfigDoc(value = "Exhaustion (hunger) cost applied per jet.", impact = "Higher values drain hunger faster per burst.")
    double hungerCost = 2.0;
    @ConfigDoc(value = "Bonus XP granted per jet burst.", impact = "Higher values reward jetting with more skill XP.")
    double jetXp = 6;
    @ConfigDoc(value = "Ticks a predicted jet keeps driving the swimmer, where the client predicts movement.", impact = "Higher values make each jet carry farther.")
    int jetTicks = 8;
    @ConfigDoc(value = "Share of the look a predicted jet turns toward each tick, from 0 to 1.", impact = "Higher values steer the jet more tightly.")
    double jetSteer = 0.25;
    @ConfigDoc(value = "Masterwork: multiplier on the burst force of a masterworked swimmer's jets.", impact = "Higher values launch masterworked swimmers farther.")
    double masterworkBurstForceMultiplier = 1.25;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 5;
      initialCost = 2;
    }
  }

  public enum Gesture { SINGLE, DOUBLE }

  public enum Reserve { NONE, FOUR, EIGHT }

  public enum Priority { HYDRO, TIDE }
}
