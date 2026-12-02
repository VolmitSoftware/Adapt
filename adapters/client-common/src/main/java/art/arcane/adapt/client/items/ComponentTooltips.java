package art.arcane.adapt.client.items;

import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.api.internal.DeclarationLog;
import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.registry.ModComponents;
import art.arcane.adapt.mod.platform.ModText;
import art.arcane.adapt.platform.item.ItemRef;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Lines of declared item components under an item's name. The server renders them into a synced component when it
 * writes the data, so a remote client draws them too; a stack written before that falls back to the running core.
 */
public final class ComponentTooltips {
    private static volatile List<ItemComponent.Definition<?>> withTooltips;

    private ComponentTooltips() {
    }

    /** {@code lines} with every component line of {@code stack} after the name, or {@code lines} itself. */
    public static List<Component> append(ItemStack stack, List<Component> lines) {
        if (stack == null || stack.isEmpty() || lines == null) {
            return lines;
        }
        List<ItemComponent.Definition<?>> definitions = definitions();
        if (definitions.isEmpty()) {
            return lines;
        }
        boolean local = DeclaredContent.current().registered();
        ItemRef item = null;
        List<Component> added = new ArrayList<>();
        for (ItemComponent.Definition<?> definition : definitions) {
            List<String> component;
            if (ModComponents.hasLines(stack, definition.id())) {
                component = ModComponents.lines(stack, definition.id());
            } else if (local) {
                item = item == null ? ModRefs.item(stack) : item;
                component = definition.tooltip(item);
            } else {
                component = List.of();
            }
            for (String line : component) {
                added.add(ModText.itemText(line));
            }
        }
        if (added.isEmpty()) {
            return lines;
        }
        List<Component> merged = new ArrayList<>(lines.size() + added.size());
        int split = Math.min(1, lines.size());
        merged.addAll(lines.subList(0, split));
        merged.addAll(added);
        merged.addAll(lines.subList(split, lines.size()));
        return merged;
    }

    /** Forgets the cached component list, so the next tooltip reads the declarations again. */
    public static void reset() {
        withTooltips = null;
    }

    private static List<ItemComponent.Definition<?>> definitions() {
        List<ItemComponent.Definition<?>> cached = withTooltips;
        if (cached == null) {
            List<ItemComponent.Definition<?>> found = new ArrayList<>();
            for (ItemComponent.Definition<?> definition : DeclarationLog.snapshot().components().values()) {
                if (definition.hasTooltip()) {
                    found.add(definition);
                }
            }
            cached = List.copyOf(found);
            withTooltips = cached;
        }
        return cached;
    }
}
