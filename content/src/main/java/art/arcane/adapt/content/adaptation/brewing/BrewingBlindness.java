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

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

public class BrewingBlindness extends SimpleAdaptation<BrewingBlindness.Config> {
  public static final Id ID = Id.adapt("brewing/blindness");
  private static final Id BLINDNESS = Id.minecraft("blindness");
  public BrewingBlindness() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("ink_sac"));
    setInterval(1333);
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-blindness-1"), Id.minecraft("ink_sac"), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward")), BrewResults.result(AdaptIds.Potions.BLINDNESS, () -> Potions.of(Potions.Type.REGULAR)
            .setName(Text.key("adapt.brewing.blindness.name").resolve())
            .setColor(Rgb.of(0x808000))
            .addEffect(Id.minecraft("blindness"), 600, 0, true, true, true)
            .build()), 320, 16));
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-blindness-2"), Id.minecraft("glow_ink_sac"), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward")), BrewResults.result(BrewingDeclarations.strong(AdaptIds.Potions.BLINDNESS), () -> Potions.of(Potions.Type.REGULAR)
            .setName(Text.key("adapt.brewing.blindness.strong_name").resolve())
            .setColor(Rgb.of(0x808000))
            .addEffect(Id.minecraft("blindness"), 300, 1, true, true, true)
            .build()), 320, 32));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("ink_sac"))
        .key("challenge_brewing_blindness_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_brewing_blindness_25", "brewing.blindness.potions-brewed", 25, 300);
  }

  @Override
  public void addStats(int level, StatLines v) {
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AdaptBrewCompleteEvent e) {
    if (!isBrewingRecipe(Id.parseAdapt(e.recipeId()))) {
      return;
    }
    AdaptApi.players().find(e.brewerId()).ifPresent((PlayerProfile profile) -> profile.addStat("brewing.blindness.potions-brewed", e.brewedPotions()));
    Loc loc = e.block().location().add(0.5D, 0.6D, 0.5D);
    cue(loc, FxCue.of(BrewingDeclarations.Cues.BLINDNESS_BREW), FxPriority.TRANSITION, FxKind.AESTHETIC,
        AdaptApi.platform().host().player(e.brewerId()), (FxEmitter fallback) -> fallback
        .particle(Particles.SMOKE, 10, 0, 0.2D, 0, 0.25D, 0.01D)
        .particle(Particles.SOUL, 4, 0, 0.1D, 0, 0.2D, 0.02D)
        .chord(Sounds.BLOCK_BREWING_STAND_BREW, 0.7F, 0.6F, Sounds.ENTITY_ELDER_GUARDIAN_CURSE, 0.25F, 1.8F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef brewer = BrewingBrews.ownSplash(e, BLINDNESS);
    if (brewer != null && masterworked(brewer) && getActiveLevel(brewer) > 0) {
      dropTargets(e, brewer);
    }
    Id potion = e.isCancelled() ? null : e.item().potionContents().map(PotionContents::potion).orElse(null);
    if (potion == null || (!AdaptIds.Potions.BLINDNESS.equals(potion)
        && !BrewingDeclarations.strong(AdaptIds.Potions.BLINDNESS).equals(potion))) {
      return;
    }
    cue(e.potion().location(), FxCue.of(BrewingDeclarations.Cues.BLINDNESS_INK), FxPriority.COMBAT, FxKind.AESTHETIC,
        e.potion().shooter() instanceof PlayerRef thrower ? thrower : null, (FxEmitter fallback) -> {
        });
  }

  /** Masterwork: mobs your own Blindness splash reaches lose their target. */
  private void dropTargets(PotionSplashEvent e, PlayerRef thrower) {
    for (LivingRef living : e.affected().keySet()) {
      if (living instanceof MobRef mob && canDamageTarget(thrower, mob)) {
        AdaptApi.scheduler().runEntity(mob, () -> mob.setTarget(null));
      }
    }
  }

  @ConfigDescription("Brew a Potion of Blindness from Awkward Potion and Ink Sack.")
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
