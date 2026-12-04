package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.AdaptationView;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.client.view.PlayerAccess;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.client.view.SkillLineView;
import art.arcane.adapt.client.view.SkillView;
import art.arcane.adapt.util.common.misc.ItemLooks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Recipe pages for {@link ScreenPreview} and tests, modelled on real ones: Elevator's wool ring round an ender pearl (any
 * wool), Etched Reforge's smithing (any gear, any material), Shield Patch's shield and planks (any planks) and a rune
 * infusion at its plinth (a station recipe, with a stronger rune a level later). The player has level I of each.
 */
public final class RecipeSamples {
    public static final String ELEVATOR = "architect-elevator";
    public static final String REFORGE = "crafting-etched-reforge";
    public static final String PATCH = "blocking-shield-patch";
    public static final String RUNES = "golemancy-runic-augments";
    private static final List<String> COLOURS = List.of("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
            "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black");
    private static final List<String> WOODS = List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry",
            "pale_oak", "bamboo", "crimson", "warped");

    private RecipeSamples() {
    }

    /** {@link GuideSamples}' catalog with Runic Augments in its Golemancy and a skill for each other sample page. */
    public static CatalogView catalog() {
        CatalogView base = GuideSamples.catalog();
        List<SkillView> skills = new ArrayList<>();
        for (SkillView skill : base.skills()) {
            if (!skill.id().equals(GuideSamples.SKILL)) {
                skills.add(skill);
                continue;
            }
            List<AdaptationView> adaptations = new ArrayList<>(skill.adaptations());
            adaptations.add(adaptation(RUNES, GuideSamples.SKILL, "Runic Augments", "minecraft:lodestone"));
            skills.add(new SkillView(skill.id(), skill.name(), skill.description(), skill.icon(), skill.color(), skill.enabled(),
                    skill.rowGroups(), skill.preferences(), adaptations));
        }
        skills.add(skill("architect", "Architect", 0xC4A000, adaptation(ELEVATOR, "architect", "Elevator", "minecraft:heavy_weighted_pressure_plate")));
        skills.add(skill("crafting", "Crafting", 0xAA5500, adaptation(REFORGE, "crafting", "Etched Reforge", "minecraft:bookshelf")));
        skills.add(skill("blocking", "Blocking", 0x5555FF, adaptation(PATCH, "blocking", "Shield Patch", "minecraft:shield")));
        return new CatalogView(base.revision(), base.locale(), skills, base.preferences(), MasterworkView.NONE);
    }

    /** {@link GuideSamples}' player with level I of every sample page. */
    public static PlayerView player() {
        PlayerView base = GuideSamples.player();
        List<SkillLineView> lines = new ArrayList<>(base.skills());
        Map<String, Integer> levels = new HashMap<>(base.adaptationLevels());
        PlayerAccess access = base.access();
        List<String> shown = new ArrayList<>(access.skills());
        Map<String, List<List<String>>> rows = new HashMap<>(access.adaptationRows());
        for (String[] page : new String[][] {{"architect", ELEVATOR}, {"crafting", REFORGE}, {"blocking", PATCH}}) {
            lines.add(new SkillLineView(page[0], 800.0D, 4, 0.3D, 400.0D, 6L, MasterworkState.HIDDEN));
            levels.put(page[1], 1);
            shown.add(page[0]);
            rows.put(page[0], List.of(List.of(page[1])));
        }
        levels.put(RUNES, 1);
        List<List<String>> golemancy = new ArrayList<>(rows.get(GuideSamples.SKILL));
        golemancy.add(List.of(RUNES));
        rows.put(GuideSamples.SKILL, golemancy);
        return new PlayerView(base.header(), lines, levels, base.preferences(),
                new PlayerAccess(access.debug(), access.refunds(), access.preferences(), shown, rows));
    }

    /** Every sample recipe, page by page. */
    public static List<RecipeView> recipes() {
        List<RecipeView> recipes = new ArrayList<>();
        recipes.add(elevator());
        recipes.add(reforge());
        recipes.add(patch());
        recipes.addAll(infusions());
        return List.copyOf(recipes);
    }

    static RecipeView elevator() {
        RecipeView.Item wool = any("minecraft:%s_wool", COLOURS);
        RecipeView.Item pearl = item("minecraft:ender_pearl", 1);
        return new RecipeView(ELEVATOR, RecipeView.Kind.SHAPED, 1, "elevator", 3, List.of(wool, wool, wool, wool, pearl, wool, wool, wool, wool),
                look("minecraft:note_block", "architect-elevator", "Elevator"));
    }

    static RecipeView reforge() {
        List<String> gear = List.of("iron_sword", "iron_pickaxe", "iron_axe", "iron_chestplate", "diamond_sword", "diamond_pickaxe",
                "diamond_chestplate", "golden_sword", "netherite_sword");
        List<String> materials = List.of("iron_ingot", "diamond", "gold_ingot", "netherite_ingot");
        RecipeView.Item book = item("minecraft:enchanted_book", 1);
        return new RecipeView(REFORGE, RecipeView.Kind.SMITHING, 1, "reforge", 0,
                List.of(book, any("minecraft:%s", gear), any("minecraft:%s", materials)), book);
    }

    static RecipeView patch() {
        RecipeView.Item shield = item("minecraft:shield", 1);
        RecipeView.Item planks = any("minecraft:%s_planks", WOODS);
        return new RecipeView(PATCH, RecipeView.Kind.SHAPELESS, 1, "patch", 0, List.of(shield, planks, planks, planks), shield);
    }

    /** A swiftness rune at a plinth: the lodestone, the blank rune at the centre, four pedestal items; its second tier a level later. */
    static List<RecipeView> infusions() {
        RecipeView.Item lodestone = item("minecraft:lodestone", 1);
        RecipeView.Item blank = look("minecraft:plenty_pottery_sherd", "golemancy-rune-blank", "Blank Rune");
        RecipeView.Item first = look("minecraft:explorer_pottery_sherd", "golemancy-rune-swiftness-1", "Swiftness Rune I");
        RecipeView.Item second = look("minecraft:explorer_pottery_sherd", "golemancy-rune-swiftness-2", "Swiftness Rune II");
        RecipeView.Item sugar = item("minecraft:sugar", 8);
        RecipeView.Item feather = item("minecraft:feather", 4);
        RecipeView.Item wind = new RecipeView.Item(IconRef.item("minecraft:breeze_rod"), "", "", 1, List.of(),
                List.of(item("minecraft:phantom_membrane", 1)));
        return List.of(
                new RecipeView(RUNES, RecipeView.Kind.STATION, 1, "swiftness-1", 0, List.of(lodestone, blank, sugar, feather, wind, feather), first),
                new RecipeView(RUNES, RecipeView.Kind.STATION, 2, "swiftness-2", 0, List.of(lodestone, first, sugar, wind, sugar, wind), second));
    }

    /** The first of {@code names} in {@code pattern}, taking any of the rest. */
    private static RecipeView.Item any(String pattern, List<String> names) {
        List<RecipeView.Item> alternatives = new ArrayList<>();
        for (String name : names.subList(1, names.size())) {
            alternatives.add(item(String.format(pattern, name), 1));
        }
        return new RecipeView.Item(IconRef.item(String.format(pattern, names.get(0))), "", "", 1, List.of(), alternatives);
    }

    private static RecipeView.Item item(String id, int count) {
        return new RecipeView.Item(IconRef.item(id), "", "", count, List.of());
    }

    private static RecipeView.Item look(String id, String look, String name) {
        return new RecipeView.Item(new IconRef(id, ItemLooks.number(look), null, null), name, "", 1, List.of());
    }

    private static SkillView skill(String id, String name, int colour, AdaptationView adaptation) {
        return new SkillView(id, name, "", IconRef.item(adaptation.icon().itemId()), colour, true, List.of(), List.of(), List.of(adaptation));
    }

    private static AdaptationView adaptation(String id, String skillId, String name, String icon) {
        return new AdaptationView(id, skillId, name, "", "", IconRef.item(icon), true, 3, false, List.of(4, 5, 6), List.of(4, 5, 6), List.of(1, 0, 0),
                List.of(), List.of(List.of("§a+1 §7level"), List.of("§a+2 §7levels"), List.of("§a+3 §7levels")), List.of(), List.of());
    }
}
