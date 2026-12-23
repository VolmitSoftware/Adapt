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

import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.concurrent.ThreadLocalRandom;

public class HunterTrophySkinner extends SimpleAdaptation<HunterTrophySkinner.Config> {
  public static final Id ID = Id.adapt("hunter/trophy_skinner");
  public HunterTrophySkinner() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("zombie_head"));
    setInterval(2000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("skeleton_skull"))
        .key("challenge_hunter_trophy_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("zombie_head"))
            .key("challenge_hunter_trophy_heads_100")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_hunter_trophy_50", "hunter.trophy-skinner.trophies-collected", 50, 400);
    registerMilestone("challenge_hunter_trophy_heads_100", "hunter.trophy-skinner.heads-collected", 100, 1000);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getDropChance(level), 0), 1);
    statLore(v, Format.pc(getHeadChance(level), 0), 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.f(getMinimumRange(level), 1), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer == null || GolemKillCredit.isGolemKill(victim)
        || !hasActiveAdaptation(killer) || victim instanceof PlayerRef || !canDamageTarget(killer, victim)
        || Mutations.farmed(killer, victim)) {
      return;
    }

    int level = getActiveLevel(killer);
    HunterTrophies.Precision precision = HunterTrophies.precision(e, killer, getMinimumRange(level));
    if (!precision.precise()) {
      return;
    }

    Loc corpse = victim.location().add(0, victim.height() * 0.5D, 0);
    float markPitch = precision.projectileKill() ? 2.0F : 1.4F;
    FxAttach mark = Fx.attach(this, killer, new FxCue(HunterFidelity.CUE_PRECISE_MARK, FxArgs.builder()
        .vector("at", corpse.position()).vector("direction", killer.location().direction()).number("pitch", markPitch)
        .build()), FxKind.AESTHETIC, killer);
    if (mark.active()) {
      AdaptApi.scheduler().runEntity(killer, mark::end, 8);
    } else {
      Looks.gatherUncued(this, corpse.add(0, -0.4D, 0), 0.6D, 0.8D, 6, new Rgb(242, 193, 78), FxKind.AESTHETIC, killer);
      timeline(corpse, FxKind.AESTHETIC, killer)
          .duration(2)
          .priority(FxPriority.COMBAT)
          .cullRadius(32)
          .frame((f, tick, progress) -> {
            if (tick == 0) {

              f.chord(Sounds.BLOCK_NOTE_BLOCK_PLING, 0.7F, markPitch, Sounds.BLOCK_NOTE_BLOCK_HAT, 0.4F, 1.9F);
            }
          })
          .start();
    }

    HunterTrophies.DropOutcome outcome = HunterTrophies.decideDrops(
        ThreadLocalRandom.current().nextDouble(),
        ThreadLocalRandom.current().nextDouble(),
        getDropChance(level),
        getHeadChance(level)
    );
    if (!outcome.trophy() && !outcome.head()) {
      return;
    }

    if (outcome.trophy()) {
      ItemRef trophy = buildTrophyDrop(victim.type(), level, precision.projectileKill());
      if (trophy != null) {
        e.drops().add(trophy);
        addStat(killer, "hunter.trophy-skinner.trophies-collected", 1);
        xp(killer, getConfig().xpPerTrophy);
        cue(corpse, FxCue.of(HunterFidelity.CUE_TROPHY_POP), FxPriority.COMBAT, FxKind.AESTHETIC, killer,
            (FxEmitter emitter) -> emitter
            .particle(Particles.VILLAGER_HAPPY, 8, 0, 0.2D, 0, 0.3D, 0)
            .chord(Sounds.ENTITY_WOLF_SHAKE, 0.55F, 1.35F, Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.4F, 1.8F));
      }
    }

    if (outcome.head()) {
      ItemRef head = HunterTrophies.headDrop(victim.type(), !Mutations.farmed(killer, victim));
      if (head != null) {
        e.drops().add(head);
        addStat(killer, "hunter.trophy-skinner.heads-collected", 1);
        FxAttach crown = Fx.attach(this, killer, new FxCue(HunterFidelity.CUE_HEAD_TROPHY,
            FxArgs.builder().vector("at", corpse.position()).build()), FxKind.AESTHETIC, killer);
        if (crown.active()) {
          AdaptApi.scheduler().runEntity(killer, crown::end, 16);
        } else {
          timeline(corpse, FxKind.AESTHETIC, killer)
              .duration(3)
              .priority(FxPriority.TRANSITION)
              .cullRadius(32)
              .frame((f, tick, progress) -> {
                f.particle(Particles.GLOW, 1, 0.1 * progress, 0.3 + progress * 0.55, 0, 0.04, 0);
                if (tick == 0) {
                  f.chord(Sounds.ENTITY_PLAYER_LEVELUP, 0.4F, 1.2F, Sounds.BLOCK_NOTE_BLOCK_CHIME, 0.6F, 1.5F);
                }
              })
              .start();
        }
      }
    }
  }

  public ItemRef buildTrophyDrop(Id type, int level, boolean projectileKill) {
    int amount = Math.max(1, (int) Math.round(getConfig().trophyAmountBase + (getLevelPercent(level) * getConfig().trophyAmountFactor)));
    if (projectileKill) {
      amount += 1;
    }
    return HunterTrophies.trophyDrop(type, amount);
  }

  public double getDropChance(int level) {
    return Math.min(getConfig().maxDropChance, getConfig().dropChanceBase + (getLevelPercent(level) * getConfig().dropChanceFactor));
  }

  public double getHeadChance(int level) {
    return Math.min(getConfig().maxHeadChance, getConfig().headChanceBase + (getLevelPercent(level) * getConfig().headChanceFactor));
  }

  private double getMinimumRange(int level) {
    return Math.max(4, getConfig().minimumRangeBase - (getLevelPercent(level) * getConfig().minimumRangeFactor));
  }


  @ConfigDescription("Precision kills can grant bonus trophy drops and occasional heads from elite targets.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Drop Chance Base for the Hunter Trophy Skinner adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double dropChanceBase = 0.14;
    @ConfigDoc(value = "Controls Drop Chance Factor for the Hunter Trophy Skinner adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double dropChanceFactor = 0.3;
    @ConfigDoc(value = "Controls Maximum Drop Chance for the Hunter Trophy Skinner adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxDropChance = 0.5;
    @ConfigDoc(value = "Controls Head Chance Base for the Hunter Trophy Skinner adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double headChanceBase = 0.015;
    @ConfigDoc(value = "Controls Head Chance Factor for the Hunter Trophy Skinner adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double headChanceFactor = 0.08;
    @ConfigDoc(value = "Controls Maximum Head Chance for the Hunter Trophy Skinner adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxHeadChance = 0.12;
    @ConfigDoc(value = "Controls Trophy Amount Base for the Hunter Trophy Skinner adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double trophyAmountBase = 1;
    @ConfigDoc(value = "Controls Trophy Amount Factor for the Hunter Trophy Skinner adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double trophyAmountFactor = 2;
    @ConfigDoc(value = "Controls Minimum Range Base for the Hunter Trophy Skinner adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double minimumRangeBase = 18;
    @ConfigDoc(value = "Controls Minimum Range Factor for the Hunter Trophy Skinner adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double minimumRangeFactor = 10;
    @ConfigDoc(value = "Controls XP Per Trophy for the Hunter Trophy Skinner adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerTrophy = 16;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      initialCost = 1;
    }
  }
}
