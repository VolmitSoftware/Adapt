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

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.TaskHandle;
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
import java.util.concurrent.CopyOnWriteArrayList;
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


  private static final List<BiConsumer<PlayerRef, Vec3>> LAUNCHES = new CopyOnWriteArrayList<>();
  private static final Map<String, BiConsumer<PlayerRef, Vec3>> JET_LISTENERS = new ConcurrentHashMap<>();
  private static volatile ToDoubleFunction<PlayerRef> lavaScale = (PlayerRef player) -> 0D;

  private static final double WAKE_BEHIND = 1.1D;

  private final Map<UUID, Long> lastTap = playerState();
  private final Map<UUID, Drive> drives = playerState();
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

  /** A spent charge on either path, including the fused upgrade. */
  public static Subscription onLaunch(BiConsumer<PlayerRef, Vec3> listener) {
    LAUNCHES.add(listener);
    return () -> LAUNCHES.remove(listener);
  }

  public static void launched(PlayerRef player, Vec3 direction) {
    for (BiConsumer<PlayerRef, Vec3> listener : LAUNCHES) {
      listener.accept(player, direction);
    }
  }

  /** Tells every jet listener that the player jetted along {@code heading}. */
  public static void jetted(PlayerRef p, Vec3 heading) {
    launched(p, heading);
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
    Drive drive = drives.remove(e.player().uuid());
    if (drive != null) {
      drive.stop();
    }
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
    Vec3 direction = p.eyeLocation().direction().normalize();
    p.setExhaustion(p.exhaustion() + (float) getConfig().hungerCost);
    drive(p, direction, getBurstForce(p, level));
    launched(p, direction);
    xp(p, getConfig().jetXp);
    addStat(p, "seaborne.hydro-jet.jets", 1);
    int ticks = Math.max(1, getConfig().jetTicks);
    cue(p, new FxCue(SeaborneDeclarations.Cues.JET, FxArgs.builder().vector("direction", direction).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter splash) -> {
          splash.sound(Sounds.ENTITY_PLAYER_SPLASH, .7F, 1.2F);
          timeline(p, FxKind.AESTHETIC, p).duration(ticks + 2).priority(FxPriority.GAMEPLAY).cullRadius(32D)
              .frame((FxEmitter wake, int tick, double progress) -> wake(wake, p, direction)).start();
        });
  }

  /** One tick of the plain wake: bubbles and a water-coloured mote left at the swimmer's feet, behind the travel. */
  private static void wake(FxEmitter wake, PlayerRef p, Vec3 launched) {
    Vec3 moving = p.velocity();
    Vec3 back = (moving.lengthSquared() > 1.0E-4D ? moving.normalize() : launched).multiply(-WAKE_BEHIND);
    wake.particle(Particles.BUBBLE, 2, back.x(), .3D + back.y(), back.z(), .12D, .02D);
    wake.particle(Particles.dust(SkillMaterial.SEABORNE_WATER, .9F), 1, back.x(), .3D + back.y(), back.z(), .08D, 0D);
  }

  /**
   * Holds the swimmer at {@code speed} blocks a tick along {@code heading} for the jet ticks, turning toward the look
   * by the steer share each tick, as the predicted kernel does; one push alone is spent by water drag in a few ticks.
   */
  private void drive(PlayerRef p, Vec3 heading, double speed) {
    p.setVelocity(heading.multiply(speed));
    Drive previous = drives.remove(p.uuid());
    if (previous != null) {
      previous.stop();
    }
    int ticks = getConfig().jetTicks;
    if (ticks <= 1) {
      return;
    }
    Drive drive = new Drive(p, heading, speed, ticks);
    drives.put(p.uuid(), drive);
    drive.handle = AdaptApi.scheduler().repeatEntity(p, drive, 1L, 1L, () -> drives.remove(p.uuid(), drive));
    if (drive.handle.isCancelled()) {
      drives.remove(p.uuid(), drive);
    }
  }

  private final class Drive implements Runnable {
    private final PlayerRef player;
    private final double speed;
    private final int ticks;
    private Vec3 heading;
    private int tick;
    private TaskHandle handle;

    private Drive(PlayerRef player, Vec3 heading, double speed, int ticks) {
      this.player = player;
      this.heading = heading;
      this.speed = speed;
      this.ticks = ticks;
    }

    @Override
    public void run() {
      tick++;
      if (tick >= ticks || drives.get(player.uuid()) != this || !player.isOnline() || !player.isInWater()
          || Maelstrom.owns(player)) {
        stop();
        return;
      }
      heading = SeaborneKernels.steer(heading, player.eyeLocation().direction(), getConfig().jetSteer);
      player.setVelocity(heading.multiply(speed));
    }

    private void stop() {
      drives.remove(player.uuid(), this);
      if (handle != null) {
        handle.cancel();
      }
    }
  }

  private double getBurstForce(int level) {
    return getConfig().burstForceBase + (getLevelPercent(level) * getConfig().burstForceFactor);
  }

  /** The burst force for this swimmer: masterworked jets push {@code masterworkBurstForceMultiplier} times harder. */
  private double getBurstForce(PlayerRef p, int level) {
    return getBurstForce(level) * (masterworked(p) ? Math.max(1D, getConfig().masterworkBurstForceMultiplier) : 1D);
  }

  /** Whole jet charges ready in the player's Hydro Jet pool at their working level; 0 without Hydro Jet. */
  public int charges(PlayerRef p) {
    int level = Mutations.workingLevel(this, p);
    return level <= 0 ? 0 : charges.available(p, getMaxCharges(level));
  }

  /** Spends one charge from the player's Hydro Jet pool and resyncs a predicted client; false when none is ready. */
  public boolean spendCharge(PlayerRef p) {
    int level = Mutations.workingLevel(this, p);
    if (level <= 0 || !charges.spend(p, getMaxCharges(level))) {
      return false;
    }
    if (PredictedMotion.available()) {
      PredictedMotion.charges(p, SeaborneDeclarations.Kernels.HYDRO_JET, charges.available(p, getMaxCharges(level)));
    }
    return true;
  }

  /** Gives back up to {@code count} charges to the player's Hydro Jet pool, capped at its maximum; the number given. */
  public int refundCharges(PlayerRef p, int count) {
    int level = Mutations.workingLevel(this, p);
    if (level <= 0) {
      return 0;
    }
    int given = charges.refund(p, count, getMaxCharges(level));
    if (given > 0 && PredictedMotion.available()) {
      PredictedMotion.charges(p, SeaborneDeclarations.Kernels.HYDRO_JET, charges.available(p, getMaxCharges(level)));
    }
    return given;
  }

  private int getMaxCharges(int level) {
    return SeaborneCharges.maxCharges(getConfig().maxChargesBase, getConfig().maxChargesFactor, getLevelPercent(level));
  }

  @ConfigDescription("Tap sneak while swimming to burst forward on a jet of water. Costs hunger and consumes a charge.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base jet speed in blocks per tick while swimming.", impact = "Higher values launch you farther at low levels.")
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
    @ConfigDoc(value = "Ticks each jet keeps driving the swimmer at jet speed.", impact = "Higher values make each jet carry farther.")
    int jetTicks = 8;
    @ConfigDoc(value = "Share of the look a jet turns toward each tick, from 0 to 1.", impact = "Higher values steer the jet more tightly.")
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
