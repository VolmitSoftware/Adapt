package art.arcane.adapt.client.marks;

import art.arcane.adapt.mod.platform.ModText;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.flattener.ComponentFlattener;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.util.function.UnaryOperator;

/** Mark text as the HUD draws it: Adapt markup with translation tags looked up in the client's language. */
final class MarkText {
    private MarkText() {
    }

    /** {@code markup} as section-coloured text, each translation tag replaced by {@code translate} of its key. */
    static String local(String markup, UnaryOperator<String> translate) {
        if (markup == null || markup.isEmpty()) {
            return markup;
        }
        ComponentFlattener flattener = ComponentFlattener.basic().toBuilder()
                .mapper(TranslatableComponent.class, (TranslatableComponent translatable) -> translate.apply(translatable.key()))
                .build();
        return LegacyComponentSerializer.builder().character('§').flattener(flattener).build()
                .serialize(ModText.adventure(markup));
    }
}
