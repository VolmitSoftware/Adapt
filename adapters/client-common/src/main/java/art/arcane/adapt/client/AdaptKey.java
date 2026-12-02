package art.arcane.adapt.client;

import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.KeyDefault;
import art.arcane.adapt.platform.value.Id;

/**
 * The client's own keys, listed under the "Adapt" category in Controls and in the book's key page. Open skills
 * defaults to Shift + /; the others start unbound. They are bindings like any other and never reach the server.
 */
public enum AdaptKey {
    OPEN_SKILLS("open_skills", KeyDefault.shift("key.keyboard.slash")),
    OPEN_HUD_EDITOR("open_hud_editor", KeyDefault.of("key.keyboard.unknown")),
    TOGGLE_HUD("toggle_hud", KeyDefault.of("key.keyboard.unknown"));

    private final Binding binding;

    AdaptKey(String name, KeyDefault key) {
        this.binding = Binding.builder(Id.adapt(name), key).category(Id.adapt("main")).nameKey("key.adapt." + name).build();
    }

    public Binding binding() {
        return binding;
    }

    public Id id() {
        return binding.id();
    }
}
