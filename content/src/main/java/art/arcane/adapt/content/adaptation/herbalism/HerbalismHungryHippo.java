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

package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;

public class HerbalismHungryHippo extends SimpleAdaptation<HerbalismHungryHippo.Config> {
  public static final Id ID = Id.adapt("herbalism/hippo");
  private static final int FULL = 20;
  private static final Id GOLDEN_APPLE = Id.minecraft("golden_apple");
  private static final Id ENCHANTED_GOLDEN_APPLE = Id.minecraft("enchanted_golden_apple");
  private static final Id GOLDEN_CARROT = Id.minecraft("golden_carrot");
  private static final Id HUNGER = Id.minecraft("hunger");
  private static final Id POISON = Id.minecraft("poison");
  /** Vanilla food points of each food the hippo knows. */
  private static final Map<Id, Integer> NUTRITION = Map.ofEntries(
      Map.entry(Id.minecraft("apple"), 4), Map.entry(Id.minecraft("baked_potato"), 5),
      Map.entry(Id.minecraft("beetroot"), 1), Map.entry(Id.minecraft("beetroot_soup"), 6),
      Map.entry(Id.minecraft("bread"), 5), Map.entry(Id.minecraft("carrot"), 3),
      Map.entry(Id.minecraft("chorus_fruit"), 4), Map.entry(Id.minecraft("cooked_chicken"), 6),
      Map.entry(Id.minecraft("cooked_cod"), 5), Map.entry(Id.minecraft("cooked_mutton"), 6),
      Map.entry(Id.minecraft("cooked_porkchop"), 8), Map.entry(Id.minecraft("cooked_rabbit"), 5),
      Map.entry(Id.minecraft("cooked_salmon"), 6), Map.entry(Id.minecraft("cookie"), 2),
      Map.entry(Id.minecraft("dried_kelp"), 1), Map.entry(Id.minecraft("golden_apple"), 4),
      Map.entry(Id.minecraft("enchanted_golden_apple"), 4), Map.entry(Id.minecraft("glow_berries"), 2),
      Map.entry(Id.minecraft("golden_carrot"), 6), Map.entry(Id.minecraft("honey_bottle"), 6),
      Map.entry(Id.minecraft("melon_slice"), 2), Map.entry(Id.minecraft("mushroom_stew"), 6),
      Map.entry(Id.minecraft("poisonous_potato"), 2), Map.entry(Id.minecraft("potato"), 1),
      Map.entry(Id.minecraft("pufferfish"), 1), Map.entry(Id.minecraft("pumpkin_pie"), 8),
      Map.entry(Id.minecraft("rabbit_stew"), 10), Map.entry(Id.minecraft("beef"), 3),
      Map.entry(Id.minecraft("chicken"), 2), Map.entry(Id.minecraft("cod"), 2),
      Map.entry(Id.minecraft("mutton"), 2), Map.entry(Id.minecraft("porkchop"), 3),
      Map.entry(Id.minecraft("salmon"), 2), Map.entry(Id.minecraft("rotten_flesh"), 4),
      Map.entry(Id.minecraft("spider_eye"), 2), Map.entry(Id.minecraft("cooked_beef"), 8),
      Map.entry(Id.minecraft("suspicious_stew"), 6), Map.entry(Id.minecraft("sweet_berries"), 2),
      Map.entry(Id.minecraft("tropical_fish"), 1));

  public HerbalismHungryHippo() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("potato"));
    setInterval(8111);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("golden_apple"))
        .key("challenge_herbalism_hippo_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_herbalism_hippo_500", "herbalism.hungry-hippo.bonus-saturation", 500, 400);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, TextFormat.GREEN, "+ ", "(" + bonus(level) + " +", 1);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef p = e.player();
    if (!hasActiveAdaptation(p)) {
      return;
    }

    Id food = e.item().type();
    if (!isFood(food)) {
      return;
    }

    int level = getActiveLevel(p);
    int bonus = bonus(level);
    ForagersTable.sate(this, p, p.foodLevel() + bonus - 20);
    feed(p, bonus);
    addStat(p, "herbalism.hungry-hippo.bonus-saturation", bonus);
    xp(p, 5);
    // Eating already supplies the animation and sound. Iron Stomach alone marks a golden meal.
    if (masterworked(p)) {
      AdaptApi.scheduler().runEntity(p, () -> {
        p.removeEffect(HUNGER);
        p.removeEffect(POISON);
      }, 1);
    }
  }

  public static boolean isFood(Id type) {
    return NUTRITION.containsKey(type);
  }

  /** Vanilla food points of {@code food}; 0 for anything the hippo does not count as food. */
  public static int nutrition(Id food) {
    return NUTRITION.getOrDefault(food, 0);
  }

  private static int bonus(int level) {
    return 2 + level;
  }

  /** Hungry Hippo's extra food and saturation for eating {@code food} at the player's active level; 0 when none. */
  public static double saturationBonus(PlayerRef player, Id food) {
    Adaptation<?> hippo = AdaptApi.isRunning() ? AdaptApi.content().adaptation(ID).orElse(null) : null;
    return saturationBonus(hippo == null ? 0 : hippo.getActiveLevel(player), food);
  }

  /** The same food bonus when a mutation supplies Hungry Hippo through a parent upgrade. */
  public static double saturationBonus(int level, Id food) {
    return level > 0 && isFood(food) ? bonus(level) : 0D;
  }

  public static void feed(PlayerRef p, int bonus) {
    int newFood = Math.min(FULL, p.foodLevel() + bonus);
    p.setFoodLevel(newFood);
    p.setSaturation(Math.min((float) newFood, p.saturation() + bonus));
  }

  /**
   * Adds whole food points of {@code food} to the bar and its fraction, with {@code saturation}, to saturation; saturation
   * never passes the food level.
   */
  public static void feed(PlayerRef p, double food, double saturation) {
    if (!Double.isFinite(food) || !Double.isFinite(saturation) || food < 0D || saturation < 0D) {
      return;
    }
    int whole = (int) Math.floor(food);
    int newFood = Math.min(FULL, p.foodLevel() + whole);
    p.setFoodLevel(newFood);
    p.setSaturation((float) Math.min(newFood, p.saturation() + saturation + (food - whole)));
  }

  /**
   * Spends {@code food} points, saturation first, through {@code payer}'s hunger cost so cost providers see it; false
   * and nothing spent when it would take the player under {@code floor}.
   */
  public static boolean drain(PlayerRef p, Adaptation<?> payer, double food, int floor) {
    if (!Double.isFinite(food) || food <= 0D) {
      return food == 0D;
    }
    PlayerProfile profile = AdaptApi.players().find(p).orElse(null);
    return profile != null && payer.payHungerCost(p, "hunger", (int) Math.ceil(food),
        () -> profile.consumeFood(food, floor));
  }

  public static void mealFx(Adaptation<?> owner, PlayerRef p, Id food, int level) {
    boolean bigMeal = food.equals(GOLDEN_APPLE) || food.equals(ENCHANTED_GOLDEN_APPLE) || food.equals(GOLDEN_CARROT);
    if (!bigMeal) {
      return;
    }
    HerbalismFidelity.cue(owner, p.location(), "hippo_meal", FxArgs.builder().flag("golden", true).build(),
        FxPriority.AMBIENT, FxKind.AESTHETIC, p, (FxEmitter emitter) -> emitter
            .particle(Particles.WAX_ON, 1, 0.27D, 1.08D, 0.22D, 0D, 0D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.13F, 1.62F));
  }

  @ConfigDescription("Consuming food gives you more saturation.")
  protected static class Config extends AdaptationConfig {
    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 7;
      initialCost = 1;
    }
  }
}
