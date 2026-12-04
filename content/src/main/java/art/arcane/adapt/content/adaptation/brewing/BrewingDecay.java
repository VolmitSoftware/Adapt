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
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class BrewingDecay extends SimpleAdaptation<BrewingDecay.Config> {
  public static final Id ID = Id.adapt("brewing/decay");
  private static final Id WITHER = Id.minecraft("wither");
  private final Map<UUID, Withered> withered = new ConcurrentHashMap<>();
  public BrewingDecay() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("wither_rose"));
    setInterval(1334);
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-decay-1"), Id.minecraft("poisonous_potato"), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("weakness")), BrewResults.result(AdaptIds.Potions.DECAY, () -> Potions.of(Potions.Type.REGULAR)
            .setName(Text.key("adapt.brewing.decay.name").resolve())
            .setColor(Rgb.of(0x800000))
            .addEffect(Id.minecraft("wither"), 320, 0, true, true, true)
            .build()), 320, 16));
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-decay-2"), Id.minecraft("crimson_roots"), Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("weakness")), BrewResults.result(BrewingDeclarations.strong(AdaptIds.Potions.DECAY), () -> Potions.of(Potions.Type.REGULAR)
            .setName(Text.key("adapt.brewing.decay.strong_name").resolve())
            .setColor(Rgb.of(0x800000))
            .addEffect(Id.minecraft("wither"), 160, 1, true, true, true)
            .build()), 320, 32));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("wither_rose"))
        .key("challenge_brewing_decay_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_brewing_decay_25", "brewing.decay.potions-brewed", 25, 300);
  }

  @Override
  public void addStats(int level, StatLines v) {
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AdaptBrewCompleteEvent e) {
    if (!isBrewingRecipe(Id.parseAdapt(e.recipeId()))) {
      return;
    }
    AdaptApi.players().find(e.brewerId()).ifPresent((PlayerProfile profile) -> profile.addStat("brewing.decay.potions-brewed", e.brewedPotions()));
    Loc loc = e.block().location().add(0.5D, 0.6D, 0.5D);
    cue(loc, FxCue.of(BrewingDeclarations.Cues.DECAY_BREW), FxPriority.TRANSITION, FxKind.AESTHETIC,
        AdaptApi.platform().host().player(e.brewerId()), (FxEmitter fallback) -> fallback
        .particle(Particles.SMOKE, 8, 0, 0.3D, 0, 0.2D, 0.03D)
        .dustBurst(new Rgb(0x2E, 0x14, 0x14), 6, 0.3D, 1.2F)
        .particle(Particles.ASH, 3, 0, 0.4D, 0, 0.3D, 0.01D)
        .chord(Sounds.ENTITY_WITHER_SHOOT, 0.3F, 1.4F, Sounds.BLOCK_BREWING_STAND_BREW, 0.6F, 0.5F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    PlayerRef player = e.player();
    ItemRef held = player.inventory().item(e.newSlot());
    Id potion = held == null || held.isEmpty() ? null : held.potionContents().map(PotionContents::potion).orElse(null);
    if (potion == null || (!AdaptIds.Potions.DECAY.equals(potion)
        && !BrewingDeclarations.strong(AdaptIds.Potions.DECAY).equals(potion))) {
      return;
    }
    cue(player, FxCue.of(BrewingDeclarations.Cues.DECAY_ASH), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
        });
  }

  /** Masterwork: remembers the mobs your own Decay splash withers. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = BrewingBrews.ownSplash(e, WITHER);
    if (thrower == null || !masterworked(thrower) || getActiveLevel(thrower) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    withered.values().removeIf((Withered mark) -> mark.until() < now);
    int ticks = 0;
    for (EffectInstance effect : e.effects()) {
      if (effect.type().equals(WITHER)) {
        ticks = Math.max(ticks, effect.durationTicks());
      }
    }
    long until = now + ticks * 50L;
    for (LivingRef living : e.affected().keySet()) {
      if (living instanceof MobRef && canDamageTarget(thrower, living)) {
        withered.put(living.uuid(), new Withered(thrower.uuid(), until));
      }
    }
  }

  /** Masterwork: a mob your Decay splash withered passes its remaining wither to the nearest mob. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef dead = e.entity();
    Withered mark = withered.remove(dead.uuid());
    if (mark == null || mark.until() < System.currentTimeMillis()) {
      return;
    }
    EffectInstance wither = dead.effect(WITHER);
    PlayerRef thrower = AdaptApi.platform().host().player(mark.thrower());
    if (wither == null || wither.isInfinite() || thrower == null || !masterworked(thrower)) {
      return;
    }
    double radius = getConfig().masterworkPassRadius;
    MobRef nearest = null;
    double best = Double.MAX_VALUE;
    for (EntityRef near : dead.nearbyEntities(radius, radius, radius)) {
      if (!(near instanceof MobRef mob) || mob.uuid().equals(dead.uuid()) || mob.isDead()
          || !canDamageTarget(thrower, mob)) {
        continue;
      }
      double distance = mob.location().distanceSquared(dead.location());
      if (distance < best) {
        best = distance;
        nearest = mob;
      }
    }
    if (nearest == null) {
      return;
    }
    MobRef target = nearest;
    withered.put(target.uuid(), new Withered(mark.thrower(), System.currentTimeMillis() + wither.durationTicks() * 50L));
    AdaptApi.scheduler().runEntity(target, () -> target.addEffect(EffectInstance.of(WITHER, wither.durationTicks(), wither.amplifier())));
  }

  /** Who withered a mob with a Decay splash, and when that wither runs out. */
  private record Withered(UUID thrower, long until) {
  }

  @ConfigDescription("Brew a Potion of Wither from Weakness Potion and Poisonous Potato.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Masterwork: how far a dying mob your Decay splash withered passes its wither, in blocks.", impact = "Higher values reach mobs farther away.")
    double masterworkPassRadius = 4D;

    public Config() {
      initialCost = 1;
      permanent = true;
      baseCost = 1;
      costFactor = 1;
      maxLevel = 1;
    }
  }
}
