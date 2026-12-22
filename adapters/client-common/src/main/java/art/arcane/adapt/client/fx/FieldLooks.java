package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.mod.fidelity.field.FieldState;
import art.arcane.adapt.platform.value.Id;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Which cue draws a field: the {@code look} the field names, else its style's look from
 * {@code assets/adapt/adapt_fx/fields.json}, else {@link #EDGE}. A field with {@code alpha} 0 and no look is drawn by its
 * ability and gets none. The cue follows the field's host when it has one, else the field.
 */
public final class FieldLooks {
    /** The faint edge ring a field with no look of its own or of its style shows. */
    public static final Id EDGE = Id.adapt("field/edge");
    /** The shared held-area volume a field can name as its look: shell, floor and drift from its own arguments. */
    public static final Id VOLUME = Id.adapt("field/volume");
    /** Style to look, one entry per field style. */
    public static final Id TABLE = Id.adapt("adapt_fx/fields.json");
    private static volatile Map<Id, Id> styles;

    private FieldLooks() {
    }

    /** The look of a field of {@code style} with {@code args}, or null when it draws none. */
    public static Id look(Id style, FxArgs args, Map<Id, Id> table) {
        Id named = args.id("look", null);
        if (named != null) {
            return named;
        }
        if (args.number("alpha", 1.0D) <= 0.0D) {
            return null;
        }
        Id styled = table.get(style);
        return styled == null ? EDGE : styled;
    }

    static Id look(Id style, FieldState state) {
        return look(style, state.args(), table());
    }

    /** The field's own arguments plus its {@code radius}, {@code height} and {@code shape}. */
    public static FxArgs args(FieldState state) {
        return FxArgs.builder(state.args()).number("radius", state.radius()).number("height", state.height())
                .text("shape", state.shape().name()).build();
    }

    /** The skill whose palette tints a look: the first part of its path, or null for a shared look. */
    public static Id skill(Id look) {
        int slash = look.path().indexOf('/');
        return slash <= 0 || look.path().startsWith("field/") ? null : Id.of(look.namespace(), look.path().substring(0, slash));
    }

    /** Style to look from the table's JSON object; unreadable entries are left out. */
    public static Map<Id, Id> parse(String json) {
        if (json == null) {
            return Collections.emptyMap();
        }
        Map<Id, Id> parsed = new HashMap<>();
        try {
            JsonObject object = JsonParser.parseString(json).getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                Id style = Id.tryParse(entry.getKey());
                Id look = Id.tryParse(entry.getValue().getAsString());
                if (style != null && look != null) {
                    parsed.put(style, look);
                }
            }
        } catch (RuntimeException malformed) {
            return Collections.emptyMap();
        }
        return Collections.unmodifiableMap(parsed);
    }

    static void reload() {
        styles = null;
    }

    private static Map<Id, Id> table() {
        Map<Id, Id> loaded = styles;
        if (loaded == null) {
            loaded = parse(ClientFx.asset(TABLE));
            styles = loaded;
        }
        return loaded;
    }
}
