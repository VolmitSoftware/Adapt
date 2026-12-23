package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.Adapt;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.engine.adaptation.AdaptationLearningTransaction;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.engine.mutation.engine.MutationEngine;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.gameplay.GameplayFixture;
import art.arcane.adapt.gameplay.PaperFallback;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scoreboard.Scoreboard;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Console probes for the footage runner's assertions: the gameplay snapshot (written to a file, since it is larger than
 * one RCON packet), the cooldown stamp of a mutated adaptation, and a direct mutation grant.
 */
public final class DemoProbes {
    private static final String READY_AT = "readyAt";
    private static final String COOLDOWNS = "cooldownMillisByLevel";
    private static final String SINGLE_COOLDOWN = "CooldownMillis";
    private static final String DEMO_STORAGE = "adapt:demo";
    private static final String SNAPSHOTS = "demo-probes";
    private final AttemptLedger attempts = new AttemptLedger();

    /**
     * The value every config field had before trace, luck or config first changed it, by config object and field name.
     * Those changes outlive the stage, so the proof runner and proof reset put them back through {@link #restoreAll()}.
     */
    private static final Map<Object, Map<String, Object>> ORIGINALS = new IdentityHashMap<>();

    private final JavaPlugin plugin;

    public DemoProbes(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Writes the studio player's gameplay snapshot to {@code demo-probes/<label>.json} and replies with its path. */
    public String snapshot(Player player, String label) {
        if (!label.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new IllegalArgumentException("Snapshot label must be 1-64 letters, digits, dashes or underscores");
        }
        GameplayFixture fixture = Objects.requireNonNull(GameplayFixture.get(), "Gameplay fixture is not running");
        JsonObject snapshot = fixture.studioSnapshot(player.getName());
        snapshot.add("carried", itemCounts(player.getInventory().getContents()));
        snapshot.add("enderChest", itemCounts(player.getEnderChest().getContents()));
        Path folder = plugin.getDataFolder().toPath().resolve(SNAPSHOTS);
        Path target = folder.resolve(label + ".json");
        Path partial = folder.resolve(label + ".json.part");
        try {
            Files.createDirectories(folder);
            Files.writeString(partial, snapshot.toString(), StandardCharsets.UTF_8);
            Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return "ADAPT_QA DEMO SNAPSHOT " + target.toAbsolutePath();
    }

    /** Count every stack once, including the off hand. Do not clear, move or restack the player's items. */
    private static JsonObject itemCounts(ItemStack[] stacks) {
        Map<String, Integer> totals = new LinkedHashMap<>();
        for (ItemStack stack : stacks) {
            if (stack != null && !stack.getType().isAir() && stack.getAmount() > 0) {
                totals.merge(stack.getType().getKey().toString(), stack.getAmount(), Integer::sum);
            }
        }
        JsonObject counts = new JsonObject();
        totals.forEach(counts::addProperty);
        return counts;
    }

    /** The time the mutated adaptation is next ready for the player, in epoch milliseconds; 0 when it never fired. */
    public String fired(Player player, String adaptation) {
        Map<String, Long> stamps = readyAt().get(player.getUniqueId());
        long stamp = stamps == null ? 0L : stamps.getOrDefault(adaptation, 0L);
        return "ADAPT_QA DEMO FIRED " + adaptation + " " + stamp;
    }

    /** How often the mutated adaptation fired for the player since reset-probes, and the server tick of the last fire. */
    public String firedCount(Player player, String adaptation) {
        Map<String, Long> held = readyAt().get(player.getUniqueId());
        FireLedger.Fires fires = held instanceof FireLedger ledger ? ledger.fires(adaptation) : FireLedger.Fires.NONE;
        return ProbeFormat.firedCount(adaptation, fires.count(), fires.lastTick());
    }

    /** How the ability's tries ended since reset-probes: refused by the engine, run without effect, or landed. */
    public String attempts(Player player, String adaptation) {
        return attempts.line(player.getUniqueId(), adaptation);
    }

    /**
     * Clears everything a take's assertions read that an earlier take could have left: the fire counts, the
     * {@code adapt:demo} command storage, every score on the main scoreboard, the player's scoreboard tags, the table
     * offers and barter and bite switches in {@link DemoHooks}, and the snapshot files. The studio calls it once per take,
     * before the grants and the entry's pre commands.
     */
    public String resetProbes(Player player, DemoHooks hooks) {
        int fires = FireLedger.install(readyAt(), player.getUniqueId(), PaperFallback::currentTick).resetFires();
        attempts.install(Engine.bridge());
        attempts.reset(player.getUniqueId());
        clearDemoStorage();
        Scoreboard scoreboard = Bukkit.getScoreboardManager().getMainScoreboard();
        Set<String> entries = Set.copyOf(scoreboard.getEntries());
        for (String entry : entries) {
            scoreboard.resetScores(entry);
        }
        Set<String> tags = Set.copyOf(player.getScoreboardTags());
        for (String tag : tags) {
            player.removeScoreboardTag(tag);
        }
        hooks.reset(player);
        deleteSnapshots();
        return ProbeFormat.resetProbes(player.getName(), fires, entries.size(), tags.size());
    }

    /**
     * Clears every mutation cooldown of the player, which `adapt unmutate all` keeps, and every death-save deadline, which
     * the player's saved data keeps across takes, so each take starts ready. The fire counts stay.
     */
    public String cooldownReset(Player player) {
        Map<String, Long> held = readyAt().get(player.getUniqueId());
        if (held instanceof FireLedger) {
            held.clear();
        } else {
            readyAt().remove(player.getUniqueId());
        }
        PersistentDataContainer data = player.getPersistentDataContainer();
        for (NamespacedKey key : List.copyOf(data.getKeys())) {
            if (key.getKey().startsWith("death_save_")) {
                data.remove(key);
            }
        }
        return "ADAPT_QA DEMO COOLDOWN_RESET " + player.getName();
    }

    /**
     * Gives a pair ability without a cooldown a 1 ms one, so the engine stamps every landed run and the `fired` probe
     * sees abilities that would otherwise leave no trace. Abilities with a cooldown keep theirs.
     */
    public String trace(Player player, String id) {
        return traceCooldown(heldAbility(player, id));
    }

    static String traceCooldown(MutationAdaptation ability) {
        String id = ability.getId().toString();
        boolean recordsEveryLevel = true;
        for (int level = 1; level <= ability.getMaxLevel(); level++) {
            if (ability.getCooldownMillis(level) <= 0L) {
                recordsEveryLevel = false;
                break;
            }
        }
        if (recordsEveryLevel) {
            return "ADAPT_QA DEMO TRACE " + id + " using existing cooldown";
        }
        Object config = config(ability);
        for (Field field : configFields(config)) {
            if (field.getName().equals(COOLDOWNS) && field.getType() == long[].class) {
                long[] cooldowns = (long[]) read(field, config);
                String old = remember(field, config);
                for (int index = 0; index < cooldowns.length; index++) {
                    cooldowns[index] = Math.max(1L, cooldowns[index]);
                }
                return "ADAPT_QA DEMO TRACE " + id + " was " + old;
            }
        }
        // abilities such as Kelp Garden keep one cooldown for every level in a single <name>CooldownMillis field
        List<String> single = new ArrayList<>();
        for (Field field : configFields(config)) {
            if (field.getType() == long.class
                    && (field.getName().equals("cooldownMillis") || field.getName().endsWith(SINGLE_COOLDOWN))) {
                single.add(field.getName() + " was " + remember(field, config));
                write(field, config, Math.max(1L, (long) read(field, config)));
            }
        }
        if (!single.isEmpty()) {
            return "ADAPT_QA DEMO TRACE " + id + " " + String.join(", ", single);
        }
        throw new IllegalStateException("Ability config has no " + COOLDOWNS + ", cooldownMillis or *" + SINGLE_COOLDOWN + " field");
    }

    /**
     * Makes every chance roll of an adaptation succeed: chance and roll fields (arrays and single values, shares and
     * caps included) go to 1, one-in fields to 1. Works on the player's pair abilities and on any adaptation or upgrade
     * the player can hold, so a parent's roll can be forced too. Only a scenario that asks for it gets it; replies with
     * the fields it changed.
     */
    public String luck(Player player, String id) {
        Object config = luckConfig(player, id);
        List<String> changed = new ArrayList<>();
        for (Field field : configFields(config)) {
            String name = field.getName().toLowerCase(Locale.ROOT);
            boolean chance = (name.contains("chance") || name.contains("roll") || name.contains("share")) && !name.contains("scale");
            boolean oneIn = name.contains("onein");
            Class<?> type = field.getType();
            if (chance && type == double[].class) {
                changed.add(field.getName() + " was " + remember(field, config));
                Arrays.fill((double[]) read(field, config), 1D);
            } else if (chance && type == double.class) {
                changed.add(field.getName() + " was " + remember(field, config));
                write(field, config, 1D);
            } else if (oneIn && type == int[].class) {
                changed.add(field.getName() + " was " + remember(field, config));
                Arrays.fill((int[]) read(field, config), 1);
            } else if (oneIn && type == int.class) {
                changed.add(field.getName() + " was " + remember(field, config));
                write(field, config, 1);
            }
        }
        if (changed.isEmpty()) {
            throw new IllegalStateException("Adaptation " + id + " has no chance fields");
        }
        return "ADAPT_QA DEMO LUCK " + id + " " + String.join(",", changed);
    }

    /**
     * Sets one numeric config field of a held ability or adaptation for the rest of the stage: a scalar takes the first
     * value, an array takes one value per level (the last value repeats). Used to time-lapse abilities that act over
     * minutes or hours, so a take shows what the ability does.
     */
    public String config(Player player, String id, String fieldName, String values) {
        Object config = luckConfig(player, id);
        Field field = configFields(config).stream()
                .filter((Field candidate) -> candidate.getName().equals(fieldName))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No config field " + fieldName + " on " + id));
        String[] parts = values.split(",");
        Class<?> type = field.getType();
        String old = remember(field, config);
        if (type == long[].class) {
            long[] array = (long[]) read(field, config);
            for (int index = 0; index < array.length; index++) {
                array[index] = Long.parseLong(parts[Math.min(index, parts.length - 1)]);
            }
        } else if (type == double[].class) {
            double[] array = (double[]) read(field, config);
            for (int index = 0; index < array.length; index++) {
                array[index] = Double.parseDouble(parts[Math.min(index, parts.length - 1)]);
            }
        } else if (type == int[].class) {
            int[] array = (int[]) read(field, config);
            for (int index = 0; index < array.length; index++) {
                array[index] = Integer.parseInt(parts[Math.min(index, parts.length - 1)]);
            }
        } else if (type == long.class) {
            write(field, config, Long.parseLong(parts[0]));
        } else if (type == double.class) {
            write(field, config, Double.parseDouble(parts[0]));
        } else if (type == int.class) {
            write(field, config, Integer.parseInt(parts[0]));
        } else {
            throw new IllegalArgumentException("Config field " + fieldName + " is not numeric");
        }
        return "ADAPT_QA DEMO CONFIG " + fieldName + " " + values + " was " + old;
    }

    /** Puts back every config field trace, luck or config changed; replies with how many fields it restored. */
    public String restore() {
        return "ADAPT_QA DEMO RESTORE " + restoreAll();
    }

    /** Puts back every config field trace, luck or config changed and forgets them; returns how many it restored. */
    public static synchronized int restoreAll() {
        int restored = 0;
        for (Map.Entry<Object, Map<String, Object>> entry : ORIGINALS.entrySet()) {
            Object config = entry.getKey();
            for (Field field : configFields(config)) {
                if (entry.getValue().containsKey(field.getName())) {
                    write(field, config, copy(entry.getValue().get(field.getName())));
                    restored++;
                }
            }
        }
        ORIGINALS.clear();
        return restored;
    }

    /** Saves the field's value the first time it changes and returns its current value as text. */
    private static synchronized String remember(Field field, Object config) {
        Object value = read(field, config);
        ORIGINALS.computeIfAbsent(config, (Object key) -> new LinkedHashMap<>()).putIfAbsent(field.getName(), copy(value));
        return text(value);
    }

    private static Object copy(Object value) {
        if (value instanceof long[] array) {
            return array.clone();
        }
        if (value instanceof double[] array) {
            return array.clone();
        }
        if (value instanceof int[] array) {
            return array.clone();
        }
        return value;
    }

    private static String text(Object value) {
        if (value instanceof long[] array) {
            return Arrays.toString(array).replace(" ", "");
        }
        if (value instanceof double[] array) {
            return Arrays.toString(array).replace(" ", "");
        }
        if (value instanceof int[] array) {
            return Arrays.toString(array).replace(" ", "");
        }
        return String.valueOf(value);
    }

    /**
     * Runs a held pair ability's interval tick {@code times} times at once, the way its scheduler would over that many
     * intervals; time-lapses abilities that act once a minute or slower.
     */
    public String tick(Player player, String id, int times) {
        MutationAdaptation adaptation = heldAbility(player, id);
        try {
            Method signatureGetter = findMethod(adaptation.getClass(), "getSignature");
            signatureGetter.setAccessible(true);
            Object signature = Objects.requireNonNull(signatureGetter.invoke(adaptation), "Ability has no signature");
            Method onTick = findMethod(signature.getClass(), "onTick");
            onTick.setAccessible(true);
            for (int run = 0; run < times; run++) {
                onTick.invoke(signature);
            }
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Ability tick is not callable", failure);
        }
        return "ADAPT_QA DEMO TICK " + id + " " + times;
    }

    /** The current attack target of the nearest entity carrying the scoreboard tag, or none. */
    public String target(Player player, String tag) {
        Mob mob = player.getWorld().getEntitiesByClass(Mob.class).stream()
                .filter((Mob candidate) -> candidate.getScoreboardTags().contains(tag))
                .min(Comparator.comparingDouble((Mob candidate) -> candidate.getLocation().distanceSquared(player.getLocation())))
                .orElseThrow(() -> new IllegalArgumentException("No mob tagged " + tag));
        LivingEntity target = mob.getTarget();
        return "ADAPT_QA DEMO TARGET " + tag + " " + (target == null ? "none" : target.getName());
    }

    private static Object luckConfig(Player player, String id) {
        try {
            return config(heldAbility(player, id));
        } catch (IllegalArgumentException notPairAbility) {
            SkillRegistry registry = Adapt.instance.getAdaptServer().getSkillRegistry();
            AdaptPlayer runtime = Objects.requireNonNull(Adapt.instance.getAdaptServer().getPlayer(BukkitRefs.player(player)), "Player has no Adapt data");
            List<Adaptation<?>> candidates = new ArrayList<>();
            for (SkillPair mutation : runtime.getData().getMutations()) {
                MutatedSkill skill = registry.getMutatedSkill(mutation);
                if (skill != null) {
                    candidates.addAll(skill.switchedAdaptations());
                }
            }
            for (Skill<?> skill : registry.getAllSkills()) {
                candidates.addAll(skill.getAdaptations());
            }
            Adaptation<?> adaptation = candidates.stream()
                    .filter((Adaptation<?> candidate) -> candidate.getId().toString().equals(id))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("No adaptation " + id));
            try {
                Method getter = findMethod(adaptation.getClass(), "getConfig");
                getter.setAccessible(true);
                return Objects.requireNonNull(getter.invoke(adaptation), "Adaptation has no config");
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Adaptation config is not readable", failure);
            }
        }
    }

    private static MutationAdaptation heldAbility(Player player, String id) {
        SkillRegistry registry = Adapt.instance.getAdaptServer().getSkillRegistry();
        AdaptPlayer runtime = Objects.requireNonNull(Adapt.instance.getAdaptServer().getPlayer(BukkitRefs.player(player)), "Player has no Adapt data");
        for (SkillPair mutation : runtime.getData().getMutations()) {
            MutatedSkill skill = registry.getMutatedSkill(mutation);
            if (skill == null) {
                continue;
            }
            for (MutationAdaptation adaptation : skill.getMutationAdaptations()) {
                if (adaptation.getId().toString().equals(id)) {
                    return adaptation;
                }
            }
        }
        throw new IllegalArgumentException("The player holds no pair ability " + id);
    }

    private static Object config(MutationAdaptation adaptation) {
        try {
            Method signatureGetter = findMethod(adaptation.getClass(), "getSignature");
            signatureGetter.setAccessible(true);
            Object signature = Objects.requireNonNull(signatureGetter.invoke(adaptation), "Ability has no signature");
            Method getter = findMethod(signature.getClass(), "getConfig");
            getter.setAccessible(true);
            return Objects.requireNonNull(getter.invoke(signature), "Ability has no config");
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Ability config is not readable", failure);
        }
    }

    private static List<Field> configFields(Object config) {
        List<Field> fields = new ArrayList<>();
        for (Class<?> type = config.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers())) {
                    field.setAccessible(true);
                    fields.add(field);
                }
            }
        }
        return fields;
    }

    private static void write(Field field, Object owner, Object value) {
        try {
            field.set(owner, value);
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("Adaptation config field " + field.getName() + " is not writable", failure);
        }
    }

    private static Object read(Field field, Object owner) {
        try {
            return field.get(owner);
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("Ability config field " + field.getName() + " is not readable", failure);
        }
    }

    private static Method findMethod(Class<?> type, String name) throws NoSuchMethodException {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            for (Method method : current.getDeclaredMethods()) {
                if (method.getName().equals(name) && method.getParameterCount() == 0) {
                    return method;
                }
            }
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }

    /** Mutates the player's lead and partner skills through the same rules as the mutate screen. */
    public String mutate(Player player, String lead, String partner) {
        SkillRegistry registry = Adapt.instance.getAdaptServer().getSkillRegistry();
        Skill<?> leadSkill = Objects.requireNonNull(registry.getSkill(lead), "Unknown lead skill " + lead);
        Skill<?> partnerSkill = Objects.requireNonNull(registry.getSkill(partner), "Unknown partner skill " + partner);
        AdaptPlayer runtime = Objects.requireNonNull(Adapt.instance.getAdaptServer().getPlayer(BukkitRefs.player(player)), "Player has no Adapt data");
        SkillMutations.Result result = SkillMutations.mutate(runtime.getData(), leadSkill, partnerSkill, player.getName());
        if (result != SkillMutations.Result.MUTATED) {
            throw new IllegalStateException("Mutation of " + lead + " and " + partner + " refused: " + result);
        }
        return "ADAPT_QA DEMO MUTATE " + lead + " " + partner;
    }

    /**
     * Learns any adaptation the player can hold, by id, at a level and without costs: a mutated adaptation, signature or
     * upgrade of one of the player's mutations, or a registered original. The console claim command cannot see the
     * mutated skills' parts.
     */
    public String learn(Player player, String id, int level) {
        SkillRegistry registry = Adapt.instance.getAdaptServer().getSkillRegistry();
        AdaptPlayer runtime = Objects.requireNonNull(Adapt.instance.getAdaptServer().getPlayer(BukkitRefs.player(player)), "Player has no Adapt data");
        List<Adaptation<?>> candidates = new ArrayList<>();
        for (SkillPair mutation : runtime.getData().getMutations()) {
            MutatedSkill skill = registry.getMutatedSkill(mutation);
            if (skill != null) {
                candidates.addAll(skill.switchedAdaptations());
            }
        }
        for (Skill<?> skill : registry.getAllSkills()) {
            candidates.addAll(skill.getAdaptations());
        }
        Adaptation<?> adaptation = candidates.stream()
                .filter((Adaptation<?> candidate) -> candidate.getId().toString().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("The player can hold no adaptation " + id));
        if (level == 0) {
            AdaptationLearningTransaction.Result removed = AdaptationLearningTransaction.unlearn(adaptation, BukkitRefs.player(player), 0, true);
            if (removed != AdaptationLearningTransaction.Result.UNLEARNED) {
                throw new IllegalStateException("Unlearning " + id + " refused: " + removed);
            }
            return "ADAPT_QA DEMO LEARN " + id + " 0";
        }
        AdaptationLearningTransaction.Result result = AdaptationLearningTransaction.learn(adaptation, BukkitRefs.player(player), level, true);
        if (result != AdaptationLearningTransaction.Result.LEARNED) {
            throw new IllegalStateException("Learning " + id + " refused: " + result);
        }
        return "ADAPT_QA DEMO LEARN " + id + " " + level;
    }

    /** Drops the player-placed record of every block within the radius of the player, so a scenario built with commands reads as natural. */
    public String forgetPlaced(Player player, int radius) {
        Location center = player.getLocation();
        int cleared = 0;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    Block block = center.getWorld().getBlockAt(center.getBlockX() + dx, center.getBlockY() + dy, center.getBlockZ() + dz);
                    if (!block.getType().isAir()) {
                        XpProvenance.clearPlacementRecord(BukkitRefs.block(block));
                        cleared++;
                    }
                }
            }
        }
        return "ADAPT_QA DEMO FORGET_PLACED " + cleared;
    }

    /** Bukkit has no command storage API, so this sets {@code adapt:demo} to an empty compound through the server, which deletes it. */
    private static void clearDemoStorage() {
        try {
            Object server = Bukkit.getServer().getClass().getMethod("getServer").invoke(Bukkit.getServer());
            Object storage = server.getClass().getMethod("getCommandStorage").invoke(server);
            Method set = Arrays.stream(storage.getClass().getMethods())
                    .filter((Method candidate) -> candidate.getName().equals("set") && candidate.getParameterCount() == 2)
                    .findFirst()
                    .orElseThrow(() -> new NoSuchMethodException("CommandStorage.set"));
            Object id = set.getParameterTypes()[0].getMethod("parse", String.class).invoke(null, DEMO_STORAGE);
            Object empty = set.getParameterTypes()[1].getConstructor().newInstance();
            set.invoke(storage, id, empty);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Command storage " + DEMO_STORAGE + " is not reachable", failure);
        }
    }

    private void deleteSnapshots() {
        Path folder = plugin.getDataFolder().toPath().resolve(SNAPSHOTS);
        if (!Files.isDirectory(folder)) {
            return;
        }
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.json")) {
            for (Path file : files) {
                Files.deleteIfExists(file);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<UUID, Map<String, Long>> readyAt() {
        try {
            Field field = MutationEngine.class.getDeclaredField(READY_AT);
            field.setAccessible(true);
            return (Map<UUID, Map<String, Long>>) field.get(Objects.requireNonNull(MutationEngine.current(), "Mutation engine is not running"));
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MutationEngine." + READY_AT + " is not readable", failure);
        }
    }
}
