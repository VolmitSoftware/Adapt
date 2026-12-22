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

package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.adaptation.agility.AgilityWindUp;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class BrewingFatigue extends SimpleAdaptation<BrewingFatigue.Config> {
  public static final Id ID = Id.adapt("brewing/fatigue");
  private static final Id MINING_FATIGUE = Id.minecraft("mining_fatigue");
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");
  private static final int NO_JUMP = 250;
  private final Map<UUID, Long> hobbledUntil = new ConcurrentHashMap<>();
  public BrewingFatigue() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("slime_ball"));
    setInterval(1332);
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-fatigue-1"), Id.minecraft("slime_ball"), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("weakness")), BrewResults.result(AdaptIds.Potions.FATIGUE, () -> Potions.of(Potions.Type.REGULAR)
            .setName(Text.key("adapt.brewing.fatigue.name").resolve())
            .setColor(new Rgb(0, 66, 0))
            .addEffect(Id.minecraft("mining_fatigue"), 1200, 0, true, true, true)
            .build()), 320, 16));
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-fatigue-2"), Id.minecraft("slime_block"), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("weakness")), BrewResults.result(BrewingDeclarations.strong(AdaptIds.Potions.FATIGUE), () -> Potions.of(Potions.Type.REGULAR)
            .setName(Text.key("adapt.brewing.fatigue.strong_name").resolve())
            .setColor(new Rgb(0, 66, 0))
            .addEffect(Id.minecraft("mining_fatigue"), 600, 1, true, true, true)
            .build()), 320, 32));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("brewing_stand"))
        .key("challenge_brewing_fatigue_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_brewing_fatigue_25", "brewing.fatigue.potions-brewed", 25, 300);
  }

  @Override
  public void addStats(int level, StatLines v) {
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AdaptBrewCompleteEvent e) {
    if (!isBrewingRecipe(Id.parseAdapt(e.recipeId()))) {
      return;
    }
    AdaptApi.players().find(e.brewerId()).ifPresent((PlayerProfile profile) -> profile.addStat("brewing.fatigue.potions-brewed", e.brewedPotions()));
    Loc loc = e.block().location().add(0.5D, 0.6D, 0.5D);
    cue(loc, FxCue.of(BrewingDeclarations.Cues.FATIGUE_SAG), FxPriority.TRANSITION, FxKind.AESTHETIC, AdaptApi.platform().host().player(e.brewerId()),
        (FxEmitter fallback) -> fallback
        .dustBurst(new Rgb(0x00, 0x42, 0x00), 10, 0.25D, 1.3F)
        .particle(Particles.SMOKE, 3, 0, 0.1D, 0, 0.2D, 0.01D)
        .chord(Sounds.BLOCK_NOTE_BLOCK_DIDGERIDOO, 0.4F, 0.5F, Sounds.BLOCK_BREWING_STAND_BREW, 0.6F, 0.6F));
  }

  /** Masterwork: what your own Fatigue splash reaches cannot jump for a moment and loses its sprint buildup. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = BrewingBrews.ownSplash(e, MINING_FATIGUE);
    if (thrower == null || !masterworked(thrower) || getActiveLevel(thrower) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    hobbledUntil.values().removeIf((Long until) -> until < now);
    int ticks = (int) (getConfig().masterworkNoJumpMillis / 50L);
    for (LivingRef living : e.affected().keySet()) {
      if (living.uuid().equals(thrower.uuid()) || hobbledUntil.getOrDefault(living.uuid(), 0L) > now
          || !canDamageTarget(thrower, living)) {
        continue;
      }
      hobbledUntil.put(living.uuid(), now + getConfig().masterworkPerTargetMillis);
      AdaptApi.scheduler().runEntity(living, () -> hobble(living, ticks));
    }
  }

  /** Stops {@code living} jumping for {@code ticks} and strips a player's sprint buildup. */
  private static void hobble(LivingRef living, int ticks) {
    if (BrewingDeclarations.registered()) {
      Brews.mark(living, AdaptIds.Effects.HOBBLED, ticks, 1);
    } else {
      living.addEffect(EffectInstance.of(JUMP_BOOST, ticks, NO_JUMP).withParticles(false).withIcon(false));
    }
    if (living instanceof PlayerRef target) {
      AdaptAttributeService.get().removeAll(target, AgilityWindUp.ID.toString());
      AdaptAttributeService.get().removeAll(target, AgilityArmorUp.ID.toString());
    }
  }

  @ConfigDescription("Brew a Potion of Fatigue from Weakness Potion and Slime.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Masterwork: how long what your Fatigue splash hits cannot jump, in milliseconds.", impact = "Higher values pin targets longer.")
    long masterworkNoJumpMillis = 3_000L;
    @ConfigDoc(value = "Masterwork: time before the same target can be stopped from jumping again, in milliseconds.", impact = "Lower values pin the same target more often.")
    long masterworkPerTargetMillis = 16_000L;

    public Config() {
      initialCost = 1;
      permanent = true;
      baseCost = 1;
      costFactor = 1;
      maxLevel = 1;
    }
  }
}
