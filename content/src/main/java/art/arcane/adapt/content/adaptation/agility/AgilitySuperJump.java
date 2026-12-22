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

package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.AgilityDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Cancellable;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerGameModeChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;

public class AgilitySuperJump extends SimpleAdaptation<AgilitySuperJump.Config> {
  public static final Id ID = Id.adapt("agility/super_jump");
  public static final PlayerPreference<Control> CONTROL = PlayerPreference.of("control", Control.class, Control.SNEAK, List.of(
          new PlayerPreference.Choice<>(Control.SNEAK, Text.key("adapt.agilitysuperjump.preferences.preference_control_sneak"), Id.minecraft("leather_boots"), 1),
          new PlayerPreference.Choice<>(Control.EVERY_JUMP, Text.key("adapt.agilitysuperjump.preferences.preference_control_every_jump"), Id.minecraft("feather"), 1))).labelled(Text.key("adapt.agilitysuperjump.preferences.preference_control"));
  public static final PlayerPreference<CommonPreferences.Scale> HEIGHT = CommonPreferences.scale("height", Text.key("adapt.agilitysuperjump.preferences.preference_height"));

  private static final int SUPER_JUMP_LEVELS = 4;
  private static final long LIFTOFF_MILLIS = 250L;

  private final Cooldowns cooldowns = cooldowns();
  /** Masterworked players in the air from their own Super Jump, with the launch time. */
  private final Map<UUID, Long> launches = playerState();
  private Subscription chargeKey = Subscription.NONE;
  private static final List<ToDoubleFunction<PlayerRef>> HEIGHT_SCALES = new CopyOnWriteArrayList<>();
  private static final List<Consumer<PlayerRef>> JUMP_WATCHERS = new CopyOnWriteArrayList<>();

  public AgilitySuperJump() {
    super(ID);
    needs(PlatformNeed.attribute(Attributes.JUMP_STRENGTH));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("leather_boots"));
    setInterval(500);
    pulseOwners(this::getInterval, this::reconcileJump);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("leather_boots"))
        .key("challenge_agility_super_jump_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("golden_boots"))
            .key("challenge_agility_super_jump_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_agility_super_jump_100", "agility.super-jump.jumps", 100, 300);
    registerMilestone("challenge_agility_super_jump_5k", "agility.super-jump.jumps", 5000, 1500);
  }

  @Override
  protected void onRuntimeActivated() {
    chargeKey = BindingRoute.hold(this, AgilityDeclarations.SUPER_JUMP, this::chargeStart, this::chargeEnd);
  }

  @Override
  public void unregister() {
    chargeKey.cancel();
    super.unregister();
  }

  /** Whether the player holds the charge: sneak, or the Super Jump binding once it has a key of its own. */
  public static boolean charging(PlayerRef p) {
    return BindingRoute.vanilla(p, AgilityDeclarations.SUPER_JUMP) ? p.isSneaking()
        : BindingRoute.down(p, AgilityDeclarations.SUPER_JUMP);
  }

  /** Ends the player's Super Jump cooldown. */
  public void clearCooldown(UUID player) {
    cooldowns.clear(player);
  }

  /**
   * Multiplies the height of the player's Super Jump and Skyrunner high jump by every positive scale, read as the
   * jump strength is set, which reaches predicting clients like any attribute.
   */
  public static Subscription heightScale(ToDoubleFunction<PlayerRef> scale) {
    HEIGHT_SCALES.add(scale);
    return () -> HEIGHT_SCALES.remove(scale);
  }

  /** {@code height} under every {@link #heightScale} for the player. */
  public static double scaledHeight(PlayerRef p, double height) {
    double scaled = height;
    for (ToDoubleFunction<PlayerRef> scale : HEIGHT_SCALES) {
      double value = scale.applyAsDouble(p);
      if (Double.isFinite(value) && value > 0D) {
        scaled *= value;
      }
    }
    return scaled;
  }

  /** Called as a Super Jump or Skyrunner's ground high jump launches. */
  public static Subscription onJump(Consumer<PlayerRef> listener) {
    JUMP_WATCHERS.add(listener);
    Subscription skyrunner = Skyrunner.onMove((PlayerRef p, Skyrunner.Move move) -> {
      if (move == Skyrunner.Move.HIGH_JUMP) {
        listener.accept(p);
      }
    });
    return () -> {
      JUMP_WATCHERS.remove(listener);
      skyrunner.cancel();
    };
  }

  static double jumpHeight(double minimumHeight, double maximumHeight, int level) {
    return jumpHeight(minimumHeight, maximumHeight, level, SUPER_JUMP_LEVELS);
  }

  static double jumpHeight(double minimumHeight, double maximumHeight, int level, int maxLevel) {
    double vanillaHeight = AgilityJumpPhysics.heightForStrength(AgilityJumpPhysics.VANILLA_JUMP_STRENGTH);
    double safeMinimum = Double.isFinite(minimumHeight) ? minimumHeight : vanillaHeight;
    double safeMaximum = Double.isFinite(maximumHeight) ? maximumHeight : safeMinimum;
    double lower = Math.max(vanillaHeight, Math.min(safeMinimum, safeMaximum));
    double upper = Math.max(lower, Math.max(safeMinimum, safeMaximum));
    if (maxLevel <= 1) {
      return upper;
    }

    double progress = (double) (Math.max(1, level) - 1) / (maxLevel - 1);
    return lower + ((upper - lower) * progress);
  }

  public double getJumpHeight(int level) {
    return jumpHeight(getConfig().minimumJumpHeight, getConfig().maximumJumpHeight, level, getMaxLevel());
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, CONTROL, HEIGHT);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    PlayerRef p = player.player();
    AgilityHighJump.remove(this, p);
    if (hasActiveAdaptation(p) && (charging(p) || preference(p, CONTROL) == Control.EVERY_JUMP)) {
      applyBoost(p);
    }
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getJumpHeight(level), 2), 1);
  }

  private void reconcileJump(PlayerRef p) {
    if (isPlayerEnabled(p) && getActiveLevel(p) > 0 && (charging(p) || preference(p, CONTROL) == Control.EVERY_JUMP)) {
      applyBoost(p);
    } else {
      AgilityHighJump.remove(this, p);
    }
  }

  static double personalJumpHeight(double earnedHeight, double fraction) {
    double baseline = AgilityJumpPhysics.heightForStrength(AgilityJumpPhysics.VANILLA_JUMP_STRENGTH);
    return baseline + Math.max(0D, earnedHeight - baseline) * Math.max(0D, Math.min(1D, fraction));
  }

  private void applyBoost(PlayerRef p) {
    AgilityHighJump.apply(this, p, scaledHeight(p,
        personalJumpHeight(getJumpHeight(getActiveLevel(p)), preference(p, HEIGHT).multiplier())));
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef p = e.player();
    if (!BindingRoute.vanilla(p, AgilityDeclarations.SUPER_JUMP)) {
      return;
    }
    if (!e.isSneaking() && preference(p, CONTROL) == Control.SNEAK) {
      AgilityHighJump.remove(this, p);
      return;
    }
    withAdaptedPlayer(p, e, () -> charge(p));
  }

  private void chargeEnd(PlayerRef p) {
    if (preference(p, CONTROL) == Control.SNEAK) {
      AgilityHighJump.remove(this, p);
      return;
    }
    withAdaptedPlayer(p, () -> charge(p));
  }

  private void chargeStart(PlayerRef p) {
    withAdaptedPlayer(p, () -> charge(p));
  }

  private void charge(PlayerRef p) {
    if (hasActiveAdaptation(p) && canUse(p)) {
      applyBoost(p);
    }
    if (p.isOnGround()) {
      AgilityHighJump.crouch(this, p);
    }
  }

  @Handle
  public void on(PlayerGameModeChangeEvent e) {
    GameMode mode = e.newGameMode();
    if (mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE) {
      AgilityHighJump.remove(this, e.player());
    }
  }

  @Handle
  public void on(PlayerChangedWorldEvent e) {
    PlayerRef p = e.player();
    if (!hasActiveAdaptation(p)) {
      AgilityHighJump.remove(this, p);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerJumpEvent e) {
    PlayerRef p = e.player();
    if (!hasActiveAdaptation(p) || (preference(p, CONTROL) == Control.SNEAK && !charging(p))) {
      return;
    }

    handleJump(p, e);
  }

  private void handleJump(PlayerRef p, Cancellable e) {
    withPlayerThread(p, e, () -> {
      if (!hasActiveAdaptation(p) || !canUse(p)) {
        AgilityHighJump.remove(this, p);
        return;
      }

      applyBoost(p);
      for (Consumer<PlayerRef> watcher : JUMP_WATCHERS) {
        watcher.accept(p);
      }

      UUID id = p.uuid();
      long cooldownMillis = AgilityRecharge.scale(this, p, SkillAgility.flowCooldown(this, p, 1000L));
      if (!cooldowns.isReady(id, cooldownMillis)) {
        return;
      }

      cooldowns.mark(id, cooldownMillis);
      addStat(p, "agility.super-jump.jumps", 1);
      SkillAgility.flow(this, p, "super-jump");

      AgilityHighJump.burst(this, p, getJumpHeight(getActiveLevel(p)));
      if (masterworked(p)) {
        launches.put(id, System.currentTimeMillis());
      }
    });
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    if (launches.isEmpty()) {
      return;
    }
    PlayerRef p = e.player();
    Long launchedAt = launches.get(p.uuid());
    if (launchedAt == null || !p.isOnGround() || System.currentTimeMillis() - launchedAt < LIFTOFF_MILLIS) {
      return;
    }
    // Two ticks later, so the landing's own fall damage is still covered.
    if (!AdaptApi.scheduler().runEntity(p, () -> launches.remove(p.uuid(), launchedAt), 2)) {
      launches.remove(p.uuid(), launchedAt);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef p) || e.cause() != DamageCause.FALL) {
      return;
    }
    Long launchedAt = launches.remove(p.uuid());
    if (launchedAt == null || System.currentTimeMillis() - launchedAt > getConfig().masterworkLandingGraceMillis
        || !masterworked(p)) {
      return;
    }
    e.setCancelled(true);
    p.setFallDistance(0);
  }


  @ConfigDescription("Sneak and jump for exceptional height advantage.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Jump apex in blocks at level 1.", impact = "Higher values make the first super-jump level rise further.")
    double minimumJumpHeight = 1.5D;
    @ConfigDoc(value = "Jump apex in blocks at the configured maximum level.", impact = "Higher values make the final super-jump level rise further.")
    double maximumJumpHeight = 3.75D;
    @ConfigDoc(value = "Milliseconds after a masterworked Super Jump within which its landing takes no fall damage.", impact = "Higher values cover longer falls after the jump; the cover ends at the first landing either way.")
    long masterworkLandingGraceMillis = 5000L;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = SUPER_JUMP_LEVELS;
      initialCost = 2;
    }
  }

  public enum Control { SNEAK, EVERY_JUMP }


  static void crouchFx(Adaptation<?> owner, PlayerRef p) {
    Fx.cue(owner, p, FxCue.of(AgilityMotionIds.CUE_SUPER_JUMP_CHARGE), FxPriority.GAMEPLAY,
        FxKind.FUNCTIONAL, p, (FxEmitter fx) -> {
          fx.particle(Particles.blockCrack(p.location().world().blockAt(p.location()).relative(BlockFace.DOWN).state()),
              3, 0, 0.06, 0, 0.12, 0.02);
          fx.sound(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.3F, 0.35F);
        });
  }

  static void burstFx(Adaptation<?> owner, PlayerRef p, double apexHeight) {
    float topPitch = (float) Math.min(2.0D, 1.4D + apexHeight);
    double shockRadius = Math.max(0.6D, apexHeight * 1.5D);
    Loc at = p.location();
    FxCue cue = new FxCue(AgilityMotionIds.CUE_SUPER_JUMP, FxArgs.builder().number("apex", apexHeight)
        .number("radius", shockRadius).vector("ground", new Vec3(at.x(), at.y(), at.z()))
        .id("floor", at.world().blockAt(at).relative(BlockFace.DOWN).state().type()).build());
    Fx.cue(owner, p, cue, FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
      MotionRigs.crack(owner, at, Math.min(1.6D, shockRadius), 22, FxKind.AESTHETIC, p);
      fx.particle(Particles.blockCrack(at.world().blockAt(at).relative(BlockFace.DOWN).state()), 8, 0, 0.1D, 0, 0.3D, 0.1D)
        .chord(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 1.25F, 0.7F, Sounds.ITEM_ARMOR_EQUIP_LEATHER, 1.25F, topPitch, Sounds.ENTITY_ILLUSIONER_CAST_SPELL, 0.3F, 0.7F);
    });
  }
}
