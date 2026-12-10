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

package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ShapedRecipeParser;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.golem.GolemCoreBehaviors;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.item.ConfiguredShapedRecipe;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.golem.node.NodeBehaviors;
import art.arcane.adapt.platform.EngineFeature;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class GolemHarvesterCore extends SimpleAdaptation<GolemHarvesterCore.Config> {
  public static final Id ID = Id.adapt("golem/harvester_core");
  static final String CORE_RECIPE = "golemancy-harvester-core";
  static final String NODE_RECIPE = "golemancy-harvest-node";
  private static final int RECIPE_LEVEL = 1;
  private static final double TICKS_PER_SECOND = 20D;
  private static final long SWEEP_INTERVAL_MILLIS = 5_000L;
  private static final List<PlayerPreference<?>> PREFERENCES =
      List.of(CommonPreferences.ENABLED, GolemancyPreferences.TENDING, GolemancyPreferences.TILLING);

  private final OwnerPreferences owners = new OwnerPreferences(this);
  private final Map<UUID, Long> tends = new ConcurrentHashMap<>();
  private final HarvestSpots spots = new HarvestSpots();
  private final HarvestActions actions = new HarvestActions(this, ThreadLocalRandom::current);
  private final HarvestNodeBehavior harvest = new HarvestNodeBehavior(this, spots, actions);
  private final HarvesterCoreBehavior work = new HarvesterCoreBehavior(this, spots, actions);
  private volatile ParsedCrops parsed;

  public GolemHarvesterCore() {
    super(ID);
    needs(PlatformNeed.partialFeature(EngineFeature.ITEM_STACK_LIMITS, "golem items stack up to their base item's limit"));
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.golemancy.harvester_core");
    setIcon(Id.minecraft("iron_hoe"));
    setInterval(SWEEP_INTERVAL_MILLIS);
    ShapedRecipeParser parser = ShapedRecipeParser.platform(GolemItems.resolver());
    registerGiveItem(GolemItems.giveId("core/" + GolemCoreType.HARVESTER.id()), () -> GolemItems.core(GolemCoreType.HARVESTER));
    registerGiveItem(GolemItems.giveId("node/" + NodeType.HARVEST.id()), () -> GolemItems.node(NodeType.HARVEST));
    GolemancySupport.registerRecipe(this, parser, CORE_RECIPE, getConfig().harvesterCoreRecipe, RECIPE_LEVEL);
    GolemancySupport.registerRecipe(this, parser, NODE_RECIPE, getConfig().harvestNodeRecipe, RECIPE_LEVEL);
  }

  @Override
  public void unregister() {
    NodeBehaviors.unregister(NodeType.HARVEST, harvest);
    GolemCoreBehaviors.unregister(GolemCoreType.HARVESTER, work);
    tends.clear();
    spots.forget();
    super.unregister();
  }

  @Override
  protected void onRuntimeActivated() {
    NodeBehaviors.register(NodeType.HARVEST, harvest);
    GolemCoreBehaviors.register(GolemCoreType.HARVESTER, work);
  }

  @Override
  protected void normalizeLoadedConfig(Config loadedConfig) {
    loadedConfig.bountifulChance = GolemancyRules.fraction(loadedConfig.bountifulChance);
    loadedConfig.workXpPerCrop = GolemancyRules.nonNegative(loadedConfig.workXpPerCrop);
    loadedConfig.tendingIntervalMillis = HarvesterRules.tendingInterval(loadedConfig.tendingIntervalMillis);
  }




  @Override
  public void addStats(int level, StatLines v) {
    Config config = getConfig();
    statLore(v, HarvesterRules.cropsPerAction(config.cropsPerActionByLevel, level), 1);
    statLore(v, TextFormat.YELLOW, "* ", HarvesterRules.actionIntervalTicks(config.actionIntervalTicksByLevel, level) / TICKS_PER_SECOND, 2);
    if (GolemancyRules.unlocked(level, config.extendedCropsLevel)) {
      unlockLore(v, Text.key("adapt.golemancy.harvester_core.lore3"));
    }
    if (GolemancyRules.unlocked(level, config.tendingLevel)) {
      unlockLore(v, Text.key("adapt.golemancy.harvester_core.lore4"));
    }
    if (GolemancyRules.unlocked(level, config.tillingLevel)) {
      unlockLore(v, Text.key("adapt.golemancy.harvester_core.lore5"));
    }
    if (GolemancyRules.unlocked(level, config.bountifulLevel)) {
      statLore(v, Format.pc(config.bountifulChance, 0), 6);
    }
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return PREFERENCES;
  }

  @Override
  public boolean isPlayerPreferenceVisible(PlayerProfile player, PlayerPreference<?> preference) {
    Config config = getConfig();
    if (preference == GolemancyPreferences.TENDING) {
      return GolemancyRules.unlocked(ownerEffectLevel(player.uuid()), config.tendingLevel);
    }
    return preference != GolemancyPreferences.TILLING || GolemancyRules.unlocked(ownerEffectLevel(player.uuid()), config.tillingLevel);
  }

  @Override
  public boolean hasTickDemand() {
    return !tends.isEmpty() || spots.pending();
  }

  @Override
  public void onTick() {
    sweep(System.currentTimeMillis());
  }

  Config config() {
    return getConfig();
  }

  HarvestCrops crops() {
    List<String> names = getConfig().crops;
    ParsedCrops current = parsed;
    if (current == null || current.names() != names) {
      current = new ParsedCrops(names, HarvestCrops.parse(names));
      parsed = current;
    }
    return current.crops();
  }

  boolean tendReady(UUID golem, long nowMillis) {
    Long tendedAt = tends.get(golem);
    return tendedAt == null || nowMillis - tendedAt >= getConfig().tendingIntervalMillis;
  }

  void tended(UUID golem, long nowMillis) {
    tends.put(golem, nowMillis);
  }

  boolean tends(UUID owner) {
    return owners.enabled(owner, GolemancyPreferences.TENDING);
  }

  boolean tills(UUID owner) {
    return owners.enabled(owner, GolemancyPreferences.TILLING);
  }

  void sweep(long nowMillis) {
    long interval = getConfig().tendingIntervalMillis;
    tends.values().removeIf(tendedAt -> nowMillis - tendedAt >= interval);
    spots.sweep(nowMillis);
  }

  private record ParsedCrops(List<String> names, HarvestCrops crops) {
  }

  @ConfigDescription("Golems bound with a Harvester Core harvest and replant ripe crops in a Harvest Node's area, and tend and till the field as the core grows stronger.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Ticks a Harvester spends on each harvest, tilling, planting or tending action after it reaches the spot, by Harvester Core level from level 1 upward. Swiftness runes and Copper Frame's Static Overdrive shorten it. Values below 1 count as 1.", impact = "Lower values make Harvesters work faster.")
    List<Integer> actionIntervalTicksByLevel = new ArrayList<>(List.of(40, 30, 24, 18, 12));
    @ConfigDoc(value = "Crops a Harvester harvests in one action, by Harvester Core level from level 1 upward: the crop it walked to, plus other ripe crops of the same Harvest Node within 3 blocks that no other golem is walking to. Values below 1 count as 1.", impact = "Higher values let Harvesters clear a field faster.")
    List<Integer> cropsPerActionByLevel = new ArrayList<>(List.of(1, 1, 2, 3, 4));
    @ConfigDoc(value = "Blocks Harvesters work, by block name. TORCHFLOWER_CROP covers grown torchflowers on farmland, CAVE_VINES covers both cave vine blocks, MELON, PUMPKIN, SUGAR_CANE, BAMBOO and CACTUS need extendedCropsLevel, and any other name is harvested at its maximum growth age. Unknown names are ignored, and melon and pumpkin stems are ignored with a warning.", impact = "Remove a name to have Harvesters leave that crop alone, or add an ageable crop block to have them harvest it.")
    List<String> crops = new ArrayList<>(HarvestCrops.DEFAULTS);
    @ConfigDoc(value = "Harvester Core level at which Harvesters also harvest melons, pumpkins, sugar cane, bamboo and cactus.", impact = "Lower values unlock these crops sooner.")
    int extendedCropsLevel = 2;
    @ConfigDoc(value = "Harvester Core level at which Harvesters bone meal young crops with Tending, using bone meal from their linked home chest.", impact = "Lower values unlock Tending sooner.")
    int tendingLevel = 3;
    @ConfigDoc(value = "Milliseconds after a Harvester uses bone meal before it can use another, at least 1000.", impact = "Lower values let Harvesters bone meal crops more often and use more bone meal.")
    long tendingIntervalMillis = 10_000L;
    @ConfigDoc(value = "Harvester Core level at which Harvesters re-till bare dirt into farmland and plant empty farmland with seeds they carry.", impact = "Lower values unlock Tilling sooner.")
    int tillingLevel = 4;
    @ConfigDoc(value = "Harvester Core level at which each harvest has a chance to roll its drops a second time with Bountiful.", impact = "Lower values unlock Bountiful sooner.")
    int bountifulLevel = 5;
    @ConfigDoc(value = "Chance, from 0 to 1, that a Bountiful harvest rolls its drops a second time. 0.1 is 10%.", impact = "Higher values give more extra drops.")
    double bountifulChance = 0.1;
    @ConfigDoc(value = "Golemancy work XP paid for each crop a Harvester harvests. Tilling, planting and tending pay none. Values below 0 count as 0.", impact = "Higher values pay more XP for harvests.")
    double workXpPerCrop = 0.4;
    @ConfigDoc(value = "Crafting recipe for the Harvester Core, unlocked at Harvester Core level 1.", impact = "Edit the rows, keys, result or amount to change the recipe; changes apply after a restart.")
    ConfiguredShapedRecipe harvesterCoreRecipe = new ConfiguredShapedRecipe()
        .rows(" X ", "YBY", " Z ")
        .key('X', "IRON_HOE")
        .key('Y', "WHEAT")
        .key('Z', "COMPOSTER")
        .key('B', "golemancy:blank_core")
        .result("golemancy:core/harvester", 1);
    @ConfigDoc(value = "Crafting recipe for the Harvest Node, unlocked at Harvester Core level 1.", impact = "Edit the rows, keys, result or amount to change the recipe; changes apply after a restart.")
    ConfiguredShapedRecipe harvestNodeRecipe = new ConfiguredShapedRecipe()
        .rows(" X ", " B ", "   ")
        .key('X', "IRON_HOE")
        .key('B', "golemancy:blank_node")
        .result("golemancy:node/harvest", 1);

    public Config() {
      costFactor = 0.6;
      initialCost = 2;
      baseCost = 3;
      requires = new ArrayList<>(List.of("adapt:golem/node_weaving@1"));
    }
  }
}
