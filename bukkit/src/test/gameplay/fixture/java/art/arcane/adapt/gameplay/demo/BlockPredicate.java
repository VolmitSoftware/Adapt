package art.arcane.adapt.gameplay.demo;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A vanilla block predicate: {@code stone}, {@code #minecraft:logs} or {@code oak_log[axis=y]}, states optional. */
public record BlockPredicate(String id, boolean tag, Map<String, String> states) {
    private static final Pattern FORM = Pattern.compile("(#?)([a-z0-9_.-]+:)?([a-z0-9_./-]+)(?:\\[([^\\]]*)])?");
    private static final Pattern STATE = Pattern.compile("([a-z0-9_]+)=([a-z0-9_]+)");
    private static final String DEFAULT_NAMESPACE = "minecraft:";

    public static BlockPredicate parse(String text) {
        Matcher form = FORM.matcher(text);
        if (!form.matches()) {
            throw new IllegalArgumentException("Not a block predicate: '" + text + "'");
        }
        String namespace = form.group(2) == null ? DEFAULT_NAMESPACE : form.group(2);
        return new BlockPredicate(namespace + form.group(3), !form.group(1).isEmpty(), states(form.group(4), text));
    }

    /** Whether every state this predicate names has its value in a block data string such as {@code minecraft:oak_log[axis=y]}. */
    public boolean statesMatch(String blockData) {
        if (states.isEmpty()) {
            return true;
        }
        int open = blockData.indexOf('[');
        if (open < 0 || !blockData.endsWith("]")) {
            return false;
        }
        Map<String, String> held = states(blockData.substring(open + 1, blockData.length() - 1), blockData);
        for (Map.Entry<String, String> wanted : states.entrySet()) {
            if (!wanted.getValue().equals(held.get(wanted.getKey()))) {
                return false;
            }
        }
        return true;
    }

    private static Map<String, String> states(String list, String source) {
        if (list == null || list.isBlank()) {
            return Map.of();
        }
        Map<String, String> states = new LinkedHashMap<>();
        for (String part : list.split(",")) {
            Matcher state = STATE.matcher(part.trim());
            if (!state.matches()) {
                throw new IllegalArgumentException("Not a block state '" + part + "' in '" + source + "'");
            }
            states.put(state.group(1), state.group(2));
        }
        return Collections.unmodifiableMap(states);
    }
}
