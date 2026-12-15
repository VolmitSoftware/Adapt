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

import art.arcane.adapt.api.fx.BrushPath;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

public class BrewingResistance extends SimpleAdaptation<BrewingResistance.Config> {
  public static final Id ID = Id.adapt("brewing/resistance");
  private static final Id RESISTANCE = Id.minecraft("resistance");
  public BrewingResistance() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("iron_block"));
    setInterval(1333);
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-resistance-1"), Id.minecraft("iron_ingot"), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward")), BrewResults.result(AdaptIds.Potions.RESISTANCE, () -> Potions.of(Potions.Type.REGULAR)
            .setName(Text.key("adapt.brewing.resistance.name").resolve())
            .setColor(Rgb.of(0xFFFFFF))
            .addEffect(Id.minecraft("resistance"), 1200, 0, true, true, true)
            .build()), 320, 16));
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-resistance-2"), Id.minecraft("iron_block"), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward")), BrewResults.result(BrewingDeclarations.strong(AdaptIds.Potions.RESISTANCE), () -> Potions.of(Potions.Type.REGULAR)
            .setName(Text.key("adapt.brewing.resistance.strong_name").resolve())
            .setColor(Rgb.of(0xFFFFFF))
            .addEffect(Id.minecraft("resistance"), 600, 1, true, true, true)
            .build()), 320, 32));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_chestplate"))
        .key("challenge_brewing_resistance_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_brewing_resistance_25", "brewing.resistance.potions-brewed", 25, 300);
  }

  @Override
  public void addStats(int level, StatLines v) {
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AdaptBrewCompleteEvent e) {
    if (!isBrewingRecipe(Id.parseAdapt(e.recipeId()))) {
      return;
    }
    AdaptApi.players().find(e.brewerId()).ifPresent((PlayerProfile profile) -> profile.addStat("brewing.resistance.potions-brewed", e.brewedPotions()));
    Loc loc = e.block().location().add(0.5D, 0.6D, 0.5D);
    cue(loc, FxCue.of(BrewingDeclarations.Cues.RESISTANCE_PLATE), FxPriority.TRANSITION, FxKind.AESTHETIC, AdaptApi.platform().host().player(e.brewerId()),
        (FxEmitter fallback) -> {
          if (!Declarations.registered()) {
            GearRigs.stroke(BrushPath.WISP, this, loc, Vec3.UP, 0.9D, 0.35D, GearRigs.IRON, 8, FxKind.AESTHETIC, AdaptApi.platform().host().player(e.brewerId()), GearRigs.FALLBACK);
            timeline(loc, FxKind.AESTHETIC, AdaptApi.platform().host().player(e.brewerId()))
          .duration(4)
          .priority(FxPriority.TRANSITION)
          .cullRadius(24.0D)
          .frame((f, tick, progress) -> {
            if (tick == 0) {
              f.particle(Particles.END_ROD, 3, 0, 0.3D, 0, 0.2D, 0.02D)
                  .chord(Sounds.BLOCK_ANVIL_LAND, 0.2F, 1.9F, Sounds.BLOCK_BREWING_STAND_BREW, 0.6F, 1.0F);
            }
          })
          .start();
          }
        });
  }

  /** Masterwork: drinking your own Resistance brew clears the effects of the hostile brews. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef p = e.player();
    if (!masterworked(p) || getActiveLevel(p) <= 0 || !BrewingBrews.ownDrink(e, RESISTANCE)) {
      return;
    }
    for (Id hostile : BrewingBrews.effectTypesOf(BrewingBrews.recipesOf(getSkill(), BrewingBrews.HOSTILE))) {
      p.removeEffect(hostile);
    }
  }

  @ConfigDescription("Brew a Potion of Resistance from Awkward Potion and Iron.")
  protected static class Config extends AdaptationConfig {
    public Config() {
      initialCost = 2;
      permanent = true;
      baseCost = 2;
      costFactor = 1;
      maxLevel = 1;
    }
  }
}
