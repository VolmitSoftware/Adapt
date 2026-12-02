package art.arcane.adapt.client.input;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Section {@code bindings} of {@code adapt-client.json}: per binding id, whether it follows its vanilla action and its modifier. */
public final class BindingSettings {
    public Map<String, Entry> bindings = new LinkedHashMap<>();
    /** Binding ids whose retired default key was already cleared once. */
    public Set<String> retired = new LinkedHashSet<>();

    public static final class Entry {
        public boolean follow = true;
        public String modifier = "NONE";
    }
}
