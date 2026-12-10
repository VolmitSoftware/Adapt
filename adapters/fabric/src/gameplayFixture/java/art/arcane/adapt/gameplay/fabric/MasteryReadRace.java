package art.arcane.adapt.gameplay.fabric;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * {@code adaptqa-mastery-race}: readers of the public Mastery read ({@link Skill#mastery}, {@link Skill#capstone}, the
 * calls the API documents as cheap on any thread) for one player, either on their own threads or on the server thread
 * each tick, while the player buys and loses Masteries. A read counts as stale when it disagrees with the saved data and
 * no write landed while it ran (the saved masterworks list and Masteries map are the same objects before and after it).
 * A latched reference, the first value each read returned held forever, runs beside it so a run that saw no purchase
 * cannot pass as clean.
 */
final class MasteryReadRace {
    private static final int OWNER_READS_PER_TICK = 4000;
    private static final int SAMPLES = 8;

    private final Object lock = new Object();
    private Run running;

    void install() {
        ServerTickEvents.END_SERVER_TICK.register((MinecraftServer server) -> {
            Run run = running;
            if (run != null && run.owner) {
                for (int index = 0; index < OWNER_READS_PER_TICK; index++) {
                    run.read();
                }
            }
        });
    }

    void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("adaptqa-mastery-race")
                .then(Commands.argument("arguments", StringArgumentType.greedyString())
                        .executes((CommandContext<CommandSourceStack> context) -> run(context.getSource(),
                                StringArgumentType.getString(context, "arguments").trim().split(" +")))));
    }

    private int run(CommandSourceStack source, String[] args) {
        JsonObject json;
        try {
            json = switch (args[0]) {
                case "info" -> info(skill(args[1]));
                case "owned" -> owned(source.getServer(), args[1], skill(args[2]));
                case "start" -> start(source.getServer(), args[1], args[2], Integer.parseInt(args[3]), List.of(args).subList(4, args.length));
                case "stop" -> stop();
                default -> throw new IllegalArgumentException("action must be info, owned, start or stop");
            };
        } catch (RuntimeException | ReflectiveOperationException failure) {
            json = new JsonObject();
            json.addProperty("error", failure.getClass().getSimpleName() + ": " + failure.getMessage());
        }
        source.sendSystemMessage(Component.literal("ADAPT_QA MASTERY_RACE " + json));
        return 1;
    }

    private static Skill<?> skill(String key) {
        Skill<?> skill = AdaptCore.current().getAdaptServer().getSkillRegistry().getSkill(key);
        if (skill == null) {
            throw new IllegalArgumentException("unknown skill " + key);
        }
        return skill;
    }

    private static JsonObject info(Skill<?> skill) {
        JsonObject json = new JsonObject();
        json.addProperty("skill", skill.getId().toString());
        JsonArray declared = new JsonArray();
        for (Mastery mastery : skill.getMasteries()) {
            declared.add(mastery.id().toString());
        }
        JsonArray offered = new JsonArray();
        for (Mastery mastery : Masteries.offered(skill)) {
            offered.add(mastery.id().toString());
        }
        json.add("masteries", declared);
        json.add("offered", offered);
        json.addProperty("capstone", Masteries.hasCapstone(skill));
        json.addProperty("masteryCost", Masteries.masteryCost());
        json.addProperty("capstoneCost", Masteries.capstoneCost());
        return json;
    }

    /** What the player's saved data holds for the skill: masterworked, the Masteries bought and the capstone. */
    private static JsonObject owned(MinecraftServer server, String name, Skill<?> skill) throws ReflectiveOperationException {
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        AdaptPlayer adaptPlayer = online == null ? null : AdaptCore.current().getAdaptServer().getOnlineAdaptPlayer(online.getUUID());
        if (adaptPlayer == null) {
            throw new IllegalArgumentException("player " + name + " is not loaded");
        }
        PlayerData data = adaptPlayer.getData();
        Map<?, ?> masteries = (Map<?, ?>) Run.MASTERIES.get(data);
        JsonObject json = new JsonObject();
        json.addProperty("masterworked", Run.saved(Run.MASTERWORKS.get(data), skill.getId()));
        JsonArray bought = new JsonArray();
        for (Mastery mastery : skill.getMasteries()) {
            if (masteries.containsKey(mastery.id().toString())) {
                bought.add(mastery.id().toString());
            }
        }
        json.add("bought", bought);
        json.addProperty("capstone", ((Map<?, ?>) Run.CAPSTONES.get(data)).containsKey(skill.getId().toString()));
        return json;
    }

    private JsonObject start(MinecraftServer server, String name, String mode, int threads, List<String> skills) throws ReflectiveOperationException {
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online == null) {
            throw new IllegalArgumentException("player " + name + " is not online");
        }
        synchronized (lock) {
            if (running != null) {
                running.halt();
            }
            Run run = new Run(online.getUUID(), mode.equals("owner"), skills.stream().<Skill<?>>map(MasteryReadRace::skill).toList());
            if (!run.owner) {
                for (int index = 0; index < threads; index++) {
                    Thread reader = new Thread(run::spin, "adaptqa-mastery-reader-" + index);
                    reader.setDaemon(true);
                    run.readers.add(reader);
                }
                run.readers.forEach(Thread::start);
            }
            running = run;
            JsonObject json = new JsonObject();
            json.addProperty("started", true);
            json.addProperty("mode", run.owner ? "owner" : "async");
            json.addProperty("threads", run.owner ? 0 : threads);
            json.addProperty("reads", run.targets.size());
            return json;
        }
    }

    private JsonObject stop() {
        synchronized (lock) {
            Run run = running;
            running = null;
            if (run == null) {
                throw new IllegalStateException("no run to stop");
            }
            run.halt();
            return run.report();
        }
    }

    /** One public read: a Mastery of a skill, or with a null mastery the skill's capstone. */
    private record Target(Skill<?> skill, Mastery mastery) {
        String key() {
            return skill.getId() + (mastery == null ? "#capstone" : "#" + mastery.id());
        }
    }

    private static final class Run {
        private static final Field MASTERWORKS = field("masterworks");
        private static final Field MASTERIES = field("masteries");
        private static final Field CAPSTONES = field("capstones");

        private final UUID player;
        private final boolean owner;
        private final List<Target> targets = new ArrayList<>();
        private final List<Thread> readers = new ArrayList<>();
        private final Map<String, Boolean> first = new HashMap<>();
        private final AtomicLong reads = new AtomicLong();
        private final AtomicLong settled = new AtomicLong();
        private final AtomicLong stale = new AtomicLong();
        private final AtomicLong latched = new AtomicLong();
        private final AtomicLong changes = new AtomicLong();
        private final JsonArray samples = new JsonArray();
        private volatile boolean stopped;
        private volatile Object lastMasteries;
        private int cursor;

        Run(UUID player, boolean owner, List<Skill<?>> skills) {
            this.player = player;
            this.owner = owner;
            for (Skill<?> skill : skills) {
                for (Mastery mastery : skill.getMasteries()) {
                    targets.add(new Target(skill, mastery));
                }
                targets.add(new Target(skill, null));
            }
        }

        private static Field field(String name) {
            try {
                Field field = PlayerData.class.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException missing) {
                throw new IllegalStateException(missing);
            }
        }

        void spin() {
            while (!stopped) {
                read();
            }
        }

        void read() {
            AdaptPlayer adaptPlayer = AdaptCore.current() == null ? null : AdaptCore.current().getAdaptServer().getOnlineAdaptPlayer(player);
            PlayerRef ref = AdaptCore.platform().host().player(player);
            if (adaptPlayer == null || ref == null) {
                return;
            }
            Target target = targets.get(Math.floorMod(cursor++, targets.size()));
            PlayerData data = adaptPlayer.getData();
            try {
                Object worksBefore = MASTERWORKS.get(data);
                Object ownedBefore = target.mastery == null ? CAPSTONES.get(data) : MASTERIES.get(data);
                boolean value = target.mastery == null ? target.skill.capstone(ref) : target.skill.mastery(ref, target.mastery.id());
                Object worksAfter = MASTERWORKS.get(data);
                Object ownedAfter = target.mastery == null ? CAPSTONES.get(data) : MASTERIES.get(data);
                reads.incrementAndGet();
                if (worksBefore != worksAfter || ownedBefore != ownedAfter || adaptPlayer.getData() != data) {
                    return;
                }
                Object masteries = MASTERIES.get(data);
                if (masteries != lastMasteries) {
                    lastMasteries = masteries;
                    changes.incrementAndGet();
                }
                boolean truth = saved(worksBefore, target.skill.getId()) && ((Map<?, ?>) ownedBefore)
                        .containsKey(target.mastery == null ? target.skill.getId().toString() : target.mastery.id().toString());
                settled.incrementAndGet();
                if (value != truth) {
                    stale.incrementAndGet();
                    sample(target, value, truth);
                }
                boolean reference;
                synchronized (first) {
                    reference = first.computeIfAbsent(target.key(), (String key) -> value);
                }
                if (reference != truth) {
                    latched.incrementAndGet();
                }
            } catch (IllegalAccessException denied) {
                throw new IllegalStateException(denied);
            }
        }

        private static boolean saved(Object masterworks, Id skill) {
            return masterworks instanceof List<?> list && list.contains(skill.toString());
        }

        private void sample(Target target, boolean value, boolean truth) {
            synchronized (samples) {
                if (samples.size() < SAMPLES) {
                    JsonObject sample = new JsonObject();
                    sample.addProperty("read", target.key());
                    sample.addProperty("returned", value);
                    sample.addProperty("saved", truth);
                    sample.addProperty("thread", Thread.currentThread().getName());
                    samples.add(sample);
                }
            }
        }

        void halt() {
            stopped = true;
            for (Thread reader : readers) {
                try {
                    reader.join(5000L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        JsonObject report() {
            JsonObject json = new JsonObject();
            json.addProperty("mode", owner ? "owner" : "async");
            json.addProperty("threads", readers.size());
            json.addProperty("reads", reads.get());
            json.addProperty("settledReads", settled.get());
            json.addProperty("staleReads", stale.get());
            json.addProperty("latchedReferenceStaleReads", latched.get());
            json.addProperty("masteryWritesSeen", changes.get());
            json.add("samples", samples);
            return json;
        }
    }
}
