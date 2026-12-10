package art.arcane.adapt.gameplay.proof;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.client.protocol.HudGlyph;
import art.arcane.adapt.client.server.hud.AbilityGlyphs;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasis;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.engine.adaptation.PlayerCooldowns;
import art.arcane.adapt.engine.adaptation.PlayerStateRegistry;
import art.arcane.adapt.engine.mutation.engine.MutationEngine;
import art.arcane.adapt.platform.entity.PlayerRef;
import com.google.gson.JsonObject;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Reads and clears the three places Adapt keeps a player's ability cooldowns: every {@link PlayerCooldowns} gate the
 * {@link PlayerStateRegistry} tracks, the HUD's running cooldowns in {@link AbilityGlyphs} (every shown cooldown of a
 * second or more lands there, with its real length) and the mutation engine's ready-at stamps. None of them has a
 * public reader, so the fields are read reflectively.
 */
final class ProofCooldowns {
    private ProofCooldowns() {
    }

    /** The value {@link #running} gives a cooldown whose current length no server-side store holds for the player. */
    static final String UNOBSERVED = "unobserved";

    /**
     * Every cooldown still running for the player, by adaptation id (a perk as {@code <skill>/masterwork_perk}), in ticks
     * left, or {@link #UNOBSERVED}. A {@link PlayerCooldowns} gate keeps only the player's last-use time; the length is
     * passed on each check and the gate's own {@code longestMillis} is shared by every player and every caller of the
     * gate, so it is never read as a player's length. A gate mark counts with the length of the HUD cooldown that the
     * same mark recorded for the player (same start); a mark of a second or more with no such record reads
     * {@link #UNOBSERVED}, a string, so no numeric or absence check can pass on it.
     */
    static JsonObject running(UUID player) {
        JsonObject running = new JsonObject();
        for (Map.Entry<String, Reading> entry : readings(player).entrySet()) {
            Reading reading = entry.getValue();
            if (reading.ticks() == null) {
                running.addProperty(entry.getKey(), UNOBSERVED);
            } else {
                running.addProperty(entry.getKey(), reading.ticks());
            }
        }
        return running;
    }

    /** Where each {@link #running} value came from: {@code source}, {@code readyAtMs} and, from a gate, its {@code gateLongestMs}. */
    static JsonObject sources(UUID player) {
        JsonObject sources = new JsonObject();
        for (Map.Entry<String, Reading> entry : readings(player).entrySet()) {
            Reading reading = entry.getValue();
            JsonObject source = new JsonObject();
            source.addProperty("source", reading.source());
            source.addProperty("readyAtMs", reading.readyAt());
            source.addProperty("durationMs", reading.duration());
            source.addProperty("gateLongestMs", reading.gateLongest());
            sources.add(entry.getKey(), source);
        }
        return sources;
    }

    /**
     * One reading per running cooldown id. Sources: {@code gate+hud} (the gate's last mark and the HUD record of that
     * mark), {@code gate-short} (a gate never asked about a second or more, read as last use plus that bound),
     * {@code gate-unobserved}, {@code hud} (a HUD cooldown no gate marked), {@code mutation-engine} (its ready-at). An
     * unobserved reading of an id wins over every other; otherwise the longest wins.
     */
    private static Map<String, Reading> readings(UUID player) {
        long now = System.currentTimeMillis();
        Map<String, Reading> readings = new LinkedHashMap<>();
        List<Shown> shown = shown(player);
        Set<String> gated = new HashSet<>();
        for (Gate gate : gates()) {
            Long last = gate.lastUse().get(player);
            if (gate.owner() == null || last == null || now - last >= gate.longest()) {
                continue;
            }
            String id = gate.owner().getId().toString();
            gated.add(id);
            Shown mark = null;
            for (Shown candidate : shown) {
                if (candidate.id().equals(id) && candidate.startedAt() == last) {
                    mark = candidate;
                }
            }
            if (mark != null) {
                merge(readings, id, new Reading(left(mark.startedAt() + mark.duration(), now), "gate+hud",
                        mark.startedAt() + mark.duration(), mark.duration(), gate.longest()));
            } else if (gate.longest() < AbilityGlyphs.MIN_COOLDOWN_MILLIS) {
                merge(readings, id, new Reading(left(last + gate.longest(), now), "gate-short", last + gate.longest(), null, gate.longest()));
            } else {
                merge(readings, id, new Reading(null, "gate-unobserved", null, null, gate.longest()));
            }
        }
        for (Shown entry : shown) {
            if (!gated.contains(entry.id())) {
                merge(readings, entry.id(), new Reading(left(entry.startedAt() + entry.duration(), now), "hud",
                        entry.startedAt() + entry.duration(), entry.duration(), null));
            }
        }
        Map<String, Long> ready = readyAt().get(player);
        if (ready != null) {
            for (Map.Entry<String, Long> entry : ready.entrySet()) {
                merge(readings, entry.getKey(), new Reading(left(entry.getValue(), now), "mutation-engine", entry.getValue(), null, null));
            }
        }
        return readings;
    }

    private static Long left(long readyAt, long now) {
        return readyAt - now <= 0L ? 0L : ProofProbe.millisToTicks(readyAt - now);
    }

    private static void merge(Map<String, Reading> readings, String id, Reading reading) {
        if (reading.ticks() != null && reading.ticks() <= 0L) {
            return;
        }
        Reading held = readings.get(id);
        if (held == null || held.ticks() != null && (reading.ticks() == null || reading.ticks() > held.ticks())) {
            readings.put(id, reading);
        }
    }

    /** When the id last fired for the player: its gate's mark, else the start of its shown cooldown, else its ready-at stamp. */
    static JsonObject fired(UUID player, String id, long tick) {
        long now = System.currentTimeMillis();
        Long lastUse = null;
        for (Gate gate : gates()) {
            Long last = gate.owner() != null && gate.owner().getId().toString().equals(id) ? gate.lastUse().get(player) : null;
            if (last != null && (lastUse == null || last > lastUse)) {
                lastUse = last;
            }
        }
        Long shownAt = null;
        Long shownFor = null;
        for (Shown shown : shown(player)) {
            if (shown.id().equals(id)) {
                shownAt = shown.startedAt();
                shownFor = shown.duration();
            }
        }
        Map<String, Long> ready = readyAt().get(player);
        Long readyAt = ready == null ? null : ready.get(id);
        Long firedAt = lastUse != null ? lastUse : shownAt;
        // A HUD record counts toward ready-at only when it is the record of the gate's own last mark.
        boolean shownIsMark = shownAt != null && (lastUse == null || shownAt.longValue() == lastUse.longValue());
        JsonObject result = new JsonObject();
        result.addProperty("id", id);
        result.addProperty("firedAtMs", firedAt);
        result.addProperty("fired", firedAt == null ? null : tick - (now - firedAt) / 50L);
        result.addProperty("readyAtMs", readyAt != null ? readyAt : shownIsMark ? shownAt + shownFor : null);
        result.addProperty("readySource", readyAt != null ? "mutation-engine" : shownIsMark ? "hud" : lastUse != null ? "gate-unobserved" : null);
        result.addProperty("source", lastUse != null ? "gate" : shownAt != null ? "hud" : readyAt != null ? "mutation-engine" : null);
        result.addProperty("nowMs", now);
        result.addProperty("tick", tick);
        return result;
    }

    /** Opens every Adapt cooldown gate of the player and drops their shown cooldowns; returns how many were running. */
    static int clear(UUID player) {
        int cleared = 0;
        for (Gate gate : gates()) {
            if (gate.lastUse().containsKey(player)) {
                ((Cooldowns) gate.cooldowns()).clear(player);
                gate.lastUse().remove(player);
                cleared++;
            }
        }
        for (Shown shown : shown(player)) {
            if (shown.adaptation() != null) {
                AbilityGlyphs.clear(player, shown.adaptation(), HudGlyph.COOLDOWN);
            } else if (shown.skill() != null) {
                AbilityGlyphs.clearPerk(player, shown.skill(), HudGlyph.COOLDOWN);
            }
        }
        Map<UUID, Map<String, Object>> glyphs = glyphs();
        Map<String, Object> left = glyphs.remove(player);
        if (left != null) {
            cleared += left.size();
        }
        Map<String, Long> ready = readyAt().remove(player);
        if (ready != null) {
            cleared += ready.size();
        }
        return cleared + clearFrozenMoment(player);
    }

    /**
     * Frozen Moment keeps its own break between fields ({@code nextFieldAt}) outside every cooldown gate, and the
     * player's open stasis fields hold that break until they end: both go, the fields through the quit path. Stasis Field
     * bubbles fill the same per-owner cap across rows, so its bubbles go through the quit path too.
     */
    @SuppressWarnings("unchecked")
    private static int clearFrozenMoment(UUID player) {
        FrozenMoment frozen = frozenMoment();
        if (frozen == null) {
            return 0;
        }
        int cleared = ((Map<UUID, Long>) field(frozen, "nextFieldAt")).remove(player) != null ? 1 : 0;
        PlayerRef ref = AdaptApi.platform().host().player(player);
        if (ref != null) {
            frozen.stasis.quit(ref);
            Adaptation<?> field = AdaptCore.get().getAdaptServer().getSkillRegistry().getAdaptation(ChronosStasisField.ID);
            if (field instanceof ChronosStasisField) {
                ((ChronosStasis) field(field, "stasis")).quit(ref);
            }
        }
        return cleared;
    }

    private static FrozenMoment frozenMoment() {
        Adaptation<?> found = AdaptCore.get().getAdaptServer().getSkillRegistry().getAdaptation(FrozenMoment.ID);
        return found instanceof FrozenMoment frozen ? frozen : null;
    }

    private record Gate(PlayerCooldowns cooldowns, Map<UUID, Long> lastUse, Adaptation<?> owner, long longest) {
    }

    private record Reading(Long ticks, String source, Long readyAt, Long duration, Long gateLongest) {
    }

    private record Shown(String id, Adaptation<?> adaptation, Skill<?> skill, long startedAt, long duration) {
    }

    @SuppressWarnings("unchecked")
    private static List<Gate> gates() {
        Iterable<WeakReference<PlayerCooldowns>> tracked = (Iterable<WeakReference<PlayerCooldowns>>) staticField(PlayerStateRegistry.class, "COOLDOWNS");
        List<Gate> gates = new ArrayList<>();
        for (WeakReference<PlayerCooldowns> reference : tracked) {
            PlayerCooldowns cooldowns = reference.get();
            if (cooldowns != null) {
                gates.add(new Gate(cooldowns, (Map<UUID, Long>) field(cooldowns, "lastUse"), (Adaptation<?>) field(cooldowns, "owner"),
                        ((AtomicLong) field(cooldowns, "longestMillis")).get()));
            }
        }
        return gates;
    }

    @SuppressWarnings("unchecked")
    private static Map<UUID, Map<String, Object>> glyphs() {
        return (Map<UUID, Map<String, Object>>) staticField(AbilityGlyphs.class, "RUNNING");
    }

    private static List<Shown> shown(UUID player) {
        Map<String, Object> running = glyphs().get(player);
        List<Shown> shown = new ArrayList<>();
        if (running == null) {
            return shown;
        }
        for (Object entry : running.values()) {
            Adaptation<?> adaptation = (Adaptation<?>) component(entry, "adaptation");
            Skill<?> skill = (Skill<?>) component(entry, "skill");
            String id = adaptation != null ? adaptation.getId().toString()
                    : skill != null ? skill.getId().toString() + "/masterwork_perk" : null;
            if (id != null) {
                shown.add(new Shown(id, adaptation, skill, (Long) component(entry, "startedAtMillis"), (Long) component(entry, "durationMillis")));
            }
        }
        return shown;
    }

    @SuppressWarnings("unchecked")
    private static Map<UUID, Map<String, Long>> readyAt() {
        MutationEngine engine = MutationEngine.current();
        return engine == null ? new java.util.HashMap<>() : (Map<UUID, Map<String, Long>>) field(engine, "readyAt");
    }

    private static Object staticField(Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(null);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(owner.getSimpleName() + "." + name + " is not readable", failure);
        }
    }

    private static Object field(Object owner, String name) {
        try {
            Field field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(owner.getClass().getSimpleName() + "." + name + " is not readable", failure);
        }
    }

    private static Object component(Object record, String name) {
        try {
            Method accessor = record.getClass().getDeclaredMethod(name);
            accessor.setAccessible(true);
            return accessor.invoke(record);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("AbilityGlyphs.Running." + name + " is not readable", failure);
        }
    }
}
