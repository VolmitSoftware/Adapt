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

package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.FoodPort;
import art.arcane.adapt.api.world.FoodSpec;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

public class NetherCrimsonFeast extends SimpleAdaptation<NetherCrimsonFeast.Config> {
  public static final Id ID = Id.adapt("nether/crimson_feast");
  public static final PlayerPreference<CommonPreferences.Toggle> SNEAK = CommonPreferences.toggle("sneak", Text.key("adapt.nethercrimsonfeast.preferences.preference_sneak"), CommonPreferences.Toggle.OFF);
  public static final PlayerPreference<CommonPreferences.Toggle> MEAL_BUFF = CommonPreferences.toggle("meal-buff", Text.key("adapt.nethercrimsonfeast.preferences.preference_meal_buff"), CommonPreferences.Toggle.ON);

  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Set<Id> EDIBLE_FLORA = Set.of(Id.minecraft("crimson_fungus"), Id.minecraft("warped_fungus"),
      Id.minecraft("crimson_roots"), Id.minecraft("warped_roots"), Id.minecraft("nether_sprouts"),
      Id.minecraft("weeping_vines"), Id.minecraft("twisting_vines"));

  private final Cooldowns eatCooldowns = cooldowns();
  private static final Map<String, BiConsumer<PlayerRef, Id>> FEASTS = new ConcurrentHashMap<>();
  private final Map<UUID, Integer> fed = new ConcurrentHashMap<>();

  public NetherCrimsonFeast() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("crimson_fungus"));
    setInterval(3000);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("crimson_fungus"))
        .key("challenge_nether_feast_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .child(AdaptAdvancement.builder()
            .icon(Id.minecraft("warped_fungus"))
            .key("challenge_nether_feast_2500")
            .frame(AdvancementFrame.CHALLENGE)
            .visibility(AdvancementVisibility.PARENT_GRANTED)
            .build())
        .build());
    registerMilestone("challenge_nether_feast_100", "nether.crimson-feast.fungi-eaten", 100, 300);
    registerMilestone("challenge_nether_feast_2500", "nether.crimson-feast.fungi-eaten", 2500, 1000);
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return FoodPort.current().available() ? List.of(CommonPreferences.ENABLED, MEAL_BUFF)
        : List.of(CommonPreferences.ENABLED, SNEAK, MEAL_BUFF);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getFloraFood(level), 1);
    statLore(v, TextFormat.YELLOW, "+ ", Format.f(getFloraSaturation(level), 1), 2);
    statLore(v, Format.duration(getResistTicks(level) * 50D, 1), 3);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    if (!FoodPort.current().available()) {
      return;
    }
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, null, () -> feed(player));
      }
    }
  }

  private void feed(PlayerRef p) {
    int level = getActiveLevel(p);
    Integer granted = fed.get(p.uuid());
    if (granted != null && granted == level) {
      return;
    }
    FoodPort port = FoodPort.current();
    if (level <= 0) {
      fed.remove(p.uuid());
      revokeFlora(p);
      return;
    }
    fed.put(p.uuid(), level);
    for (Id flora : EDIBLE_FLORA) {
      port.grant(p, flora, new FoodSpec(getFloraFood(level), (float) getFloraSaturation(level), getConfig().eatTicks,
          false, (PlayerRef eater) -> ate(eater, flora)));
    }
  }

  private void ate(PlayerRef p, Id plant) {
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }
    grantNetherFireResist(p, level);
    addStat(p, "nether.crimson-feast.fungi-eaten", 1);
    xp(p, getConfig().xpPerFungus);
    for (BiConsumer<PlayerRef, Id> feast : FEASTS.values()) {
      feast.accept(p, plant);
    }
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (player != null && FoodPort.current().available()) {
      withPlayerThread(player, null, () -> feed(player));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    if (fed.remove(e.player().uuid()) != null) {
      revokeFlora(e.player());
    }
  }

  private static void revokeFlora(PlayerRef p) {
    FoodPort port = FoodPort.current();
    for (Id flora : EDIBLE_FLORA) {
      port.revoke(p, flora);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    if (e.hand() != Hand.MAIN_HAND) {
      return;
    }
    if (e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK) {
      return;
    }
    ItemRef item = e.item();
    if (item == null || item.isEmpty() || !isEdibleFlora(item.type()) || fed.containsKey(e.player().uuid())) {
      return;
    }

    PlayerRef p = e.player();
    if (preferenceEnabled(p, SNEAK) && !p.isSneaking()) {
      return;
    }
    withAdaptedPlayer(p, () -> {
      int level = getActiveLevel(p);
      if (level <= 0) {
        return;
      }

      if (blocksFloraEating(e.clickedBlock() != null, e.useBlock())) {
        if (!eatCooldowns.isReady(p.uuid(), getConfig().eatCooldownMillis)) {
          e.setCancelled(true);
        }
        return;
      }
      if (e.clickedBlock() != null && !p.isSneaking()) {
        return;
      }

      if (p.foodLevel() >= 20 && !p.isSneaking()) {
        return;
      }
      if (!eatCooldowns.isReady(p.uuid(), getConfig().eatCooldownMillis)) {
        return;
      }

      e.setCancelled(true);
      eat(p, item, level);
    });
  }

  /** Runs {@code feast} with the eater and the plant on each meal granted as food, under {@code key}. */
  public static void onFeast(String key, BiConsumer<PlayerRef, Id> feast) {
    FEASTS.put(key, feast);
  }

  private boolean eat(PlayerRef p, ItemRef item, int level) {
    if (p.gameMode() != GameMode.CREATIVE
        && !payItemCost(p, "flora", AdaptApi.platform().host().items().create(item.type()), 1, () -> {
          item.setAmount(item.amount() - 1);
          p.inventory().setMainHand(item);
          return true;
        })) {
      return false;
    }

    eatCooldowns.mark(p.uuid());

    int newFood = Math.min(20, p.foodLevel() + getFloraFood(level));
    p.setFoodLevel(newFood);
    float newSat = Math.min((float) newFood, p.saturation() + (float) getFloraSaturation(level));
    p.setSaturation(newSat);
    grantNetherFireResist(p, level);

    addStat(p, "nether.crimson-feast.fungi-eaten", 1);
    xp(p, getConfig().xpPerFungus);
    Vec3 look = p.eyeLocation().direction();
    Id fungus = item.type();
    ItemRef crumbs = AdaptApi.platform().host().items().create(fungus);
    cue(p.location(), new FxCue(NetherDeclarations.Cues.FUNGUS_BITE, FxArgs.builder()
            .vector("direction", look).id("item", fungus).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p,
        (FxEmitter fallback) -> fallback
            .particle(Particles.itemCrack(crumbs), 5, look.x() * 0.25D, 1.45D + (look.y() * 0.25D), look.z() * 0.25D,
                0.08D, 0.05D)
            .particle(Particles.CRIMSON_SPORE, 3, 0.3D, 1.2D, 0.3D, 0.1D, 0.0D)
            .sound(Sounds.ENTITY_GENERIC_EAT, 0.6F, 1.1F));
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerItemConsumeEvent e) {
    ItemRef meal = e.item();
    if (meal == null || isEdibleFlora(meal.type()) || !AdaptApi.platform().host().items().isEdible(meal.type())) {
      return;
    }
    PlayerRef p = e.player();
    withAdaptedPlayer(p, e, () -> {
      int level = getActiveLevel(p);
      if (level <= 0) {
        return;
      }

      grantNetherFireResist(p, level);
      xp(p, getConfig().xpPerNetherMeal);
    });
  }

  private void grantNetherFireResist(PlayerRef p, int level) {
    if (!preferenceEnabled(p, MEAL_BUFF)) {
      return;
    }

    int ticks = getResistTicks(level);
    EffectInstance current = masterworked(p) ? p.effect(FIRE_RESISTANCE) : null;
    if (current != null && current.durationTicks() > 0) {
      ticks = stackedResistTicks(current.durationTicks(), ticks, getConfig().masterworkMaxResistTicks);
    }
    p.addEffect(EffectInstance.of(FIRE_RESISTANCE, ticks, 0).withParticles(false));
    cue(p.location(), FxCue.of(NetherDeclarations.Cues.FIRE_WARD), FxPriority.TRANSITION, FxKind.AESTHETIC, p,
        (FxEmitter fallback) -> fallback
            .particle(Particles.SMALL_FLAME, 3, 0D, 1.4D, 0D, 0.3D, 0.02D)
            .sound(Sounds.BLOCK_FIRE_AMBIENT, 0.25F, 1.2F));
  }

  private boolean isEdibleFlora(Id type) {
    return EDIBLE_FLORA.contains(type);
  }

  static boolean blocksFloraEating(boolean clickedBlock, UseResult blockUse) {
    return clickedBlock && blockUse == UseResult.DENY;
  }

  private int getFloraFood(int level) {
    return floraFood(getLevelPercent(level), getConfig().floraFoodBase, getConfig().floraFoodFactor);
  }

  private double getFloraSaturation(int level) {
    return getConfig().floraSaturationBase + (getLevelPercent(level) * getConfig().floraSaturationFactor);
  }

  private int getResistTicks(int level) {
    return resistTicks(getLevelPercent(level), getConfig().resistTicksBase, getConfig().resistTicksFactor);
  }

  static int floraFood(double levelPercent, double base, double factor) {
    return Math.max(1, (int) Math.round(base + (levelPercent * factor)));
  }

  /** A meal's Fire Resistance added onto what is left, up to {@code cap}, never below the meal's own length. */
  static int stackedResistTicks(int remaining, int meal, int cap) {
    return Math.max(meal, Math.min(cap, remaining + meal));
  }

  static int resistTicks(double levelPercent, double base, double factor) {
    return Math.max(1, (int) Math.round(base + (levelPercent * factor)));
  }


  @ConfigDescription("Eat nether fungi and warped flora for food, and gain fire resistance from any meal.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Flora Food Base for the Nether Crimson Feast adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double floraFoodBase = 2;
    @ConfigDoc(value = "Controls Flora Food Factor for the Nether Crimson Feast adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double floraFoodFactor = 4;
    @ConfigDoc(value = "Controls Flora Saturation Base for the Nether Crimson Feast adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double floraSaturationBase = 1.5;
    @ConfigDoc(value = "Controls Flora Saturation Factor for the Nether Crimson Feast adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double floraSaturationFactor = 3;
    @ConfigDoc(value = "Controls Resist Ticks Base for the Nether Crimson Feast adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double resistTicksBase = 60;
    @ConfigDoc(value = "Controls Resist Ticks Factor for the Nether Crimson Feast adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double resistTicksFactor = 140;
    @ConfigDoc(value = "Controls Eat Cooldown Millis for the Nether Crimson Feast adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    long eatCooldownMillis = 350;
    @ConfigDoc(value = "Controls Xp Per Fungus for the Nether Crimson Feast adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerFungus = 4;
    @ConfigDoc(value = "Ticks it takes to eat Nether flora where it is real food.", impact = "Higher values make each bite slower.")
    int eatTicks = 24;
    @ConfigDoc(value = "Controls Xp Per Nether Meal for the Nether Crimson Feast adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerNetherMeal = 3;
    @ConfigDoc(value = "Longest Fire Resistance meals can stack up to while Nether is masterworked, in ticks.", impact = "Higher values let a run of meals bank more fire immunity.")
    int masterworkMaxResistTicks = 6000;

    public Config() {
      baseCost = 1;
      costFactor = 0.5;
      maxLevel = 4;
      initialCost = 1;
    }
  }
}
