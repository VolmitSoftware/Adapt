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

package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.xp.CombatXp;
import art.arcane.adapt.content.mutation.pairs.swords.SwordsKit;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

public class SwordsExecutionersEdge extends SimpleAdaptation<SwordsExecutionersEdge.Config> {
  public static final Id ID = Id.adapt("sword/executioners_edge");
  private static final Rgb EXECUTE_RED = Rgb.of(0xB00000);

  public SwordsExecutionersEdge() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("stone_sword"));
    setInterval(1900);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_sword"))
        .key("challenge_swords_execute_200")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("netherite_sword"))
            .key("challenge_swords_execute_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_swords_execute_200", "swords.executioners-edge.executions", 200, 400);
    registerMilestone("challenge_swords_execute_2500", "swords.executioners-edge.executions", 2500, 1500);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("netherite_axe"))
        .key("challenge_swords_execute_5in10")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getBonusDamage(level), 0), 1);
    statLore(v, Format.pc(getThreshold(level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = SwordsHits.melee(this, e);
    if (combat == null) {
      return;
    }

    PlayerRef p = combat.attacker();
    LivingRef target = combat.target();

    if (!executes(target, combat.level())) {
      return;
    }

    double multiplier = 1D + getBonusDamage(combat.level());
    e.setDamage(e.damage() * multiplier);
    boolean lethal = e.finalDamage() >= target.health();
    if (lethal && masterworked(p)) {
      AdaptApi.scheduler().runEntity(p, () -> armRiposte(p), 1L);
    }
    Loc center = target.location().add(0, 1, 0);
    cue(center, executeCue(lethal, null, p.location().direction()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter burst) -> {
      burst.particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0, 0)
          .particle(Particles.CRIT, 12, 0, 0, 0, 0.3D, 0.1D)
          .particle(Particles.DAMAGE_INDICATOR, 4, 0, 0, 0, 0.1D, 0.05D)
          .dustBurst(EXECUTE_RED, 6, 0.35D, 1.1F)
          .chord(Sounds.BLOCK_NOTE_BLOCK_PLING, 0.5F, 1.4F, Sounds.ENTITY_PLAYER_ATTACK_CRIT, 1F, 0.7F, Sounds.BLOCK_ANVIL_LAND, 0.35F, 1.6F);
      if (lethal) {
        GearRigs.shock(this, target.location(), 1.4D, 0.2D, Id.minecraft("soul_soil"), 8, FxKind.AESTHETIC, p, GearRigs.FALLBACK);
        timeline(target.location(), FxKind.AESTHETIC, p)
            .duration(4)
            .priority(FxPriority.COMBAT)
            .cullRadius(24D)
            .frame((fx, tick, progress) -> {
              if (tick == 0) {
                fx.sound(Sounds.ITEM_TRIDENT_RETURN, 0.5F, 0.6F);
              }
            })
            .start();
      }
    });
    xp(p, CombatXp.effectiveDamage(e.damage(), target.health()) * getConfig().xpPerBuffedDamage);
    addStat(p, "swords.executioners-edge.executions", 1);

    long now = System.currentTimeMillis();
    long windowStart = getStorageLong(p, "executeWindowStart", 0L);
    int windowCount = getStorageInt(p, "executeWindowCount", 0);
    if (now - windowStart > 10000L) {
      windowStart = now;
      windowCount = 1;
    } else {
      windowCount++;
    }
    setStorage(p, "executeWindowStart", windowStart);
    setStorage(p, "executeWindowCount", windowCount);
    if (windowCount >= 5 && grantOnce(p, "challenge_swords_execute_5in10")) {
      cue(p.location().add(0, 1, 0), new FxCue(SwordsDeclarations.CUE_CHALLENGE, FxArgs.builder().integer("variant", 2).build()),
          FxPriority.TRANSITION, FxKind.AESTHETIC, p, (FxEmitter emitter) -> emitter
              .burst(Particles.TOTEM, 10, 0.4D)
              .particle(Particles.FLASH, 1, 0, 0, 0, 0, 0)
              .sound(Sounds.UI_TOAST_CHALLENGE_COMPLETE, 0.6F, 1F));
    }
  }

  /**
   * Masterwork: a killing execution arms the player's Riposte Window for its full window. Runs a tick after the kill so
   * Riposte Window, which handles the same hit, cannot spend it on the killing blow.
   */
  private static void armRiposte(PlayerRef p) {
    SwordsRiposteWindow riposte = SwordsKit.riposteWindow();
    if (riposte == null) {
      return;
    }
    int level = riposte.getActiveLevel(p);
    if (level <= 0) {
      return;
    }
    long millis = riposte.getWindowMillis(level);
    if (SwordsKit.armRiposte(p, millis)) {
      HudStatus.duration(p.uuid(), riposte, System.currentTimeMillis(), millis);
    }
  }

  /** The execution bonus share at the owner's level when {@code target} is under its threshold, else 0. */
  public double bonus(PlayerRef owner, LivingRef target) {
    int level = getActiveLevel(owner);
    return level > 0 && executes(target, level) ? getBonusDamage(level) : 0D;
  }

  /** The low-health bonus share against {@code target} at the player's level, 0 above the threshold. */
  public double executeBonus(PlayerRef player, LivingRef target) {
    return bonus(player, target);
  }

  /** Whether {@code target} is low enough for an execution at {@code level}. */
  boolean executes(LivingRef target, int level) {
    double maxHealth = SwordDuels.maxHealth(target);
    return maxHealth > 0 && Math.max(0, target.health() / maxHealth) <= getThreshold(level);
  }

  /** The execute cue: a short hit-stop, a slash across the target, and on a kill the collapsing soul ring. */
  public static FxCue executeCue(boolean lethal, @Nullable Rgb tint, Vec3 direction) {
    FxArgs.Builder args = FxArgs.builder().flag("lethal", lethal).integer("hitstop_ticks", 3).vector("direction", direction);
    if (tint != null) {
      args.color("tint", tint);
    }
    return new FxCue(SwordsDeclarations.CUE_EXECUTE, args.build());
  }

  public double getBonusDamage(int level) {
    return getConfig().bonusDamageBase + (getLevelPercent(level) * getConfig().bonusDamageFactor);
  }

  private double getThreshold(int level) {
    return Math.min(getConfig().maxThreshold, getConfig().thresholdBase + (getLevelPercent(level) * getConfig().thresholdFactor));
  }


  @ConfigDescription("Sword strikes deal bonus damage to low-health targets.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Bonus Damage Base for the Swords Executioners Edge adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusDamageBase = 0.08;
    @ConfigDoc(value = "Controls Bonus Damage Factor for the Swords Executioners Edge adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double bonusDamageFactor = 0.42;
    @ConfigDoc(value = "Controls Threshold Base for the Swords Executioners Edge adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double thresholdBase = 0.22;
    @ConfigDoc(value = "Controls Threshold Factor for the Swords Executioners Edge adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double thresholdFactor = 0.33;
    @ConfigDoc(value = "Controls Max Threshold for the Swords Executioners Edge adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxThreshold = 0.65;
    @ConfigDoc(value = "Controls Xp Per Buffed Damage for the Swords Executioners Edge adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerBuffedDamage = 1.9;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 6;
      initialCost = 2;
    }
  }
}
