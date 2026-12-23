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
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

public class HunterAdrenaline extends SimpleAdaptation<HunterAdrenaline.Config> {
  public static final Id ID = Id.adapt("hunter/adrenaline");
  private static final Rgb LOW_HEALTH_RED = new Rgb(140, 0, 0);

  public HunterAdrenaline() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("leather_helmet"));
    setInterval(1911);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_sword"))
        .key("challenge_hunter_adrenaline_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("diamond_sword"))
            .key("challenge_hunter_adrenaline_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_hunter_adrenaline_100", "hunter.adrenaline.low-health-kills", 100, 400);
    registerMilestone("challenge_hunter_adrenaline_2500", "hunter.adrenaline.low-health-kills", 2500, 1500);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getDamage(level), 0), 1);
  }

  public double getDamage(int level) {
    return ((getLevelPercent(level) * getConfig().damageFactor) + getConfig().damageBase);
  }

  @Handle
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.AttackContext attack = resolveAttackContext(e);
    PlayerRef p;
    int level;
    if (attack != null) {
      p = attack.attacker();
      level = attack.level();
    } else {
      Adaptation.ProjectileContext shot = resolveProjectileContext(e);
      if (shot == null || !masterworked(shot.attacker())) {
        return;
      }
      p = shot.attacker();
      level = shot.level();
    }
    double hpp = p.health() / p.maxHealth();

    if (hpp >= 1) {
      return;
    }

    e.setDamage(e.damage() * (HunterStruck.lowHealthBonus(getDamage(level), hpp) + 1D));

    if (hpp >= 0.35D) {
      return;
    }

    boolean deep = hpp < 0.2D;
    if (deep) {
      HunterFidelity.sustain(p, new ScreenFx(AdaptIds.ScreenEffects.SCREEN_VIGNETTE, (float) Math.min(0.35D, 1.0D - hpp), 4,
          (int) Math.round(2 + hpp * 16), 8, HunterFidelity.BLOOD));
    }
    cue(p.eyeLocation().add(0, -0.4D, 0), new FxCue(HunterFidelity.CUE_ADRENALINE_PULSE,
            FxArgs.builder().number("deep", deep ? 0.4D : 0D).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter flare) -> {
          flare.dustBurst(LOW_HEALTH_RED, 7, 0.25D, 1.1F).sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.6F, 0.7F);
          if (deep) {
            flare.chord(Sounds.ENTITY_ZOGLIN_ATTACK, 0.25F, 1.6F, Sounds.BLOCK_NOTE_BLOCK_BASS, 0.4F, 0.5F);
          }
        });

    if (!(e.entity() instanceof LivingRef victim)) {
      return;
    }

    Loc victimCenter = victim.location().add(0, victim.height() * 0.5D, 0);
    cue(victimCenter, FxCue.of(HunterFidelity.CUE_ADRENALINE), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 3, 0.2D));

    if (victim.health() - e.finalDamage() > 0) {
      return;
    }

    addStat(p, "hunter.adrenaline.low-health-kills", 1);
    FxAttach kill = Fx.attach(this, p, new FxCue(HunterFidelity.CUE_ADRENALINE_KILL,
        FxArgs.builder().vector("at", victimCenter.position()).build()), FxKind.AESTHETIC, p);
    if (kill.active()) {
      AdaptApi.scheduler().runEntity(p, kill::end, 10);
    } else {
      Looks.gatherUncued(this, victimCenter.add(0, -0.6D, 0), 0.9D, 1.2D, 6, LOW_HEALTH_RED, FxKind.AESTHETIC, p);
      timeline(victimCenter, FxKind.AESTHETIC, p)
          .duration(4)
          .priority(FxPriority.COMBAT)
          .cullRadius(32)
          .frame((f, tick, progress) -> {
            if (tick == 0) {

              f.sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.7F, 0.9F);
            }
          })
          .start();
    }
  }


  @ConfigDescription("Deal more melee damage the lower your health is.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Damage Base for the Hunter Adrenaline adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damageBase = 0.12;
    @ConfigDoc(value = "Controls Damage Factor for the Hunter Adrenaline adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damageFactor = 0.21;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }
}
