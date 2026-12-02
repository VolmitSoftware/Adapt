package art.arcane.adapt.mod.registry;

import art.arcane.adapt.api.declare.ItemComponent;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.platform.data.NbtValues;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataValue;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.nbt.Tag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;

/**
 * Declared item components as registered data components holding the tag their codec writes. A component with a
 * tooltip also keeps its rendered lines in a second synced component, so a client without the core draws them.
 */
public final class ModComponents {
    private static final Map<Id, DataComponentType<Tag>> TYPES = new LinkedHashMap<>();
    private static final Map<Id, DataComponentType<Tag>> LINES = new LinkedHashMap<>();

    private ModComponents() {
    }

    public static synchronized void register(Collection<ItemComponent.Definition<?>> components, BiConsumer<Id, DataComponentType<?>> sink) {
        for (ItemComponent.Definition<?> component : components) {
            DataComponentType<Tag> type = TYPES.computeIfAbsent(component.id(), (Id id) -> synced());
            sink.accept(component.id(), type);
            if (component.hasTooltip()) {
                Id linesId = linesId(component.id());
                DataComponentType<Tag> lines = LINES.computeIfAbsent(component.id(), (Id id) -> synced());
                sink.accept(linesId, lines);
            }
        }
    }

    /** The tooltip lines the server rendered for {@code component} on this stack, or empty. */
    public static List<String> lines(ItemStack stack, Id component) {
        DataComponentType<Tag> type = LINES.get(component);
        Tag tag = type == null || stack == null ? null : stack.get(type);
        if (tag == null) {
            return List.of();
        }
        List<String> lines = DataCodecs.STRING_LIST.decode(NbtValues.fromTag(tag));
        return lines == null ? List.of() : lines;
    }

    /** Whether the stack carries synced lines for {@code component}, even none. */
    public static boolean hasLines(ItemStack stack, Id component) {
        DataComponentType<Tag> type = LINES.get(component);
        return type != null && stack != null && stack.has(type);
    }

    static <D> Optional<D> read(ItemComponent.Definition<D> definition, ItemRef item) {
        DataComponentType<Tag> type = TYPES.get(definition.id());
        Tag tag = type == null ? null : ModRefs.item(item).get(type);
        if (tag == null) {
            return Optional.empty();
        }
        DataValue value = NbtValues.fromTag(tag);
        return Optional.ofNullable(definition.codec().decode(value));
    }

    static <D> boolean write(ItemComponent.Definition<D> definition, ItemRef item, D data) {
        DataComponentType<Tag> type = TYPES.get(definition.id());
        ItemStack stack = ModRefs.item(item);
        if (type == null || stack.isEmpty()) {
            return false;
        }
        stack.set(type, NbtValues.toTag(definition.codec().encode(data)));
        syncLines(definition, item, stack);
        return true;
    }

    static boolean remove(ItemComponent.Definition<?> definition, ItemRef item) {
        DataComponentType<Tag> type = TYPES.get(definition.id());
        ItemStack stack = ModRefs.item(item);
        if (type == null || stack.remove(type) == null) {
            return false;
        }
        DataComponentType<Tag> lines = LINES.get(definition.id());
        if (lines != null) {
            stack.remove(lines);
        }
        return true;
    }

    private static void syncLines(ItemComponent.Definition<?> definition, ItemRef item, ItemStack stack) {
        DataComponentType<Tag> type = LINES.get(definition.id());
        if (type == null) {
            return;
        }
        List<String> lines;
        try {
            lines = definition.tooltip(item);
        } catch (RuntimeException unreadable) {
            lines = List.of();
        }
        if (lines.isEmpty()) {
            stack.remove(type);
        } else {
            stack.set(type, NbtValues.toTag(DataCodecs.STRING_LIST.encode(lines)));
        }
    }

    static Id linesId(Id component) {
        return Id.of(component.namespace(), component.path() + "_lines");
    }

    private static DataComponentType<Tag> synced() {
        return DataComponentType.<Tag>builder().persistent(ExtraCodecs.NBT).networkSynchronized(ByteBufCodecs.TAG).build();
    }
}
