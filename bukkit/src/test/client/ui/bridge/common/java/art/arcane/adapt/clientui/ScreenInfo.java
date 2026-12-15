package art.arcane.adapt.clientui;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

import art.arcane.adapt.clientui.mixin.ContainerScreenAccessor;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

final class ScreenInfo {
    private static final List<Map.Entry<Class<?>, String>> KINDS = List.of(
            Map.entry(InventoryScreen.class, "InventoryScreen"),
            Map.entry(CreativeModeInventoryScreen.class, "CreativeModeInventoryScreen"),
            Map.entry(ContainerScreen.class, "ContainerScreen"),
            Map.entry(CraftingScreen.class, "CraftingScreen"),
            Map.entry(AbstractContainerScreen.class, "AbstractContainerScreen"),
            Map.entry(ChatScreen.class, "ChatScreen"),
            Map.entry(PauseScreen.class, "PauseScreen"),
            Map.entry(TitleScreen.class, "TitleScreen"),
            Map.entry(DeathScreen.class, "DeathScreen"));

    private ScreenInfo() {
    }

    static JsonElement describe(Screen screen) {
        if (screen == null) {
            return JsonNull.INSTANCE;
        }
        JsonObject result = new JsonObject();
        result.addProperty("class", screen.getClass().getName());
        JsonArray kinds = new JsonArray();
        for (Map.Entry<Class<?>, String> kind : KINDS) {
            if (kind.getKey().isInstance(screen)) {
                kinds.add(kind.getValue());
            }
        }
        result.add("kinds", kinds);
        result.addProperty("title", screen.getTitle().getString());
        result.add("titleRuns", TextRuns.describe(screen.getTitle()));
        result.addProperty("width", screen.width);
        result.addProperty("height", screen.height);
        JsonArray widgets = new JsonArray();
        for (GuiEventListener child : screen.children()) {
            JsonObject widget = new JsonObject();
            widget.addProperty("class", child.getClass().getName());
            if (child instanceof AbstractWidget component) {
                widget.addProperty("x", component.getX());
                widget.addProperty("y", component.getY());
                widget.addProperty("width", component.getWidth());
                widget.addProperty("height", component.getHeight());
                widget.addProperty("message", component.getMessage().getString());
                widget.addProperty("visible", WidgetState.visible(component));
                widget.addProperty("active", component.active);
            }
            widgets.add(widget);
        }
        result.add("widgets", widgets);
        describeSkin(screen, result);
        if (screen instanceof AbstractContainerScreen<?> container) {
            ContainerScreenAccessor accessor = (ContainerScreenAccessor) container;
            result.addProperty("left", accessor.adaptUiLeftPos());
            result.addProperty("top", accessor.adaptUiTopPos());
            Slot hovered = WidgetState.hoveredSlot(accessor);
            result.addProperty("hoveredSlot", hovered == null ? null : hovered.index);
            result.addProperty("containerId", container.getMenu().containerId);
            JsonArray slots = new JsonArray();
            for (Slot slot : container.getMenu().slots) {
                JsonObject entry = new JsonObject();
                entry.addProperty("index", slot.index);
                entry.addProperty("x", accessor.adaptUiLeftPos() + slot.x + 8);
                entry.addProperty("y", accessor.adaptUiTopPos() + slot.y + 8);
                ItemStack stack = slot.getItem();
                if (!stack.isEmpty()) {
                    entry.addProperty("item", String.valueOf(BuiltInRegistries.ITEM.getKey(stack.getItem())));
                    entry.addProperty("count", stack.getCount());
                    entry.addProperty("name", stack.getHoverName().getString());
                    entry.addProperty("glint", stack.hasFoil());
                    SlotLooks.describe(stack, entry);
                }
                slots.add(entry);
            }
            result.add("slots", slots);
            describeHeader(container, result);
        }
        return result;
    }

    /** Captures the native container painter's current text and hidden slots. Adapt is optional in bridge sessions. */
    private static void describeSkin(Screen screen, JsonObject result) {
        if (!screen.getClass().getName().equals("art.arcane.adapt.client.skin.SkinScreen")) {
            return;
        }
        try {
            Field field = screen.getClass().getDeclaredField("painter");
            field.setAccessible(true);
            Object painter = field.get(screen);
            Object steps = painter.getClass().getMethod("steps").invoke(painter);
            JsonArray texts = new JsonArray();
            for (Object text : (List<?>) steps.getClass().getMethod("texts").invoke(steps)) {
                texts.add((String) text.getClass().getMethod("text").invoke(text));
            }
            JsonArray hidden = new JsonArray();
            for (Object slot : (List<?>) steps.getClass().getMethod("hidden").invoke(steps)) {
                hidden.add((Integer) slot);
            }
            Object view = painter.getClass().getMethod("view").invoke(painter);
            Object layout = view.getClass().getMethod("skin").invoke(view);
            JsonObject skin = new JsonObject();
            skin.addProperty("id", (String) layout.getClass().getMethod("id").invoke(layout));
            skin.addProperty("kit", (String) layout.getClass().getMethod("kit").invoke(layout));
            skin.add("texts", texts);
            skin.add("hidden", hidden);
            result.add("skin", skin);
        } catch (ReflectiveOperationException failure) {
            result.addProperty("skinProbeError", failure.toString());
        }
    }

    /** Reads the current native station header after the renderer has drawn the container. */
    private static void describeHeader(AbstractContainerScreen<?> screen, JsonObject result) {
        if (screen.getClass().getName().equals("art.arcane.adapt.client.skin.SkinScreen")) {
            return;
        }
        Class<?> header;
        try {
            header = Class.forName("art.arcane.adapt.client.screenfx.MenuHeaderClient");
        } catch (ClassNotFoundException absent) {
            return;
        }
        try {
            Field lastFrame = header.getDeclaredField("lastScreenFrame");
            lastFrame.setAccessible(true);
            if (System.currentTimeMillis() - lastFrame.getLong(null) > 250L) {
                return;
            }
            Class<?> widgets = Class.forName("art.arcane.adapt.api.viewer.HudWidgets");
            Class<?> frames = Class.forName("art.arcane.adapt.client.screenfx.HudWidgetClient");
            Object id = widgets.getField("MENU_HEADER").get(null);
            Object args = frames.getMethod("newest", id.getClass()).invoke(null, id);
            if (args == null) {
                return;
            }
            Object icon = args.getClass().getMethod("id", String.class, id.getClass()).invoke(args, "icon", null);
            Object kit = args.getClass().getMethod("text", String.class, String.class).invoke(args, "kit", "");
            Object distance = args.getClass().getMethod("number", String.class, double.class).invoke(args, "value", 0D);
            JsonObject shown = new JsonObject();
            shown.addProperty("icon", icon == null ? "" : icon.toString());
            shown.addProperty("kit", (String) kit);
            shown.addProperty("distance", (Number) distance);
            if (screen.getMenu() instanceof BrewingStandMenu stand) {
                shown.addProperty("brewTicks", stand.getBrewingTicks());
                shown.addProperty("fuel", stand.getFuel());
            }
            result.add("adaptHeader", shown);
        } catch (ReflectiveOperationException failure) {
            result.addProperty("headerProbeError", failure.toString());
        }
    }

    static boolean matches(JsonElement screen, String expectedClass, String expectedTitle, boolean none) {
        if (none) {
            return screen == null || screen.isJsonNull();
        }
        if (screen == null || !screen.isJsonObject()) {
            return false;
        }
        JsonObject object = screen.getAsJsonObject();
        String type = object.get("class").getAsString();
        boolean classMatches = expectedClass == null || type.equals(expectedClass) || type.endsWith("." + expectedClass)
                || hasKind(object, expectedClass);
        boolean titleMatches = expectedTitle == null || object.get("title").getAsString().contains(expectedTitle);
        return classMatches && titleMatches;
    }

    private static boolean hasKind(JsonObject screen, String kind) {
        JsonElement kinds = screen.get("kinds");
        if (kinds == null || !kinds.isJsonArray()) {
            return false;
        }
        for (JsonElement entry : kinds.getAsJsonArray()) {
            if (entry.getAsString().equals(kind)) {
                return true;
            }
        }
        return false;
    }
}
