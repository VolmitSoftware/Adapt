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
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.concurrent.ThreadLocalRandom;

public class BrewingNausea extends SimpleAdaptation<BrewingNausea.Config> {
  public static final Id ID = Id.adapt("brewing/nausea");
  private static final Id NAUSEA = Id.minecraft("nausea");
  public BrewingNausea() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("crimson_fungus"));
    setInterval(1333);
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-nausea-1"), Id.minecraft("brown_mushroom"), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward")), BrewResults.result(AdaptIds.Potions.NAUSEA, () -> Potions.of(Potions.Type.REGULAR)
            .setName(Text.key("adapt.brewing.nausea.name").resolve())
            .setColor(Rgb.of(0x00FF00))
            .addEffect(Id.minecraft("nausea"), 600, 0, true, true, true)
            .build()), 320, 16));
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-nausea-2"), Id.minecraft("crimson_fungus"), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward")), BrewResults.result(BrewingDeclarations.strong(AdaptIds.Potions.NAUSEA), () -> Potions.of(Potions.Type.REGULAR)
            .setName(Text.key("adapt.brewing.nausea.strong_name").resolve())
            .setColor(Rgb.of(0x00FF00))
            .addEffect(Id.minecraft("nausea"), 300, 1, true, true, true)
            .build()), 320, 32));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("poisonous_potato"))
        .key("challenge_brewing_nausea_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_brewing_nausea_25", "brewing.nausea.potions-brewed", 25, 300);
  }

  @Override
  public void addStats(int level, StatLines v) {
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AdaptBrewCompleteEvent e) {
    if (!isBrewingRecipe(Id.parseAdapt(e.recipeId()))) {
      return;
    }
    AdaptApi.players().find(e.brewerId()).ifPresent((PlayerProfile profile) -> profile.addStat("brewing.nausea.potions-brewed", e.brewedPotions()));
    Loc loc = e.block().location().add(0.5D, 0.6D, 0.5D);
    PlayerRef brewer = AdaptApi.platform().host().player(e.brewerId());
    cue(loc, FxCue.of(BrewingDeclarations.Cues.NAUSEA_HELIX), FxPriority.TRANSITION, FxKind.AESTHETIC, brewer, (FxEmitter fallback) -> {
      if (!Declarations.registered()) {
        GearRigs.stroke(BrushPath.WISP, this, loc, Vec3.UP, 0.3, 0.8, GearRigs.WITCH, 10, FxKind.AESTHETIC, brewer, GearRigs.FALLBACK);
        timeline(loc, FxKind.AESTHETIC, brewer)
          .duration(5)
          .priority(FxPriority.TRANSITION)
          .cullRadius(24.0D)
          .frame((f, tick, progress) -> {
            if (tick == 0) {
              f.chord(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.3F, 0.7F, Sounds.BLOCK_BREWING_STAND_BREW, 0.6F, 0.8F);
            }
            if (tick == 4) {
              f.particle(Particles.WITCH, 2, 0, 0.5D, 0, 0.2D, 0.01D);
            }
          })
          .start();
      }
    });
  }

  /** Masterwork: mobs your own Nausea splash reaches stumble off in a random direction. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = BrewingBrews.ownSplash(e, NAUSEA);
    if (thrower == null || !masterworked(thrower) || getActiveLevel(thrower) <= 0) {
      return;
    }
    for (LivingRef living : e.affected().keySet()) {
      if (living instanceof MobRef mob && canDamageTarget(thrower, mob)) {
        double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2D);
        Vec3 stumble = new Vec3(Math.cos(angle) * getConfig().masterworkStumbleSpeed, getConfig().masterworkStumbleLift,
            Math.sin(angle) * getConfig().masterworkStumbleSpeed);
        AdaptApi.scheduler().runEntity(mob, () -> mob.setVelocity(mob.velocity().add(stumble)));
      }
    }
  }

  @ConfigDescription("Brew a Potion of Nausea from Awkward Potion and Mushroom.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Masterwork: sideways speed a mob hit by your Nausea splash stumbles off with.", impact = "Higher values send mobs farther.")
    double masterworkStumbleSpeed = 0.6D;
    @ConfigDoc(value = "Masterwork: upward speed added to the stumble.", impact = "Higher values lift mobs off the ground more.")
    double masterworkStumbleLift = 0.2D;

    public Config() {
      initialCost = 1;
      permanent = true;
      baseCost = 1;
      costFactor = 1;
      maxLevel = 1;
    }
  }
}
