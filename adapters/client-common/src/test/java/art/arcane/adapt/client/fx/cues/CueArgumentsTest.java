package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueRenderer;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every argument a server cue call sends is read by the cue's client drawing: its key appears in the drawing or in a
 * client method the drawing calls. A key may go unread only while {@code cue-arguments.tsv} lists it for a spec row
 * still to land.
 */
class CueArgumentsTest {
    /** Fewer resolved calls than this means the source scan broke, not that every cue is fine. */
    private static final int LEAST_CALLS = 300;
    private static final List<String[]> LISTED = CueSources.table("/fx/cue-arguments.tsv");
    private static List<CueSources.Call> calls;
    /** Each unread "cue key" with the first server call that sends it. */
    private static Map<String, String> unread;
    private static Set<String> sent;

    @BeforeAll
    static void scan() {
        SkillCues.registerAll();
        Map<Id, CueRenderer> coded = CueRuntime.coded();
        CueSources sources = CueSources.read();
        calls = sources.calls();
        Map<String, List<CueSources.Registration>> byName = new HashMap<>();
        for (CueSources.Registration registration : sources.registrations()) {
            byName.computeIfAbsent(registration.name(), (String ignored) -> new ArrayList<>()).add(registration);
        }
        Map<Id, Set<String>> read = new HashMap<>();
        unread = new TreeMap<>();
        sent = new HashSet<>();
        for (CueSources.Call call : calls) {
            if (!(coded.get(call.cue()) instanceof CueSet.Coded cue) || call.keys().isEmpty()) {
                continue;
            }
            Set<String> literals = read.computeIfAbsent(call.cue(), (Id id) -> literals(sources, byName, id));
            if (literals == null) {
                continue;
            }
            for (String key : call.keys().keySet()) {
                String pair = call.cue() + "\t" + key;
                sent.add(pair);
                boolean runtimeReads = cue.timed() && key.equals("ticks");
                if (!runtimeReads && !literals.contains(key)) {
                    unread.putIfAbsent(pair, call.site());
                }
            }
        }
    }

    /** The literals the cue's drawing reaches, or null when its registration cannot be found by name. */
    private static Set<String> literals(CueSources sources, Map<String, List<CueSources.Registration>> byName, Id cue) {
        int slash = cue.path().indexOf('/');
        if (slash < 0) {
            return null;
        }
        String skill = cue.path().substring(0, slash);
        List<CueSources.Registration> named = byName.getOrDefault(cue.path().substring(slash + 1), List.of());
        List<CueSources.Registration> matching = new ArrayList<>();
        for (CueSources.Registration registration : named) {
            if (skill.equals(registration.skill())) {
                matching.add(registration);
            }
        }
        if (matching.isEmpty()) {
            for (CueSources.Registration registration : named) {
                if (registration.skill() == null) {
                    matching.add(registration);
                }
            }
        }
        if (matching.isEmpty()) {
            return null;
        }
        Set<String> literals = new HashSet<>();
        for (CueSources.Registration registration : matching) {
            literals.addAll(sources.literals(registration));
        }
        return literals;
    }

    @Test
    void theScanReadsTheServerCueCalls() {
        assertTrue(calls.size() >= LEAST_CALLS, "only " + calls.size() + " server cue calls resolved");
    }

    @Test
    void everySentArgumentIsReadUnlessListed() {
        Set<String> listed = listed();
        List<String> missing = new ArrayList<>();
        unread.forEach((String pair, String site) -> {
            if (!listed.contains(pair)) {
                missing.add(pair + "\t" + site);
            }
        });

        assertTrue(missing.isEmpty(), missing.size() + " sent arguments are never read by their cue; read each in the "
                + "drawing or stop sending it:\n" + String.join("\n", missing));
    }

    @Test
    void aListedArgumentThatIsNowReadLeavesTheList() {
        List<String> stale = new ArrayList<>();
        for (String pair : listed()) {
            if (!unread.containsKey(pair)) {
                stale.add(pair + (sent.contains(pair) ? "\tnow read" : "\tno longer sent"));
            }
        }

        assertTrue(stale.isEmpty(), stale.size() + " listed arguments are read or gone; remove them from "
                + "cue-arguments.tsv:\n" + String.join("\n", stale));
    }

    private static Set<String> listed() {
        Set<String> pairs = new HashSet<>();
        for (String[] row : LISTED) {
            if (row[0].equals("unread") && row.length > 2) {
                pairs.add(row[1] + "\t" + row[2]);
            }
        }
        return pairs;
    }
}
