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
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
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
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

public class BrewingHunger extends SimpleAdaptation<BrewingHunger.Config> {
  public static final Id ID = Id.adapt("brewing/hunger");
  private static final Id HUNGER = Id.minecraft("hunger");
  public BrewingHunger() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("rotten_flesh"));
    setInterval(1331);
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-hunger-1"), Id.minecraft("rotten_flesh"), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward")), BrewResults.result(AdaptIds.Potions.HUNGER, () -> Potions.of(Potions.Type.REGULAR)
            .setName(Text.key("adapt.brewing.hunger.name").resolve())
            .setColor(Rgb.of(0x008000))
            .addEffect(Id.minecraft("hunger"), 1200, 0, true, true, true)
            .build()), 320, 16));
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-hunger-2"), Id.minecraft("rotten_flesh"), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("weakness")), BrewResults.result(BrewingDeclarations.strong(AdaptIds.Potions.HUNGER), () -> Potions.of(Potions.Type.REGULAR)
            .setName(Text.key("adapt.brewing.hunger.strong_name").resolve())
            .setColor(Rgb.of(0x008000))
            .addEffect(Id.minecraft("hunger"), 600, 1, true, true, true)
            .build()), 320, 32));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("rotten_flesh"))
        .key("challenge_brewing_hunger_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_brewing_hunger_25", "brewing.hunger.potions-brewed", 25, 300);
  }

  @Override
  public void addStats(int level, StatLines v) {
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AdaptBrewCompleteEvent e) {
    if (!isBrewingRecipe(Id.parseAdapt(e.recipeId()))) {
      return;
    }
    AdaptApi.players().find(e.brewerId()).ifPresent((PlayerProfile profile) -> profile.addStat("brewing.hunger.potions-brewed", e.brewedPotions()));
    Loc loc = e.block().location().add(0.5D, 0.6D, 0.5D);
    cue(loc, FxCue.of(BrewingDeclarations.Cues.HUNGER_GNAW), FxPriority.TRANSITION, FxKind.AESTHETIC, AdaptApi.platform().host().player(e.brewerId()),
        (FxEmitter fallback) -> fallback
        .particle(Particles.SNEEZE, 8, 0, 0.2D, 0, 0.25D, 0.01D)
        .dustBurst(Rgb.of(0x008000), 6, 0.3D, 1.2F)
        .chord(Sounds.ENTITY_PLAYER_BURP, 0.35F, 0.7F, Sounds.BLOCK_BREWING_STAND_BREW, 0.6F, 0.5F));
  }

  /** Masterwork: players your own Hunger splash reaches lose their saturation. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = BrewingBrews.ownSplash(e, HUNGER);
    if (thrower == null || !masterworked(thrower) || getActiveLevel(thrower) <= 0) {
      return;
    }
    for (LivingRef living : e.affected().keySet()) {
      if (living instanceof PlayerRef target && !target.uuid().equals(thrower.uuid()) && canDamageTarget(thrower, target)) {
        AdaptApi.scheduler().runEntity(target, () -> target.setSaturation(0F));
      }
    }
  }

  @ConfigDescription("Brew a Potion of Hunger from Awkward Potion and Rotten Flesh.")
  protected static class Config extends AdaptationConfig {
    public Config() {
      initialCost = 1;
      permanent = true;
      baseCost = 1;
      costFactor = 1;
      maxLevel = 1;
    }
  }
}
