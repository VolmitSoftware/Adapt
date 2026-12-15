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
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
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

public class BrewingHaste extends SimpleAdaptation<BrewingHaste.Config> {
  public static final Id ID = Id.adapt("brewing/haste");
  public BrewingHaste() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("amethyst_shard"));
    setInterval(1334);
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-haste-1"), Id.minecraft("amethyst_shard"), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness")), BrewResults.result(AdaptIds.Potions.HASTE, () -> Potions.of(Potions.Type.REGULAR)
            .setName(Text.key("adapt.brewing.haste.name").resolve())
            .setColor(Rgb.of(0xFFFF00))
            .addEffect(Id.minecraft("haste"), 1200, 0, true, true, true)
            .build()), 320, 16));
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-haste-2"), Id.minecraft("amethyst_block"), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("swiftness")), BrewResults.result(BrewingDeclarations.strong(AdaptIds.Potions.HASTE), () -> Potions.of(Potions.Type.REGULAR)
            .setName(Text.key("adapt.brewing.haste.strong_name").resolve())
            .setColor(Rgb.of(0xFFFF00))
            .addEffect(Id.minecraft("haste"), 600, 1, true, true, true)
            .build()), 320, 32));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("brewing_stand"))
        .key("challenge_brewing_haste_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_brewing_haste_25", "brewing.haste.potions-brewed", 25, 300);
  }

  @Override
  public void addStats(int level, StatLines v) {
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AdaptBrewCompleteEvent e) {
    if (!isBrewingRecipe(Id.parseAdapt(e.recipeId()))) {
      return;
    }
    AdaptApi.players().find(e.brewerId()).ifPresent((PlayerProfile profile) -> profile.addStat("brewing.haste.potions-brewed", e.brewedPotions()));
    Loc loc = e.block().location().add(0.5D, 0.6D, 0.5D);
    Rgb amethyst = new Rgb(0x9B, 0x59, 0xB6);
    PlayerRef brewer = AdaptApi.platform().host().player(e.brewerId());
    if (brewer != null && masterworked(brewer) && getBrewingRecipes().get(1).id().equals(Id.parseAdapt(e.recipeId()))) {
      lengthenStrong(e);
    }
    cue(loc, FxCue.of(BrewingDeclarations.Cues.HASTE_CHIME), FxPriority.TRANSITION, FxKind.AESTHETIC, brewer, (FxEmitter fallback) -> {
      if (!Declarations.registered()) {
        GearRigs.stroke(BrushPath.WISP, this, loc, Vec3.UP, 0.3D, 1.0D, GearRigs.glass(amethyst), 8, FxKind.AESTHETIC, brewer, GearRigs.FALLBACK);
        timeline(loc, FxKind.AESTHETIC, brewer)
          .duration(3)
          .priority(FxPriority.TRANSITION)
          .cullRadius(24.0D)
          .frame((f, tick, progress) -> {
            f.particle(Particles.CRIT, 2, 0, 0.3D, 0, 0.25D, 0.05D);
            if (tick == 0) {
              f.particle(Particles.END_ROD, 3, 0, 0.3D, 0, 0.2D, 0.03D)
                  .chord(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.6F, 1.4F, Sounds.BLOCK_BREWING_STAND_BREW, 0.6F, 1.2F, Sounds.BLOCK_AMETHYST_CLUSTER_HIT, 0.4F, 1.8F);
            }
          })
          .start();
      }
    });
  }

  /** Masterwork: the strong brew keeps the normal brew's length. */
  private void lengthenStrong(AdaptBrewCompleteEvent e) {
    EffectInstance normal = BrewingBrews.resultEffect(getBrewingRecipes().get(0));
    EffectInstance strong = BrewingBrews.resultEffect(getBrewingRecipes().get(1));
    if (normal != null && strong != null && normal.durationTicks() > strong.durationTicks()) {
      BrewingBrews.rewriteBottles(e, strong, Brews.withDuration(strong, normal.durationTicks()));
    }
  }

  @ConfigDescription("Brew a Potion of Haste from Speed Potion and Amethyst.")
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
