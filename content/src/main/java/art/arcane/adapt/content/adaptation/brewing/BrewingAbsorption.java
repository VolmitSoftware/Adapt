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
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

public class BrewingAbsorption extends SimpleAdaptation<BrewingAbsorption.Config> {
  public static final Id ID = Id.adapt("brewing/absorption");
  public BrewingAbsorption() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("quartz"));
    setInterval(1333);
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-absorption-1"), Id.minecraft("quartz"), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("healing")), BrewResults.result(AdaptIds.Potions.ABSORPTION, () -> Potions.of(Potions.Type.REGULAR)
            .setName(Text.key("adapt.brewing.absorption.name").resolve())
            .setColor(Rgb.of(0x808080))
            .addEffect(Id.minecraft("absorption"), 1200, 0, true, true, true)
            .build()), 320, 16)
    );
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-absorption-2"), Id.minecraft("quartz_block"), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("healing")), BrewResults.result(BrewingDeclarations.strong(AdaptIds.Potions.ABSORPTION), () -> Potions.of(Potions.Type.REGULAR)
            .setName(Text.key("adapt.brewing.absorption.strong_name").resolve())
            .setColor(Rgb.of(0x808080))
            .addEffect(Id.minecraft("absorption"), 600, 1, true, true, true)
            .build()), 320, 32));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("golden_apple"))
        .key("challenge_brewing_absorption_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_brewing_absorption_25", "brewing.absorption.potions-brewed", 25, 300);
  }

  @Override
  public void addStats(int level, StatLines v) {
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AdaptBrewCompleteEvent e) {
    if (!isBrewingRecipe(Id.parseAdapt(e.recipeId()))) {
      return;
    }
    AdaptApi.players().find(e.brewerId()).ifPresent((PlayerProfile profile) -> profile.addStat("brewing.absorption.potions-brewed", e.brewedPotions()));
    Loc loc = e.block().location().add(0.5D, 0.6D, 0.5D);
    Rgb gold = new Rgb(0xF7, 0xD5, 0x1D);
    PlayerRef brewer = AdaptApi.platform().host().player(e.brewerId());
    if (brewer != null && masterworked(brewer)) {
      strengthen(e);
    }
    cue(loc, FxCue.of(BrewingDeclarations.Cues.ABSORPTION_RING), FxPriority.TRANSITION, FxKind.AESTHETIC, brewer, (FxEmitter fallback) -> {
      if (!Declarations.registered()) {
        GearRigs.stroke(BrushPath.WISP, this, loc, Vec3.UP, 0.9D, 0.4D, GearRigs.glass(gold), 10, FxKind.AESTHETIC, brewer, GearRigs.FALLBACK);
        timeline(loc, FxKind.AESTHETIC, brewer)
          .duration(5)
          .priority(FxPriority.TRANSITION)
          .cullRadius(24.0D)
          .frame((f, tick, progress) -> {
            if (tick == 0) {
              f.particle(Particles.END_ROD, 4, 0, 0.3D, 0, 0.15D, 0.02D)
                  .chord(Sounds.BLOCK_BREWING_STAND_BREW, 0.7F, 1.4F, Sounds.BLOCK_BEACON_POWER_SELECT, 0.4F, 1.6F);
            }
          })
          .start();
      }
    });
  }

  /** Masterwork: the brew comes out one level stronger at the same length. */
  private void strengthen(AdaptBrewCompleteEvent e) {
    Id recipe = Id.parseAdapt(e.recipeId());
    for (BrewingRecipe brewed : getBrewingRecipes()) {
      EffectInstance effect = brewed.id().equals(recipe) ? BrewingBrews.resultEffect(brewed) : null;
      if (effect != null) {
        BrewingBrews.rewriteBottles(e, effect, EffectInstance.of(effect.type(), effect.durationTicks(), effect.amplifier() + 1)
            .withAmbient(effect.ambient()).withParticles(effect.particles()).withIcon(effect.icon()));
      }
    }
  }

  @ConfigDescription("Brew a Potion of Absorption from Instant Heal and Quartz.")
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
