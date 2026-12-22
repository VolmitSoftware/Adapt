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

import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;

public class AgilityMarathoner extends SimpleAdaptation<AgilityMarathoner.Config> {
  public static final Id ID = Id.adapt("agility/marathoner");
  private static final Id SPEED = Id.minecraft("speed");
  /** Runners whose glyph is lit: Marathoner has saved drain since they last started sprinting. */
  private final Map<UUID, Boolean> pacing = playerState();

  public AgilityMarathoner() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("leather_boots"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("leather_boots"))
        .key("challenge_agility_marathoner_5k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("golden_boots"))
            .key("challenge_agility_marathoner_50k")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_agility_marathoner_5k", "agility.marathoner.saturation-saved", 5000, 400);
    registerMilestone("challenge_agility_marathoner_50k", "agility.marathoner.saturation-saved", 50000, 1500);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getDrainReduction(level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityExhaustionEvent e) {
    PlayerRef p = e.player();
    EntityExhaustionEvent.Reason reason = e.reason();
    if (!isSprintExhaustion(reason, p.isSprinting())) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    float before = e.exhaustion();
    if (before <= 0F) {
      return;
    }

    float after = (float) (before * (1D - getDrainReduction(level)));
    if (after >= before) {
      return;
    }

    e.setExhaustion(after);
    if (pacing.putIfAbsent(p.uuid(), Boolean.TRUE) == null) {
      HudStatus.toggle(p.uuid(), this, true);
    }
    addStat(p, "agility.marathoner.saturation-saved", before - after);
    xpSilent(p, (before - after) * getConfig().xpPerSaturationSaved, "agility:marathoner");
    if (masterworked(p)) {
      keepSpeed(p);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSprintEvent e) {
    if (!e.isSprinting()) {
      stopPacing(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    stopPacing(e.player());
  }

  private void stopPacing(PlayerRef p) {
    if (pacing.remove(p.uuid()) != null) {
      HudStatus.clear(p.uuid(), this, HudGlyph.TOGGLE);
    }
  }

  /** The masterwork: Speed I held while sprinting, never over a stronger or longer Speed. */
  private void keepSpeed(PlayerRef p) {
    int ticks = Math.max(1, getConfig().masterworkSpeedTicks);
    EffectInstance active = p.effect(SPEED);
    if (active != null && (active.amplifier() > 0 || active.isInfinite() || active.durationTicks() >= ticks)) {
      return;
    }
    p.addEffect(EffectInstance.of(SPEED, ticks, 0).withParticles(false).withIcon(false));
    if (active == null) {
      // A single heel scuff on gaining speed, quiet on every refresh.
      fx(p.location(), FxPriority.AMBIENT, FxKind.AESTHETIC, p).only(p)
          .particle(Particles.dustTransition(Rgb.of(0xADFFAD), Rgb.of(0xF2FFEE), 0.65F),
              3, 0, 0.1D, 0, 0.16D, 0.01D);
    }
  }

  public static boolean isSprintExhaustion(EntityExhaustionEvent.Reason reason, boolean sprinting) {
    return reason == EntityExhaustionEvent.Reason.SPRINT
        || reason == EntityExhaustionEvent.Reason.JUMP_SPRINT
        || (reason == EntityExhaustionEvent.Reason.WALK && sprinting);
  }

  private double getDrainReduction(int level) {
    return Math.min(getConfig().maxDrainReduction,
        getConfig().drainReductionBase + (costLevelPercent(level) * getConfig().drainReductionFactor));
  }

  @ConfigDescription("Sprinting drains less saturation, letting you run further before hunger bites.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base fraction of sprint saturation drain removed before level scaling.", impact = "Higher values save more stamina even at low level.")
    double drainReductionBase = 0.15;
    @ConfigDoc(value = "Additional sprint drain reduction fraction granted at max level.", impact = "Higher values widen the stamina savings from leveling.")
    double drainReductionFactor = 0.45;
    @ConfigDoc(value = "Hard cap on sprint saturation drain reduction regardless of level.", impact = "Higher values allow deeper drain reduction at the top end.")
    double maxDrainReduction = 0.6;
    @ConfigDoc(value = "Experience granted per unit of saturation saved.", impact = "Higher values reward long-distance sprinting with more skill xp.")
    double xpPerSaturationSaved = 0.6;
    @ConfigDoc(value = "Masterwork: ticks of Speed I each sprint step keeps on a masterworked runner.", impact = "Higher values let the Speed outlast the sprint longer.")
    int masterworkSpeedTicks = 40;

    public Config() {
      baseCost = 1;
      costFactor = 0.5;
      maxLevel = 5;
      initialCost = 1;
    }
  }
}
