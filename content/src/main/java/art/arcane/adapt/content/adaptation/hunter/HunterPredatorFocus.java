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

package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;


public class HunterPredatorFocus extends SimpleAdaptation<HunterPredatorFocus.Config> {
  public static final Id ID = Id.adapt("hunter/predator_focus");
  private static final Rgb FOCUS_RED = new Rgb(190, 40, 40);
  private static final List<ApexPredator.RampHook> RAMP_HOOKS = new CopyOnWriteArrayList<>();
  final HunterRamp ramps = new HunterRamp(playerState());
  private final Map<UUID, Map<UUID, Kept>> kept = playerState();

  public HunterPredatorFocus() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("target"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("target"))
        .key("challenge_hunter_predator_focus_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("spyglass"))
            .key("challenge_hunter_predator_focus_5k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_hunter_predator_focus_500", "hunter.predator-focus.ramped-hits", 500, 400);
    registerMilestone("challenge_hunter_predator_focus_5k", "hunter.predator-focus.ramped-hits", 5000, 1500);
  }

  @Override
  public void addStats(int level, StatLines v) {
    int cap = getRampCap(level);
    statLore(v, cap, 1);
    statLore(v, TextFormat.YELLOW, "+ ", Format.pc(getConfig().perStackBonus, 0), 2);
    statLore(v, TextFormat.GREEN, "+ ", Format.pc(getConfig().perStackBonus * Math.max(0, cap - 1), 0), 3);
  }

  public int getRampCap(int level) {
    return Math.max(1, getConfig().rampCapBase + (int) Math.round(getLevelPercent(level) * getConfig().rampCapFactor));
  }

  public long getDecayMillis() {
    return getConfig().decayMillis;
  }

  /**
   * Consulted when this ramp starts on a new target (raise the start) and when the target changes (keep the stacks).
   * One hook per class: registering a hook of the same class replaces it.
   */
  public static void ramp(ApexPredator.RampHook hook) {
    RAMP_HOOKS.removeIf((ApexPredator.RampHook existing) -> existing.getClass() == hook.getClass());
    RAMP_HOOKS.add(hook);
  }

  /** Sets the player's Predator Focus ramp on {@code target} to {@code stacks}, capped; nothing without it. */
  public static void setStacks(PlayerRef player, LivingRef target, int stacks) {
    Adaptation<?> adaptation = AdaptApi.content().adaptation(ID).orElse(null);
    if (!(adaptation instanceof HunterPredatorFocus focus) || !focus.isEnabled()) {
      return;
    }
    int level = focus.getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    int cap = focus.getRampCap(level);
    int set = Math.min(cap, Math.max(0, stacks));
    focus.ramps.set(player.uuid(), target.uuid(), set, System.currentTimeMillis());
    HunterRamp.reticle(player, target, set, cap, focus.getDecayMillis());
  }

  /** Counts one hit by {@code owner} on {@code target} into the owner's ramp, as a strike of their own would. */
  public void addStack(PlayerRef owner, LivingRef target) {
    int level = getActiveLevel(owner);
    if (level <= 0) {
      return;
    }
    int cap = getRampCap(level);
    int stacks = ramps.hit(owner.uuid(), target.uuid(), cap, 1, getConfig().decayMillis, System.currentTimeMillis());
    HunterRamp.reticle(owner, target, stacks, cap, getConfig().decayMillis);
  }

  /** The damage bonus the owner's ramp gives against {@code target} now, as a fraction; 0 without one. */
  public double bonus(PlayerRef owner, LivingRef target) {
    if (getActiveLevel(owner) <= 0) {
      return 0D;
    }
    int stacks = ramps.stacks(owner.uuid(), target.uuid(), getConfig().decayMillis, System.currentTimeMillis());
    return HunterRamp.damageMultiplier(stacks, getConfig().perStackBonus) - 1D;
  }

  /** The living creature the hunter last struck within {@code withinMillis}, or null. */
  public @Nullable LivingRef lastTarget(PlayerRef hunter, long withinMillis) {
    UUID target = ramps.target(hunter.uuid(), withinMillis, System.currentTimeMillis());
    if (target == null) {
      return null;
    }
    EntityRef entity = AdaptApi.platform().host().entity(target);
    return entity instanceof LivingRef living && living.isValid() && !living.isDead() ? living : null;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    AttackContext attack = resolveAttackContext(e);
    if (attack == null || !HunterRamp.ramps(e)) {
      return;
    }

    PlayerRef p = attack.attacker();
    EntityRef target = attack.target();
    int cap = getRampCap(attack.level());
    long now = System.currentTimeMillis();

    boolean masterwork = masterworked(p);
    if (masterwork) {
      restoreKept(p.uuid(), target.uuid(), now);
    }
    long decay = getConfig().decayMillis;
    boolean fresh = ramps.stacks(p.uuid(), target.uuid(), decay, now) <= 0;
    if (fresh && !RAMP_HOOKS.isEmpty()) {
      carry(p, target, cap, now);
      fresh = ramps.stacks(p.uuid(), target.uuid(), decay, now) <= 0;
    }
    int stacks = ramps.hit(p.uuid(), target.uuid(), cap, 1, decay, now);
    if (fresh && !RAMP_HOOKS.isEmpty() && target instanceof LivingRef living) {
      for (ApexPredator.RampHook hook : RAMP_HOOKS) {
        stacks = Math.max(stacks, Math.min(cap, hook.start(p, living, stacks)));
      }
      ramps.set(p.uuid(), target.uuid(), stacks, now);
    }
    if (fresh && stacks < cap && target instanceof LivingRef snared && Stalker.pounces(this, p, snared)) {
      stacks = cap;
      ramps.set(p.uuid(), target.uuid(), stacks, now);
      Stalker.pounceFx(this, p, snared);
    }
    if (masterwork) {
      keep(p.uuid(), target.uuid(), stacks, now);
    }
    HudStatus.duration(p.uuid(), this, now, getConfig().decayMillis, stacks, cap);
    HunterRamp.reticle(p, target, stacks, cap, getConfig().decayMillis);

    double multiplier = HunterRamp.damageMultiplier(stacks, getConfig().perStackBonus);
    if (multiplier <= 1.0D) {
      return;
    }

    e.setDamage(e.damage() * multiplier);
    addStat(p, "hunter.predator-focus.ramped-hits", 1);
    if (MobOrigin.paysKillReward(getSkill(), p, target)) {
      xpSilent(p, getConfig().xpPerRampedHit);
    }

    if (stacks >= cap && target instanceof LivingRef victim) {
      Loc center = victim.location().add(0, victim.height() * 0.5D, 0);
      cue(center, FxCue.of(HunterFidelity.CUE_FOCUS_LOCK), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter emitter) -> emitter
          .dustBurst(FOCUS_RED, 8, 0.3D, 1.2F)
          .particle(Particles.CRIT, 5, 0, 0.25D, 0, 0.3D, 0.0D)
          .chord(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.6F, 1.5F, Sounds.BLOCK_NOTE_BLOCK_PLING, 0.4F, 1.9F));
    }
  }

  /** Keeps the live stacks across a target change when a ramp hook carries them. */
  private void carry(PlayerRef p, EntityRef target, int cap, long now) {
    UUID previous = ramps.target(p.uuid(), getConfig().decayMillis, now);
    if (previous == null || previous.equals(target.uuid()) || !(target instanceof LivingRef to)
        || !(AdaptApi.platform().host().entity(previous) instanceof LivingRef from)) {
      return;
    }
    int stacks = ramps.stacks(p.uuid(), previous, getConfig().decayMillis, now);
    for (ApexPredator.RampHook hook : RAMP_HOOKS) {
      if (stacks > 0 && hook.carry(p, from, to)) {
        ramps.set(p.uuid(), target.uuid(), Math.min(cap, stacks), now);
        return;
      }
    }
  }

  @Override
  public void onMasterworkChanged(PlayerRef player, boolean masterworked) {
    if (!masterworked) {
      kept.remove(player.uuid());
    }
  }

  /** Masterwork: picks the ramp back up at the stacks this mob held when the player last struck it. */
  private void restoreKept(UUID playerId, UUID targetId, long now) {
    Map<UUID, Kept> memory = kept.get(playerId);
    if (memory == null) {
      return;
    }
    Kept stored;
    synchronized (memory) {
      stored = memory.get(targetId);
    }
    if (stored != null && now - stored.at() <= getConfig().masterworkKeptMillis
        && ramps.stacks(playerId, targetId, getConfig().decayMillis, now) < stored.stacks()) {
      ramps.set(playerId, targetId, stored.stacks(), now);
    }
  }

  private void keep(UUID playerId, UUID targetId, int stacks, long now) {
    Map<UUID, Kept> memory = kept.computeIfAbsent(playerId, (UUID ignored) -> new LinkedHashMap<>());
    synchronized (memory) {
      memory.remove(targetId);
      memory.put(targetId, new Kept(stacks, now));
      while (memory.size() > getConfig().masterworkKeptTargets) {
        memory.remove(memory.keySet().iterator().next());
      }
    }
  }

  private record Kept(int stacks, long at) {
  }

  @ConfigDescription("Repeated strikes on the same target ramp your damage; switching targets resets the ramp.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Bonus melee damage added per ramp stack for the Hunter Predator Focus adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double perStackBonus = 0.07;
    @ConfigDoc(value = "Base ramp stack cap before level scaling for the Hunter Predator Focus adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int rampCapBase = 3;
    @ConfigDoc(value = "Additional ramp stack cap gained across levels for the Hunter Predator Focus adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double rampCapFactor = 6;
    @ConfigDoc(value = "Milliseconds of inactivity before the ramp decays for the Hunter Predator Focus adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    long decayMillis = 3500;
    @ConfigDoc(value = "Silent xp granted per ramped hit for the Hunter Predator Focus adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerRampedHit = 2;
    @ConfigDoc(value = "Milliseconds a masterworked Hunter keeps a mob's ramp stacks after switching away from it.", impact = "Higher values let you leave a target longer and resume its ramp.")
    long masterworkKeptMillis = 20000;
    @ConfigDoc(value = "Mobs whose ramp stacks a masterworked Hunter keeps at once.", impact = "Higher values juggle more targets.")
    int masterworkKeptTargets = 4;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
