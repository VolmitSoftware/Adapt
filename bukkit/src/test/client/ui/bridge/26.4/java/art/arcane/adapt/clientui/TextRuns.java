package art.arcane.adapt.clientui;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;

final class TextRuns {
    private TextRuns() {
    }

    static JsonArray describe(Component component) {
        JsonArray runs = new JsonArray();
        component.visit((Style style, String text) -> {
            JsonObject run = new JsonObject();
            run.addProperty("text", text);
            FontDescription font = style.getFont();
            run.addProperty("font", font instanceof FontDescription.Resource resource ? resource.id().toString() : String.valueOf(font));
            run.addProperty("color", style.getColor() == null ? null : style.getColor().serialize());
            runs.add(run);
            return Optional.empty();
        }, null, Style.EMPTY);
        return runs;
    }
}
