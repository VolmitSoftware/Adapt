package art.arcane.adapt.engine.gui;

import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.client.view.PlayerAccess;
import art.arcane.adapt.client.view.PlayerHeader;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.util.common.misc.ItemLooks;

import java.util.List;
import java.util.Map;

/**
 * The client-common GuideSamples guide for core tests: a Golemancy guide and a player who has learned Animus Binding I
 * and Iron Frame I.
 */
final class GuideFixture {
  static final String SKILL = "golemancy";
  static final String BINDING = "golemancy-animus-binding";
  static final String WEAVING = "golemancy-node-weaving";
  static final String GATHERER = "golemancy-gatherer-core";
  static final String IRON = "golemancy-iron-frame";

  private GuideFixture() {
  }

  static PlayerView player() {
    return player(Map.of(BINDING, 1, IRON, 1), false);
  }

  static PlayerView player(Map<String, Integer> levels, boolean debug) {
    return new PlayerView(new PlayerHeader(1, 0D, 0, 0, 0L), List.of(), levels, List.of(),
        new PlayerAccess(debug, true, true, List.of(SKILL), Map.of()));
  }

  static GuideView guide() {
    RecipeView.Item crook = look("minecraft:iron_hoe", "golemancy-crook", "Artificer's Crook");
    RecipeView.Item blank = look("minecraft:firework_star", "golemancy-core-blank", "Blank Animus Core");
    RecipeView.Item gatherer = look("minecraft:firework_star", "golemancy-core-gatherer", "Gatherer Core");
    RecipeView.Item node = look("minecraft:clay_ball", "golemancy-node-blank", "Blank Node");
    RecipeView.Item collection = look("minecraft:brick", "golemancy-node-collection", "Collection Node");
    RecipeView.Item deposit = look("minecraft:brick", "golemancy-node-deposit", "Deposit Node");
    RecipeView.Item ironBody = look("minecraft:iron_block", "golemancy-dormant-iron", "Iron Golem");
    RecipeView.Item frostBody = look("minecraft:snow_block", "golemancy-dormant-frost", "Snow Golem");
    RecipeView.Item copperBody = look("minecraft:copper_block", "golemancy-dormant-copper-0", "Copper Golem");
    RecipeView.Item boneBody = look("minecraft:bone_block", "golemancy-dormant-bone", "Bone Golem");
    RecipeView.Item none = RecipeView.Item.NONE;
    String howTo = "How to";
    String items = "Items";
    List<GuideView.Entry> entries = List.of(
        new GuideView.Entry("build", howTo, item("minecraft:carved_pumpkin", 1), "Build and wake a golem", "", 0, "", List.of(
            new GuideView.Line("Build the body the vanilla way, then bind it with a core."),
            new GuideView.Step(1, "Stand four iron blocks in a T.", List.of(item("minecraft:iron_block", 4)), none),
            new GuideView.Step(2, "Put a carved pumpkin on top. The iron golem wakes.",
                List.of(item("minecraft:carved_pumpkin", 1)), item("minecraft:iron_golem_spawn_egg", 1)),
            new GuideView.Step(3, "Hold a Blank Animus Core, sneak and right-click the golem. Stay close until the ritual ends.",
                List.of(blank), ironBody),
            new GuideView.Line("Example: an iron golem bound with a Blank Animus Core follows you and fights for you."))),
        new GuideView.Entry("role", howTo, gatherer, "Give a golem a role", "", 0, "", List.of(
            new GuideView.Line("A golem keeps the role of the core it was bound with."),
            new GuideView.Step(1, "Craft a role core around a Blank Animus Core.", List.of(blank), gatherer),
            new GuideView.Step(2, "Sneak and right-click a fresh golem with the role core.", List.of(gatherer), ironBody),
            new GuideView.Line("To change the role, release the golem with the Crook and bind it again."))),
        new GuideView.Entry("gather", howTo, collection, "Gather into a chest", GATHERER, 1, "Unlocks with Gatherer Core I", List.of(
            new GuideView.Step(1, "Sneak and right-click the ground with a Collection Node. Set its area with the Crook.",
                List.of(collection), none),
            new GuideView.Step(2, "Sneak and right-click a chest with a Deposit Node.", List.of(deposit, item("minecraft:chest", 1)), none),
            new GuideView.Step(3, "Give both nodes the golem's channel. It carries what it picks up to the chest.",
                List.of(crook), gatherer))),
        new GuideView.Entry("crook", items, crook, "Artificer's Crook", BINDING, 1, "Unlocks with Animus Binding I", List.of(
            new GuideView.Recipe(shaped(BINDING, List.of(none, item("minecraft:amethyst_shard", 1), none,
                item("minecraft:redstone", 1), item("minecraft:iron_hoe", 1), item("minecraft:redstone", 1),
                none, item("minecraft:copper_ingot", 1), none), crook)),
            new GuideView.Line("Right-click your golem to open its window. Sneak and right-click a node to edit it."))),
        new GuideView.Entry("blank-core", items, blank, "Blank Animus Core", BINDING, 1, "Unlocks with Animus Binding I", List.of(
            new GuideView.Recipe(shaped(BINDING, List.of(item("minecraft:amethyst_shard", 1), item("minecraft:redstone", 1),
                item("minecraft:amethyst_shard", 1), item("minecraft:redstone", 1), item("minecraft:ender_pearl", 1),
                item("minecraft:redstone", 1), item("minecraft:amethyst_shard", 1), item("minecraft:redstone", 1),
                item("minecraft:amethyst_shard", 1)), blank)),
            new GuideView.Row("Fits", List.of(frostBody, copperBody, ironBody, boneBody)),
            new GuideView.Line("Binds a golem as a companion. Every role core starts from one."))),
        new GuideView.Entry("gatherer-core", items, gatherer, "Gatherer Core", GATHERER, 1, "Unlocks with Gatherer Core I", List.of(
            new GuideView.Recipe(shaped(GATHERER, List.of(none, item("minecraft:bundle", 1), none,
                item("minecraft:string", 1), blank, item("minecraft:string", 1),
                none, item("minecraft:hopper", 1), none), gatherer)),
            new GuideView.Row("Fits", List.of(frostBody, copperBody, ironBody)))),
        new GuideView.Entry("blank-node", items, node, "Blank Node", WEAVING, 1, "Unlocks with Node Weaving I", List.of(
            new GuideView.Recipe(shaped(WEAVING, List.of(item("minecraft:clay_ball", 1), item("minecraft:redstone", 1),
                item("minecraft:clay_ball", 1), item("minecraft:redstone", 1), item("minecraft:amethyst_shard", 1),
                item("minecraft:redstone", 1), item("minecraft:clay_ball", 1), item("minecraft:redstone", 1),
                item("minecraft:clay_ball", 1)), counted(node, 4))))),
        new GuideView.Entry("unlocks", "Progress", item("minecraft:carved_pumpkin", 1), "What unlocks what", "", 0, "", List.of(
            new GuideView.Row("Animus Binding I", List.of(crook, blank)),
            new GuideView.Row("Node Weaving I", List.of(node)),
            new GuideView.Row("Gatherer Core I", List.of(collection, gatherer)))));
    return new GuideView(SKILL, entries);
  }

  /** The level the recipe list's viewer has. */
  static final int RECIPE_LEVEL = 2;

  /**
   * An adaptation's recipe list: a shaped recipe whose wool slots take any wool, a smithing recipe, a brew, a plinth
   * infusion, and a shapeless recipe above {@link #RECIPE_LEVEL}.
   */
  static List<RecipeView> recipes() {
    String page = "architect-elevator";
    RecipeView.Item wool = new RecipeView.Item(IconRef.item("minecraft:white_wool"), "", "", 1, List.of(),
        List.of(item("minecraft:black_wool", 1), item("minecraft:blue_wool", 1)));
    RecipeView.Item elevator = look("minecraft:note_block", "architect-elevator", "Elevator");
    RecipeView.Item none = RecipeView.Item.NONE;
    RecipeView.Item heart = look("minecraft:heart_of_the_sea", "golemancy-masterwork-heart", "Masterwork Heart");
    return List.of(
        new RecipeView(page, RecipeView.Kind.SHAPED, 1, "elevator", 3, List.of(wool, wool, wool, wool,
            item("minecraft:ender_pearl", 1), wool, wool, wool, wool), elevator),
        new RecipeView(page, RecipeView.Kind.SMITHING, 1, "boots", 0, List.of(none, item("minecraft:diamond_boots", 1),
            item("minecraft:feather", 1)), item("minecraft:diamond_boots", 1)),
        new RecipeView(page, RecipeView.Kind.BREWING, 2, "swiftness", 0, List.of(item("minecraft:potion", 1),
            item("minecraft:sugar", 1)), item("minecraft:potion", 1)),
        new RecipeView(page, RecipeView.Kind.STATION, 2, "heart", 0, List.of(item("minecraft:lodestone", 1),
            item("minecraft:heart_of_the_sea", 1), item("minecraft:diamond_block", 1), item("minecraft:iron_block", 1),
            item("minecraft:copper_block", 1), item("minecraft:snow_block", 1)), heart),
        new RecipeView(page, RecipeView.Kind.SHAPELESS, 3, "chalk", 0, List.of(item("minecraft:stick", 1),
            item("minecraft:string", 1)), item("minecraft:stick", 1)));
  }

  static GuideView.Entry entry(String id) {
    for (GuideView.Entry entry : guide().entries()) {
      if (entry.id().equals(id)) {
        return entry;
      }
    }
    throw new IllegalArgumentException(id);
  }

  private static RecipeView shaped(String adaptationId, List<RecipeView.Item> cells, RecipeView.Item result) {
    return new RecipeView(adaptationId, RecipeView.Kind.SHAPED, 1, result.icon().itemId(), 3, cells, result);
  }

  static RecipeView.Item item(String id, int count) {
    return new RecipeView.Item(IconRef.item(id), "", "", count, List.of());
  }

  private static RecipeView.Item look(String id, String look, String name) {
    return new RecipeView.Item(new IconRef(id, ItemLooks.number(look), null, null), name, "", 1, List.of());
  }

  private static RecipeView.Item counted(RecipeView.Item item, int count) {
    return new RecipeView.Item(item.icon(), item.name(), item.nameKey(), count, item.effects());
  }
}
