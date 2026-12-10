package art.arcane.adapt.gameplay.proof;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.item.GiveItem;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.item.DormantGolem;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.golem.item.PackedGolem;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.signature.PrefabCrate;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Stacks of items production makes only in play, never through {@code /adapt give}: the retired single-shape chalk
 * wands, a Witch's Shelf mixed splash, an empty Prefab Crate, a dormant golem of each body and a shattered core. Proof
 * give falls back to these when the catalog names nothing, so item cases can hold them.
 */
final class ProofGiveForms {
    private static final DataKey<String> LEGACY_CHALK_TOOL = DataKey.adapt("architect_chalk_tool", DataCodecs.STRING);
    private static final Set<String> LEGACY_CHALK = Set.of("straightedge", "polyline", "compass", "arc_bow");
    private static final String CHALK = "chalk/";
    private static final String DORMANT_GOLEM = "golemancy/dormant_golem/";
    private static final double GOLEM_HEALTH = 20D;

    private ProofGiveForms() {
    }

    /** The form {@code name} names, or null when it names none. */
    static GiveItem form(String name, UUID owner) {
        if (name.startsWith(CHALK) && LEGACY_CHALK.contains(name.substring(CHALK.length()))) {
            String tool = name.substring(CHALK.length());
            return new GiveItem(Id.adapt(name), () -> legacyChalk(tool));
        }
        if (name.startsWith(DORMANT_GOLEM)) {
            GolemBody body = GolemBody.fromId(name.substring(DORMANT_GOLEM.length())).orElse(null);
            return body == null ? null : new GiveItem(Id.adapt(name), () -> GolemItems.dormantGolem(new DormantGolem(packed(owner),
                GolemItems.dormantBlock(body, 0, false), List.of(), List.of(), GOLEM_HEALTH, GOLEM_HEALTH)));
        }
        return switch (name) {
            case "mixed_splash" -> new GiveItem(Id.adapt(name), () -> BrewingDeclarations.MIXED_SPLASH.create(1));
            case "crafting/tool/prefab_crate" -> new GiveItem(Id.adapt(name), () -> PrefabCrate.Crate.ITEM.create(1));
            case "golemancy/shattered_core" -> new GiveItem(Id.adapt(name), () -> GolemItems.shatteredCore(packed(owner), GolemBody.IRON));
            default -> null;
        };
    }

    /** A retired wand as Bukkit worlds still hold it: a stick marked with its old tool, which turns into the wand when held. */
    private static ItemRef legacyChalk(String tool) {
        ItemRef item = AdaptApi.platform().host().items().create(ChalkWandItem.MATERIAL, 1);
        item.data().set(LEGACY_CHALK_TOOL, tool);
        return item;
    }

    private static PackedGolem packed(UUID owner) {
        return new PackedGolem(UUID.randomUUID(), owner, "");
    }
}
