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

package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

public class UnarmedShockwaveClap extends SimpleAdaptation<UnarmedShockwaveClap.Config> {
  public static final Id ID = Id.adapt("unarmed/shockwave_clap");
  private static final Rgb WAVE_COLOR = new Rgb(255, 255, 255);
  private static final int SHOCK_TRAVEL_TICKS = 8;
  private static final Set<BiConsumer<PlayerRef, Vec3>> CLAPS = ConcurrentHashMap.newKeySet();
  private static final Set<BiConsumer<PlayerRef, List<LivingRef>>> CLAPPED = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Long> nextClapAt = playerState();
  private final Cooldowns failCue = cooldowns();
  private Subscription clapKey = Subscription.NONE;
  private final UnarmedShockwave shockwave = new UnarmedShockwave(this, (PlayerRef player, List<LivingRef> hits) -> {
    int paying = 0;
    for (LivingRef hit : hits) {
      if (UnarmedXp.pays(this, player, hit)) {
        paying++;
      }
    }
    xp(player, getConfig().xpPerTargetHit * paying);
    addStat(player, "unarmed.shockwave-clap.mobs-clapped", hits.size());
    UnarmedHolds.shoved(player, hits);
    for (BiConsumer<PlayerRef, List<LivingRef>> watcher : CLAPPED) {
      watcher.accept(player, hits);
    }
  });

  public UnarmedShockwaveClap() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("note_block"));
    setInterval(5230);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_ingot"))
        .key("challenge_unarmed_clap_250")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond"))
            .key("challenge_unarmed_clap_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_unarmed_clap_250", "unarmed.shockwave-clap.mobs-clapped", 250, 400);
    registerMilestone("challenge_unarmed_clap_2500", "unarmed.shockwave-clap.mobs-clapped", 2500, 1500);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, UnarmedPreferences.AIRBORNE, UnarmedPreferences.HUNGER, UnarmedPreferences.TARGETS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getRange(level), 1), 1);
    statLore(v, Format.f(getForce(level), 1), 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration((double) getCooldownMillis(level), 1), 3);
    statLore(v, TextFormat.RED, "- ", getConfig().hungerCost, 4);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if (action != InteractAction.LEFT_CLICK_AIR && action != InteractAction.LEFT_CLICK_BLOCK) {
      return;
    }

    PlayerRef p = e.player();
    if (p.isSneaking() && BindingRoute.vanilla(p, UnarmedDeclarations.CLAP)) {
      clap(p);
    }
  }

  @Override
  protected void onRuntimeActivated() {
    clapKey = BindingRoute.on(this, UnarmedDeclarations.CLAP, this::clap);
  }

  @Override
  public void unregister() {
    clapKey.cancel();
    super.unregister();
  }

  private void clap(PlayerRef p) {
    if (preferenceEnabled(p, UnarmedPreferences.AIRBORNE) && p.isOnGround()) {
      return;
    }

    if (!UnarmedHands.bare(p)) {
      return;
    }

    UUID id = p.uuid();
    long now = System.currentTimeMillis();
    Long next = nextClapAt.get(id);
    if (next != null && now < next) {
      playBlocked(p);
      return;
    }

    int hungerCost = getConfig().hungerCost;
    if (!preference(p, UnarmedPreferences.HUNGER).permits(p.foodLevel(), hungerCost)) {
      playBlocked(p);
      return;
    }

    Adaptation.BlockActionContext context = resolveInteractContext(p, p.location());
    if (context == null) {
      return;
    }

    int level = context.level();
    long cooldownMillis = getCooldownMillis(level);
    nextClapAt.put(id, now + cooldownMillis);
    HudStatus.cooldown(id, this, now, cooldownMillis);
    p.setFoodLevel(Math.max(0, p.foodLevel() - hungerCost));

    fire(p, level, masterworked(p) ? getConfig().masterworkDamage : 0D, getForce(level));
    addStat(p, "unarmed.shockwave-clap.claps", 1);
    Vec3 look = p.location().direction().normalize();
    for (BiConsumer<PlayerRef, Vec3> listener : CLAPS) {
      listener.accept(p, look);
    }
  }

  /**
   * Fires the clap cone now with {@code damage} to each creature and {@code knockback} instead of the level's force,
   * paying hunger only when {@code chargeHunger} is true. Skips the cooldown and the airborne rule; false without this
   * adaptation, in a protected place, or when the hunger cannot be paid.
   */
  public boolean release(PlayerRef p, double damage, double knockback, boolean chargeHunger) {
    Adaptation.BlockActionContext context = resolveInteractContext(p, p.location());
    if (context == null) {
      return false;
    }
    int hungerCost = getConfig().hungerCost;
    if (chargeHunger) {
      if (!preference(p, UnarmedPreferences.HUNGER).permits(p.foodLevel(), hungerCost)) {
        return false;
      }
      p.setFoodLevel(Math.max(0, p.foodLevel() - hungerCost));
    }
    fire(p, context.level(), damage, knockback);
    return true;
  }

  /** Told after each clap that paid its hunger and cooldown, with the player's look direction. */
  public static Subscription onClap(BiConsumer<PlayerRef, Vec3> listener) {
    CLAPS.add(listener);
    return () -> CLAPS.remove(listener);
  }

  /** Told after a clap settles, with the creatures it pushed; not told when it pushed none. */
  public static Subscription watch(BiConsumer<PlayerRef, List<LivingRef>> clapped) {
    CLAPPED.add(clapped);
    return () -> CLAPPED.remove(clapped);
  }

  private void fire(PlayerRef p, int level, double damage, double force) {
    Loc origin = p.location();
    int candidateLimit = UnarmedShockwave.candidateLimit(getConfig().maxCandidatesPerActivation);
    shockwave.release(new UnarmedShockwave.Wave(p, origin, origin.direction().normalize(), getRange(level),
        force, getUpwardForce(level), damage, getConfig().coneDotThreshold, candidateLimit,
        UnarmedShockwave.affectedLimit(getConfig().maxAffectedPerActivation, candidateLimit),
        UnarmedShockwave.targetFxLimit(getConfig().maxTargetFxPerActivation), Set.of(p.uuid())));
  }

  static void waveFx(Adaptation<?> owner, PlayerRef cause, Loc origin, Vec3 look, double range, double coneDot) {
    boolean ring = look.lengthSquared() < 1.0E-6D;
    if (ring && ShockPort.current().shock(origin, new ShockSpec(range, 1.0D, SHOCK_TRAVEL_TICKS, cause))) {
      Fx.now(owner, origin, FxPriority.COMBAT, FxKind.AESTHETIC, cause)
          .chord(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 1.0F, 0.6F, Sounds.ENTITY_GENERIC_EXPLODE, 0.4F, 0.7F);
      return;
    }
    FxArgs args = FxArgs.builder().vector("look", look).number("range", range).flag("ring", ring).build();
    Fx.cue(owner, origin, new FxCue(UnarmedDeclarations.cue("clap"), args), FxPriority.COMBAT, FxKind.AESTHETIC, cause,
        (FxEmitter fx) -> fx.chord(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 1.0F, 0.6F, Sounds.BLOCK_BELL_RESONATE, 0.7F, 1.4F,
                Sounds.ENTITY_GENERIC_EXPLODE, 0.4F, 0.7F)
            .particle(Particles.SWEEP_ATTACK, 1, look.x() * 1.2D, 0.3D, look.z() * 1.2D, 0, 0));
    Vec3 flat = new Vec3(look.x(), 0D, look.z());
    double coneDegrees = 2.0D * Math.toDegrees(Math.acos(Math.max(-1.0D, Math.min(1.0D, coneDot))));
    if (!ring && flat.lengthSquared() > 1.0E-6D && ShockPort.current().shock(origin,
        new ShockSpec(range, 1.0D, SHOCK_TRAVEL_TICKS, cause).cone(flat.normalize(), coneDegrees))) {
      return;
    }
    if (ShockPort.current().available()) {
      return;
    }
    Looks.wave(owner, origin, 0.4D, 0.4D + range, 7, WAVE_COLOR, FxKind.FUNCTIONAL, cause);
  }

  static void impactFx(Adaptation<?> owner, PlayerRef cause, Loc targetLocation) {
    FxArgs push = FxArgs.builder().vector("direction", targetLocation.position().subtract(cause.location().position())).build();
    Fx.cue(owner, targetLocation.add(0, 1, 0), new FxCue(UnarmedDeclarations.cue("clap_impact"), push), FxPriority.COMBAT,
        FxKind.AESTHETIC, cause, (FxEmitter fx) -> fx.particle(Particles.CLOUD, 3, 0, 0, 0, 0.15D, 0.03D));
  }

  private void playBlocked(PlayerRef p) {
    if (!failCue.isReady(p.uuid(), 700L)) {
      return;
    }

    failCue.mark(p.uuid());
    cue(p.eyeLocation(), new FxCue(UnarmedDeclarations.cue("clap_fizzle"), FxArgs.builder()
        .vector("direction", p.eyeLocation().direction()).build()), FxPriority.TRANSITION, FxKind.FUNCTIONAL, p,
        (FxEmitter fallback) -> fallback
            .particle(Particles.SMOKE, 2, 0, 0, 0, 0.05D, 0.01D)
            .sound(Sounds.BLOCK_NOTE_BLOCK_HAT, 0.25F, 0.5F));
  }

  private double getRange(int level) {
    return getConfig().rangeBase + (getLevelPercent(level) * getConfig().rangeFactor);
  }

  private double getForce(int level) {
    return getConfig().forceBase + (getLevelPercent(level) * getConfig().forceFactor);
  }

  private double getUpwardForce(int level) {
    return getConfig().upwardForceBase + (getLevelPercent(level) * getConfig().upwardForceFactor);
  }

  private long getCooldownMillis(int level) {
    return Math.max(1000L, (long) Math.round(getConfig().cooldownMillisBase - (getLevelPercent(level) * getConfig().cooldownMillisFactor)));
  }

  @ConfigDescription("Sneak and punch the air to clap a shockwave that knocks back enemies in a cone.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base shockwave range in blocks at level 1.", impact = "Higher values let the clap reach more distant enemies.")
    double rangeBase = 3.5;
    @ConfigDoc(value = "Additional shockwave range granted at max level.", impact = "Higher values extend the clap reach as levels increase.")
    double rangeFactor = 3;
    @ConfigDoc(value = "Base knockback force at level 1.", impact = "Higher values launch enemies further.")
    double forceBase = 0.8;
    @ConfigDoc(value = "Additional knockback force granted at max level.", impact = "Higher values launch enemies further as levels increase.")
    double forceFactor = 1.2;
    @ConfigDoc(value = "Base upward knockback component at level 1.", impact = "Higher values pop enemies into the air more.")
    double upwardForceBase = 0.25;
    @ConfigDoc(value = "Additional upward knockback granted at max level.", impact = "Higher values pop enemies higher as levels increase.")
    double upwardForceFactor = 0.2;
    @ConfigDoc(value = "Look-direction dot threshold that defines the cone width.", impact = "Lower values widen the cone; higher values narrow it.")
    double coneDotThreshold = 0.45;
    @ConfigDoc(value = "Base clap cooldown in milliseconds at level 1.", impact = "Higher values make the ability usable less often.")
    double cooldownMillisBase = 10000;
    @ConfigDoc(value = "Cooldown reduction in milliseconds granted at max level.", impact = "Higher values make the ability recharge faster as levels increase.")
    double cooldownMillisFactor = 6000;
    @ConfigDoc(value = "Hunger points consumed per shockwave clap.", impact = "Higher values drain more food per clap; activation fails when food is below the cost. Set to 0 to disable the hunger cost.")
    int hungerCost = 2;
    @ConfigDoc(value = "XP granted per enemy knocked back by a clap.", impact = "Higher values speed up unarmed skill progression from claps.")
    double xpPerTargetHit = 14;
    @ConfigDoc(value = "Maximum living targets inspected by one shockwave clap.", impact = "Lower values reduce dense-entity scheduling; values are clamped to an absolute maximum of 32.")
    int maxCandidatesPerActivation = 16;
    @ConfigDoc(value = "Maximum living targets knocked back by one shockwave clap.", impact = "Lower values cap combat work and rewards in dense groups; values are clamped to an absolute maximum of 16.")
    int maxAffectedPerActivation = 12;
    @ConfigDoc(value = "Maximum knocked-back targets that receive individual cloud particles.", impact = "Lower values reduce particle dispatch while preserving the main shockwave; values are clamped to an absolute maximum of 12.")
    int maxTargetFxPerActivation = 8;
    @ConfigDoc(value = "Damage a masterworked clap deals to every enemy it pushes.", impact = "Higher values make the clap hurt as well as push.")
    double masterworkDamage = 2;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
