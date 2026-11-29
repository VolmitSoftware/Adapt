package art.arcane.adapt.mod.feature.menu;

import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.mod.platform.ModText;
import art.arcane.adapt.pack.manifest.PackManifest;
import art.arcane.adapt.pack.surface.SlotLook;
import art.arcane.adapt.pack.surface.TitleRun;
import art.arcane.adapt.pack.text.PackInk;
import art.arcane.adapt.platform.menu.MenuIcon;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.component.UseCooldown;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Item stacks and titles for pack windows, as Bukkit's pack items dress them: the icon's item, count, name and lore in
 * the slot's pack look (item model, custom model data, tooltip frame, hidden tooltip, cooldown group, glint). The
 * carrier drops the defaults it never uses (see {@link #unused}); a real item in a pack frame hides its attribute lines,
 * which the client writes in colours made for its dark frame.
 */
final class PackStacks {
    private static final int VANILLA_MAX_STACK = 64;
    private static final float COOLDOWN_MARKER_SECONDS = 1.0F;
    private static final Map<List<String>, ItemStack> CARRIERS = new ConcurrentHashMap<>();
    /** Defaults no pack slot uses; swing_animation is 26.1's single animation, attack and interact_animation 26.3's pair. */
    private static final List<String> UNUSED = List.of("enchantable", "enchantments", "repair_cost", "use_effects", "attribute_modifiers",
            "rarity", "break_sound", "swing_animation", "attack_animation", "interact_animation", "item_name");

    private PackStacks() {
    }

    /** The stack a slot shows. */
    static ItemStack stack(MenuIcon icon, SlotLook look) {
        ItemStack stack = dressed(icon, look);
        if (icon.name() != null) {
            stack.set(DataComponents.CUSTOM_NAME, line(icon.name(), look));
        }
        if (!icon.lore().isEmpty()) {
            List<Component> lines = new ArrayList<>(icon.lore().size());
            for (String line : icon.lore()) {
                lines.add(line(line, look));
            }
            stack.set(DataComponents.LORE, new ItemLore(lines));
        }
        return stack;
    }

    /** The stack a slot shows, without name and lore. */
    static ItemStack dressed(MenuIcon icon, SlotLook look) {
        ItemStack stack = base(icon, look);
        if (icon.amount() > VANILLA_MAX_STACK) {
            stack.set(DataComponents.MAX_STACK_SIZE, icon.amount());
        }
        Id model = look != null && look.itemModel() != null ? look.itemModel() : icon.itemModel();
        if (model != null) {
            stack.set(DataComponents.ITEM_MODEL, ModRefs.identifier(model));
        }
        if (look != null && (!look.strings().isEmpty() || !look.floats().isEmpty() || !look.colours().isEmpty())) {
            stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(look.floats(), List.of(), look.strings(), colours(look.colours())));
        } else if (icon.customModelData() != 0) {
            stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float) icon.customModelData()), List.of(), List.of(), List.of()));
        }
        if (look != null && look.tooltipStyle() != null) {
            stack.set(DataComponents.TOOLTIP_STYLE, ModRefs.identifier(Id.parse(look.tooltipStyle())));
            if (!PackManifest.CARRIER.equals(icon.type())) {
                stack.set(DataComponents.TOOLTIP_DISPLAY, display(stack).withHidden(DataComponents.ATTRIBUTE_MODIFIERS, true));
            }
        }
        if (look != null && look.hideTooltip()) {
            stack.set(DataComponents.TOOLTIP_DISPLAY, new TooltipDisplay(true, display(stack).hiddenComponents()));
        }
        if (look != null && look.cooldownGroup() != null) {
            stack.set(DataComponents.USE_COOLDOWN, new UseCooldown(COOLDOWN_MARKER_SECONDS, Optional.of(ModRefs.identifier(look.cooldownGroup()))));
        }
        if (icon.glint()) {
            stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, Boolean.TRUE);
        }
        return stack;
    }

    /**
     * The carrier's default components a pack slot never uses, by key, removed so the advanced tooltip's component count
     * stays short: none for a real item or a slot the pack does not draw.
     */
    static List<String> unused(MenuIcon icon, SlotLook look) {
        if (look == null || icon.item() != null || !PackManifest.CARRIER.equals(icon.type())) {
            return List.of();
        }
        List<String> unused = new ArrayList<>(UNUSED);
        if (icon.lore().isEmpty()) {
            unused.add("lore");
        }
        if (!look.hideTooltip()) {
            unused.add("tooltip_display");
        }
        if (icon.amount() <= 1) {
            unused.add("max_stack_size");
        }
        return unused;
    }

    /** One tooltip line with the look's shadow. */
    static MutableComponent line(String markup, SlotLook look) {
        MutableComponent text = ModText.itemText(text(markup, look));
        if (look == null || look.loreShadow() == SlotLook.VANILLA_SHADOW) {
            return text;
        }
        return text.withStyle((Style style) -> style.withShadowColor(look.loreShadow()));
    }

    /**
     * The text of one tooltip line: on a pack frame in the look's tone, in the text ink wherever it names no colour (see
     * {@link PackInk#tooltip}), else as it is.
     */
    static String text(String markup, SlotLook look) {
        return look == null || look.tooltipStyle() == null ? markup
            : PageTone.call(look.tone(), () -> PackInk.tooltip(legacy(markup)));
    }

    private static String legacy(String markup) {
        return markup == null || markup.indexOf('<') < 0 ? markup : ModText.legacy(ModText.component(markup));
    }

    /** A window title from font runs, each in its font and colour. */
    static MutableComponent title(List<TitleRun> runs) {
        MutableComponent title = Component.empty();
        for (TitleRun run : runs) {
            Style style = Style.EMPTY.withFont(new FontDescription.Resource(Identifier.parse(run.font()))).withColor(run.colour());
            title.append(Component.literal(run.text()).withStyle(style));
        }
        return title;
    }

    private static TooltipDisplay display(ItemStack stack) {
        return stack.getOrDefault(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT);
    }

    private static ItemStack base(MenuIcon icon, SlotLook look) {
        if (icon.item() != null) {
            ItemStack prepared = ModRefs.item(icon.item());
            if (prepared != null && !prepared.isEmpty()) {
                return prepared.copyWithCount(icon.amount());
            }
        }
        List<String> unused = unused(icon, look);
        if (!unused.isEmpty()) {
            return CARRIERS.computeIfAbsent(unused, PackStacks::carrier).copyWithCount(icon.amount());
        }
        Item item = BuiltInRegistries.ITEM.getValue(ModRefs.identifier(icon.type()));
        if (item == null || item == Items.AIR) {
            item = Items.BARRIER;
        }
        return new ItemStack(item, icon.amount());
    }

    /** The carrier without the components {@code unused}; components this version lacks are skipped. */
    private static ItemStack carrier(List<String> unused) {
        ItemStack carrier = new ItemStack(BuiltInRegistries.ITEM.getValue(ModRefs.identifier(PackManifest.CARRIER)));
        for (String key : unused) {
            DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.withDefaultNamespace(key));
            if (type != null) {
                carrier.remove(type);
            }
        }
        return carrier;
    }

    private static List<Integer> colours(List<Integer> rgb) {
        List<Integer> colours = new ArrayList<>(rgb.size());
        for (Integer value : rgb) {
            colours.add(value & 0xFFFFFF);
        }
        return colours;
    }
}
