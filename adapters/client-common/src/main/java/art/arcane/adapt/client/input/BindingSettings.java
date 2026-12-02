package art.arcane.adapt.client.input;

import java.util.LinkedHashMap;
import java.util.Map;

/** Section {@code bindings} of {@code adapt-client.json}: per binding id, whether it follows its vanilla action and its modifier. */
public final class BindingSettings {
    public Map<String, Entry> bindings = new LinkedHashMap<>();

    public static final class Entry {
        public boolean follow = true;
        public String modifier = "NONE";
    }
}
