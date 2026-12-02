package art.arcane.adapt.client.input;

import art.arcane.adapt.client.screen.KeyBook;
import art.arcane.adapt.client.ui.MinecraftUiKeys;
import art.arcane.adapt.client.ui.UiMouseButton;
import art.arcane.adapt.platform.value.Id;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.locale.Language;

import java.util.ArrayList;
import java.util.List;

/** The book's key page over {@link BindingKeys}: the rows as the mappings hold them, written back through the mappings. */
final class BindingBook implements KeyBook {
    @Override
    public List<Entry> entries() {
        return entries(BindingKeys.rows());
    }

    @Override
    public List<Entry> entries(String owner) {
        Id page = Id.tryParse(owner);
        return page == null ? List.of() : entries(BindingKeys.rows(page));
    }

    private static List<Entry> entries(List<BindingKeys.Row> rows) {
        List<Entry> entries = new ArrayList<>(rows.size());
        for (BindingKeys.Row row : rows) {
            Id category = row.binding().category();
            entries.add(new Entry(row.binding().id().toString(), category(category), Language.getInstance().getOrDefault(row.binding().nameKey()),
                    row.mapping().getTranslatedKeyMessage().getString(), row.standard(), row.conflict()));
        }
        return entries;
    }

    @Override
    public boolean bindPressed(String id) {
        return BindingKeys.bindPressed(Id.parse(id), MinecraftUiKeys.last());
    }

    @Override
    public boolean bindReleased(String id) {
        return BindingKeys.bindReleased(Id.parse(id), MinecraftUiKeys.last());
    }

    @Override
    public boolean bindMouse(String id, UiMouseButton button) {
        return switch (button) {
            case LEFT -> BindingKeys.bindMouse(Id.parse(id), InputConstants.MOUSE_BUTTON_LEFT);
            case RIGHT -> BindingKeys.bindMouse(Id.parse(id), InputConstants.MOUSE_BUTTON_RIGHT);
            case MIDDLE -> BindingKeys.bindMouse(Id.parse(id), InputConstants.MOUSE_BUTTON_MIDDLE);
            case OTHER -> false;
        };
    }

    @Override
    public void reset(String id) {
        BindingKeys.reset(Id.parse(id));
    }

    /** The category's name in Controls, whichever of the two key forms this version's language uses. */
    private static String category(Id category) {
        String modern = "key.category." + category.namespace() + "." + category.path();
        String legacy = "key.categories." + category.namespace() + "." + category.path();
        Language language = Language.getInstance();
        return language.has(modern) ? language.getOrDefault(modern) : language.getOrDefault(legacy);
    }
}
