package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.AdaptationView;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.client.view.PlayerAccess;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.PreferenceChoiceView;
import art.arcane.adapt.client.view.PreferenceView;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.client.view.SkillLineView;
import art.arcane.adapt.client.view.SkillView;
import art.arcane.adapt.util.common.misc.ItemLooks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A Golemancy guide for the screen preview and tests, with the skill and a player who has learned Animus Binding and
 * Iron Frame: open how-to pages, open and locked item pages, and the closing unlocks page.
 */
public final class GuideSamples {
    public static final String SKILL = "golemancy";
    public static final String BINDING = "golemancy-animus-binding";
    public static final String WEAVING = "golemancy-node-weaving";
    public static final String GATHERER = "golemancy-gatherer-core";
    public static final String IRON = "golemancy-iron-frame";

    private GuideSamples() {
    }

    /** The preview catalog with Golemancy added. */
    public static CatalogView catalog() {
        CatalogView base = PreviewSamples.catalog();
        List<SkillView> skills = new ArrayList<>(base.skills());
        skills.add(new SkillView(SKILL, "Golemancy", "Build golems, bind them with cores and put them to work.",
                IconRef.item("minecraft:carved_pumpkin"), 0x00AAAA, true, List.of(), List.of(), List.of(
                adaptation(BINDING, "Animus Binding", "Bind a golem with an Animus Core.", "minecraft:amethyst_shard", 5),
                adaptation(WEAVING, "Node Weaving", "Anchor nodes that tell golems where to work.", "minecraft:clay_ball", 5),
                adaptation(IRON, "Iron Frame", "Bind and strengthen iron golems.", "minecraft:iron_block", 5),
                adaptation(GATHERER, "Gatherer Core", "Golems that pick up items and deliver them.", "minecraft:hopper", 5))));
        return new CatalogView(base.revision(), base.locale(), skills, base.preferences(), MasterworkView.NONE);
    }

    /** The preview player with Golemancy progress: Animus Binding I and Iron Frame I. */
    public static PlayerView player() {
        PlayerView base = PreviewSamples.player();
        List<SkillLineView> lines = new ArrayList<>(base.skills());
        lines.add(new SkillLineView(SKILL, 800.0D, 4, 0.3D, 400.0D, 6L, MasterworkState.HIDDEN));
        Map<String, Integer> levels = new HashMap<>(base.adaptationLevels());
        levels.put(BINDING, 1);
        levels.put(IRON, 1);
        PlayerAccess access = base.access();
        List<String> shown = new ArrayList<>(access.skills());
        shown.add(SKILL);
        Map<String, List<List<String>>> rows = new HashMap<>(access.adaptationRows());
        rows.put(SKILL, List.of(List.of(BINDING, WEAVING), List.of(IRON), List.of(GATHERER)));
        return new PlayerView(base.header(), lines, levels, base.preferences(),
                new PlayerAccess(access.debug(), access.refunds(), access.preferences(), shown, rows));
    }

    public static GuideView guide() {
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
        String howTo = "How to";
        String items = "Items";
        List<GuideView.Entry> entries = List.of(
                new GuideView.Entry("build", howTo, item("minecraft:carved_pumpkin", 1), "Build and wake a golem", "", 0, "", List.of(
                        new GuideView.Line("Build the body the vanilla way, then bind it with a core."),
                        new GuideView.Step(1, "Stand four iron blocks in a T.", List.of(item("minecraft:iron_block", 4)), RecipeView.Item.NONE),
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
                                List.of(collection), RecipeView.Item.NONE),
                        new GuideView.Step(2, "Sneak and right-click a chest with a Deposit Node.", List.of(deposit, item("minecraft:chest", 1)),
                                RecipeView.Item.NONE),
                        new GuideView.Step(3, "Give both nodes the golem's channel. It carries what it picks up to the chest.",
                                List.of(crook), gatherer))),
                new GuideView.Entry("crook", items, crook, "Artificer's Crook", BINDING, 1, "Unlocks with Animus Binding I", List.of(
                        new GuideView.Recipe(shaped(BINDING, 3, List.of(RecipeView.Item.NONE, item("minecraft:amethyst_shard", 1), RecipeView.Item.NONE,
                                item("minecraft:redstone", 1), item("minecraft:iron_hoe", 1), item("minecraft:redstone", 1),
                                RecipeView.Item.NONE, item("minecraft:copper_ingot", 1), RecipeView.Item.NONE), crook)),
                        new GuideView.Line("Right-click your golem to open its window. Sneak and right-click a node to edit it."))),
                new GuideView.Entry("blank-core", items, blank, "Blank Animus Core", BINDING, 1, "Unlocks with Animus Binding I", List.of(
                        new GuideView.Recipe(shaped(BINDING, 3, List.of(item("minecraft:amethyst_shard", 1), item("minecraft:redstone", 1),
                                item("minecraft:amethyst_shard", 1), item("minecraft:redstone", 1), item("minecraft:ender_pearl", 1),
                                item("minecraft:redstone", 1), item("minecraft:amethyst_shard", 1), item("minecraft:redstone", 1),
                                item("minecraft:amethyst_shard", 1)), blank)),
                        new GuideView.Row("Fits", List.of(frostBody, copperBody, ironBody, boneBody)),
                        new GuideView.Line("Binds a golem as a companion. Every role core starts from one."))),
                new GuideView.Entry("gatherer-core", items, gatherer, "Gatherer Core", GATHERER, 1, "Unlocks with Gatherer Core I", List.of(
                        new GuideView.Recipe(shaped(GATHERER, 3, List.of(RecipeView.Item.NONE, item("minecraft:bundle", 1), RecipeView.Item.NONE,
                                item("minecraft:string", 1), blank, item("minecraft:string", 1),
                                RecipeView.Item.NONE, item("minecraft:hopper", 1), RecipeView.Item.NONE), gatherer)),
                        new GuideView.Row("Fits", List.of(frostBody, copperBody, ironBody)))),
                new GuideView.Entry("blank-node", items, node, "Blank Node", WEAVING, 1, "Unlocks with Node Weaving I", List.of(
                        new GuideView.Recipe(shaped(WEAVING, 3, List.of(item("minecraft:clay_ball", 1), item("minecraft:redstone", 1),
                                item("minecraft:clay_ball", 1), item("minecraft:redstone", 1), item("minecraft:amethyst_shard", 1),
                                item("minecraft:redstone", 1), item("minecraft:clay_ball", 1), item("minecraft:redstone", 1),
                                item("minecraft:clay_ball", 1)), counted(node, 4))))),
                new GuideView.Entry("unlocks", "Progress", item("minecraft:carved_pumpkin", 1), "What unlocks what", "", 0, "", List.of(
                        new GuideView.Row("Animus Binding I", List.of(crook, blank)),
                        new GuideView.Row("Node Weaving I", List.of(node)),
                        new GuideView.Row("Gatherer Core I", List.of(collection, gatherer)))));
        return new GuideView(SKILL, entries);
    }

    private static RecipeView shaped(String adaptationId, int width, List<RecipeView.Item> cells, RecipeView.Item result) {
        return new RecipeView(adaptationId, RecipeView.Kind.SHAPED, 1, result.icon().itemId(), width, cells, result);
    }

    private static RecipeView.Item item(String id, int count) {
        return new RecipeView.Item(IconRef.item(id), "", "", count, List.of());
    }

    private static RecipeView.Item look(String id, String look, String name) {
        return new RecipeView.Item(new IconRef(id, ItemLooks.number(look), null, null), name, "", 1, List.of());
    }

    private static RecipeView.Item counted(RecipeView.Item item, int count) {
        return new RecipeView.Item(item.icon(), item.name(), item.nameKey(), count, item.effects());
    }

    private static AdaptationView adaptation(String id, String name, String description, String icon, int maxLevel) {
        List<Integer> costs = new ArrayList<>();
        List<Integer> powers = new ArrayList<>();
        List<List<String>> stats = new ArrayList<>();
        for (int level = 1; level <= maxLevel; level++) {
            costs.add(3 + level);
            powers.add(level == 1 ? 1 : 0);
            stats.add(List.of("§a+ " + level + " §7golems"));
        }
        return new AdaptationView(id, SKILL, name, description, "", IconRef.item(icon), true, maxLevel, false, costs, costs, powers, List.of(),
                stats, List.of(new PreferenceView("enabled", "Adaptation enabled", "ON", List.of(
                        new PreferenceChoiceView("ON", "On", IconRef.item("minecraft:lime_dye"), 0),
                        new PreferenceChoiceView("OFF", "Off", IconRef.item("minecraft:gray_dye"), 0)), true)), List.of());
    }
}
