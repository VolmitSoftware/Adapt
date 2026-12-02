package art.arcane.adapt.mod.registry;

import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;

/**
 * Declared item components as a tag under the component's id in the stack's custom data. A component with a tooltip
 * also keeps its rendered lines beside it, which reach the client with the stack's tag.
 */
public final class ModComponents {
    private ModComponents() {
    }

    /** The tooltip lines the server rendered for {@code component} on this stack, or empty. */
    public static List<String> lines(ItemStack stack, Id component) {
        if (stack == null || stack.isEmpty()) {
            return List.of();
        }
        List<String> lines = ModRefs.item(stack).data().get(linesKey(component));
        return lines == null ? List.of() : lines;
    }

    /** Whether the stack carries synced lines for {@code component}, even none. */
    public static boolean hasLines(ItemStack stack, Id component) {
        return stack != null && !stack.isEmpty() && ModRefs.item(stack).data().hasAny(linesId(component));
    }

    static <D> Optional<D> read(ItemComponent.Definition<D> definition, ItemRef item) {
        if (item.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(item.data().get(key(definition)));
    }

    static <D> boolean write(ItemComponent.Definition<D> definition, ItemRef item, D data) {
        if (item.isEmpty()) {
            return false;
        }
        item.data().set(key(definition), data);
        if (definition.hasTooltip()) {
            List<String> lines;
            try {
                lines = definition.tooltip(item);
            } catch (RuntimeException unreadable) {
                lines = List.of();
            }
            if (lines.isEmpty()) {
                item.data().remove(linesId(definition.id()));
            } else {
                item.data().set(linesKey(definition.id()), lines);
            }
        }
        return true;
    }

    static boolean remove(ItemComponent.Definition<?> definition, ItemRef item) {
        if (item.isEmpty() || !item.data().hasAny(definition.id())) {
            return false;
        }
        item.data().remove(definition.id());
        item.data().remove(linesId(definition.id()));
        return true;
    }

    private static <D> DataKey<D> key(ItemComponent.Definition<D> definition) {
        return DataKey.of(definition.id(), definition.codec());
    }

    private static DataKey<List<String>> linesKey(Id component) {
        return DataKey.of(linesId(component), DataCodecs.STRING_LIST);
    }

    static Id linesId(Id component) {
        return Id.of(component.namespace(), component.path() + "_lines");
    }
}
