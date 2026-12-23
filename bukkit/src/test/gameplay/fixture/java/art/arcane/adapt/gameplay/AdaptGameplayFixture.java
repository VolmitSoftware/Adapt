package art.arcane.adapt.gameplay;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.FxPresets;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.content.fx.ceremony.MasterworkCeremonies;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.gameplay.demo.BlastRiderTrace;
import art.arcane.adapt.gameplay.demo.DemoHooks;
import art.arcane.adapt.gameplay.demo.DemoScope;
import art.arcane.adapt.gameplay.demo.DemoProbes;
import art.arcane.adapt.gameplay.demo.DemoProgression;
import art.arcane.adapt.gameplay.demo.DemoSkin;
import art.arcane.adapt.gameplay.demo.DemoStudio;
import art.arcane.adapt.gameplay.demo.HurdleJumpProbe;
import art.arcane.adapt.gameplay.demo.PassiveComparisonFixtures;
import art.arcane.adapt.gameplay.demo.sets.NativeRuinSites;
import art.arcane.adapt.gameplay.demo.sets.StructureDiscoverySets;
import art.arcane.adapt.gameplay.proof.ProofFixtures;
import art.arcane.adapt.gameplay.proof.ProofHome;
import art.arcane.adapt.platform.entity.PlayerRef;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.Input;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Arrays;
import java.util.Objects;
import java.util.logging.Level;

public final class AdaptGameplayFixture extends JavaPlugin {
    private final DemoStudio demoStudio = new DemoStudio(this);
    private final DemoProbes demoProbes = new DemoProbes(this);
    private final DemoHooks demoHooks = new DemoHooks();
    private final NativeRuinSites nativeRuinSites = new NativeRuinSites();
    private final BlastRiderTrace blastRiderTrace = new BlastRiderTrace(this);
    private final HurdleJumpProbe hurdleJumpProbe = new HurdleJumpProbe();
    private ClockProbe clockProbe;
    private GameplayFixture fixture;

    @Override
    public void onEnable() {
        try {
            PaperFallback.install(this);
            fixture = GameplayFixture.start(new BukkitFixturePlatform());
            Fixtures.register(hurdleJumpProbe);
            SenseAuditFixtures.install(this);
            DemoSkin.install(this);
            Bukkit.getPluginManager().registerEvents(demoHooks, this);
            Bukkit.getPluginManager().registerEvents(demoStudio, this);
            try {
                demoStudio.enableSites();
            } catch (RuntimeException failure) {
                getLogger().log(Level.SEVERE, "Demo sites could not load; the demo set and site routes are off", failure);
            }
        } catch (IllegalStateException failure) {
            getLogger().log(Level.SEVERE, "Adapt gameplay fixture refused this server", failure);
            Bukkit.getPluginManager().disablePlugin(this);
        }
    }

    @Override
    public void onDisable() {
        if (clockProbe != null) {
            clockProbe.close();
        }
        if (fixture != null) {
            fixture.stop();
            fixture = null;
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equals("toolqa")) {
            if (!sender.isOp() || fixture == null) {
                sender.sendMessage("ADAPT_QA ERROR operator or console required");
            } else {
                ToolDetectionFixture.execute(consoleSender(sender), fixture.platform(), args);
            }
            return true;
        }
        if (command.getName().equals("xpqa")) {
            if (!(sender instanceof Player admin) || fixture == null) {
                sender.sendMessage("ADAPT_QA ERROR operator and actor/action required");
            } else {
                fixture.xp(sender(admin), args);
            }
            return true;
        }
        if (args.length >= 2 && args[0].equals("demo")) {
            demoCommand(sender, args);
            return true;
        }
        if (args.length > 0 && args[0].equals("clock-probe")) {
            if (!demoOperator(sender)) {
                sender.sendMessage("ADAPT_QA ERROR console or operator player required");
                return true;
            }
            try {
                if (clockProbe == null) {
                    clockProbe = new ClockProbe(this);
                }
                sendJson(sender, "CLOCK " + args[args.length - 1], clockProbe.execute(args));
            } catch (RuntimeException failure) {
                reportFailure(sender, failure);
            }
            return true;
        }
        if (ProofFixtures.handles(args)) {
            if (!demoOperator(sender)) {
                sender.sendMessage("ADAPT_QA ERROR console or operator player required");
                return true;
            }
            try {
                ProofFixtures.execute(sender, ordinaryPlayer(args[2]), args);
            } catch (RuntimeException failure) {
                reportFailure(sender, failure);
            }
            return true;
        }
        if (ProofHome.handles(args)) {
            if (!demoOperator(sender)) {
                sender.sendMessage("ADAPT_QA ERROR console or operator player required");
                return true;
            }
            try {
                ProofHome.execute(sender, args);
            } catch (RuntimeException failure) {
                reportFailure(sender, failure);
            }
            return true;
        }
        if (!(sender instanceof Player admin) || !admin.isOp()) {
            sender.sendMessage("ADAPT_QA ERROR operator player required");
            return true;
        }
        try {
            if (args.length >= 3 && args[0].equals("sense")) {
                sendJson(sender, "SENSE " + args[2], SenseAuditFixtures.execute(ordinaryPlayer(args[1]), args));
            } else if (ItemsRetirementFixtures.handles(args)) {
                sendJson(sender, "ITEMS_AUDIT " + args[2], ItemsRetirementFixtures.execute(ordinaryPlayer(args[1]), args));
            } else if (fixture == null || !fixture.execute(sender(admin), args)) {
                sender.sendMessage("ADAPT_QA ERROR invalid fixture command");
            }
        } catch (RuntimeException failure) {
            reportFailure(sender, failure);
        }
        return true;
    }

    private void demoCommand(CommandSender sender, String[] args) {
        if (!demoOperator(sender)) {
            sender.sendMessage("ADAPT_QA ERROR console or operator player required");
            return;
        }
        try {
            sender.sendMessage(args[1].equals("blast-rider-trace")
                    ? blastRiderTrace.command(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3))
                    : demo(args));
        } catch (RuntimeException failure) {
            reportFailure(sender, failure);
        }
    }

    /** {@code demo set <name> <site> [view=<viewpoint>] [key=<entry key>]}. */
    private String siteSet(String[] args) {
        String viewpoint = null;
        String key = null;
        for (int index = 4; index < args.length; index++) {
            if (args[index].startsWith("view=")) {
                viewpoint = args[index].substring("view=".length());
            } else if (args[index].startsWith("key=")) {
                key = args[index].substring("key=".length());
            } else {
                throw new IllegalArgumentException("demo set takes view=<viewpoint> and key=<entry key> after the site, not " + args[index]);
            }
        }
        return demoStudio.set(args[2], args[3], viewpoint, key);
    }

    private String demo(String[] args) {
        return switch (args[1]) {
            case "flourish" -> flourish(args);
            case "warm" -> GolemancyDemoFixtures.warm();
            case "set" -> siteSet(args);
            case "site-audit" -> demoStudio.siteAudit(demoArgument(args, 2), args.length > 4 && args[3].equals("page")
                    ? Integer.valueOf(args[4]) : null);
            case "site" -> demoStudio.site(demoArgument(args, 2));
            case "site-build" -> demoStudio.siteBuild(demoArgument(args, 2));
            case "site-digest" -> demoStudio.siteDigest(demoArgument(args, 2));
            case "sightline" -> {
                demoArgument(args, 7);
                yield demoStudio.sightline(Double.parseDouble(args[2]), Double.parseDouble(args[3]), Double.parseDouble(args[4]),
                        Double.parseDouble(args[5]), Double.parseDouble(args[6]), Double.parseDouble(args[7]));
            }
            case "worlds" -> demoStudio.worlds();
            case "actor" -> demoStudio.actor(ordinaryPlayer(demoArgument(args, 2)).getName(), opponentRole(args));
            case "park" -> demoStudio.park(ordinaryPlayer(demoArgument(args, 2)).getName());
            case "sparring" -> demoStudio.sparring();
            case "crafted" -> DemoProgression.crafted(ordinaryPlayer(demoArgument(args, 2)), Integer.parseInt(demoArgument(args, 3)));
            case "tame" -> DemoProgression.tame(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3));
            case "aggro" -> DemoProgression.aggro(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3), demoArgument(args, 4));
            case "forge-stamp" -> DemoProgression.armor(ordinaryPlayer(demoArgument(args, 2)));
            case "line-tier" -> DemoProgression.line(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3));
            case "atlas-pin" -> DemoProgression.pin(ordinaryPlayer(demoArgument(args, 2)),
                    Integer.parseInt(demoArgument(args, 3)), Integer.parseInt(demoArgument(args, 4)),
                    Integer.parseInt(demoArgument(args, 5)));
            case "village-approach" -> DemoProgression.villageApproach(ordinaryPlayer(demoArgument(args, 2)));
            case "survey-approach" -> DemoProgression.surveyApproach(ordinaryPlayer(demoArgument(args, 2)));
            case "village-reading" -> DemoProgression.villageReading(ordinaryPlayer(demoArgument(args, 2)));
            case "ruin-interior" -> nativeRuinSites.interior(ordinaryPlayer(demoArgument(args, 2)));
            case "ruin-interior-receipt" -> nativeRuinSites.receipt(ordinaryPlayer(demoArgument(args, 2)));
            case "hit" -> demoStudio.hit(demoArgument(args, 2), demoArgument(args, 3));
            case "sync" -> demoStudio.sync(demoArgument(args, 2));
            case "preference" -> StructureDiscoverySets.preference(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3),
                    demoArgument(args, 4), demoArgument(args, 5));
            case "passive" -> PassiveComparisonFixtures.control(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3),
                    demoArgument(args, 4));
            case "give" -> GolemancyDemoFixtures.give(ordinaryPlayer(demoArgument(args, 2)), Integer.parseInt(demoArgument(args, 3)),
                    demoArgument(args, 4), Integer.parseInt(demoArgument(args, 5)));
            case "bind" -> GolemancyDemoFixtures.bind(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3), demoArgument(args, 4));
            case "stock" -> GolemancyDemoFixtures.stock(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3),
                    Integer.parseInt(demoArgument(args, 4)), demoArgument(args, 5));
            case "reserves" -> GolemancyDemoFixtures.reserves(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3));
            case "probe" -> loggedProbe(ordinaryPlayer(demoArgument(args, 2)));
            case "near" -> GolemancyDemoFixtures.near(ordinaryPlayer(demoArgument(args, 2)));
            case "lumber" -> lumber(args);
            case "reset" -> demoStudio.reset();
            case "studio-actor" -> "ADAPT_QA DEMO STUDIO_ACTOR " + Fixtures.studioActor();
            case "snapshot" -> demoProbes.snapshot(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3));
            case "fired" -> demoProbes.fired(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3));
            case "attempts" -> demoProbes.attempts(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3));
            case "fired-count" -> demoProbes.firedCount(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3));
            case "count-blocks" -> demoStudio.countBlocks(ordinaryPlayer(demoArgument(args, 2)), Integer.parseInt(demoArgument(args, 3)),
                    Integer.parseInt(demoArgument(args, 4)), Integer.parseInt(demoArgument(args, 5)), Integer.parseInt(demoArgument(args, 6)),
                    Integer.parseInt(demoArgument(args, 7)), Integer.parseInt(demoArgument(args, 8)), demoArgument(args, 9));
            // a selector may hold spaces; the field list is always the last word
            case "entity" -> {
                demoArgument(args, 3);
                yield demoStudio.entity(String.join(" ", Arrays.copyOfRange(args, 2, args.length - 1)), args[args.length - 1]);
            }
            case "reset-probes" -> demoProbes.resetProbes(ordinaryPlayer(demoArgument(args, 2)), demoHooks);
            case "walkin" -> demoStudio.walkin(demoArgument(args, 2), Double.parseDouble(demoArgument(args, 3)),
                    Double.parseDouble(demoArgument(args, 4)), Double.parseDouble(demoArgument(args, 5)), demoArgument(args, 6),
                    args.length > 7 ? String.join(" ", Arrays.copyOfRange(args, 7, args.length)) : null);
            case "walkin-go" -> demoStudio.walkinGo();
            case "ghast-shot" -> demoStudio.prepareGhastShot();
            case "archer-warmup" -> demoStudio.archer(true);
            case "archer-ready" -> demoStudio.archer(false);
            case "launch-speed" -> demoStudio.arrowSpeed();
            case "arrow-flight" -> demoStudio.arrowFlight();
            case "watch-impact" -> demoStudio.watchImpact(demoArgument(args, 2));
            case "impact" -> demoStudio.impactReport();
            case "ration" -> demoStudio.ration(Integer.parseInt(demoArgument(args, 2)), Integer.parseInt(demoArgument(args, 3)));
            case "compass" -> demoStudio.compass();
            case "shadows" -> demoStudio.shadows();
            case "breath" -> demoStudio.breath(Integer.parseInt(demoArgument(args, 2)));
            case "mounted-jump" -> mountedJump(ordinaryPlayer(demoArgument(args, 2)));
            case "bearing-dash" -> demoStudio.bearingDash(demoArgument(args, 2), demoArgument(args, 3));
            case "hurdle-jump" -> hurdleJumpProbe.execute(BukkitRefs.player(ordinaryPlayer(demoArgument(args, 2))), demoArgument(args, 3));
            case "cooldown-reset" -> demoProbes.cooldownReset(ordinaryPlayer(demoArgument(args, 2)));
            case "trace" -> demoProbes.trace(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3));
            case "luck" -> demoProbes.luck(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3));
            case "tick" -> demoProbes.tick(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3), Integer.parseInt(demoArgument(args, 4)));
            case "restore" -> demoProbes.restore();
            case "config" -> demoProbes.config(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3), demoArgument(args, 4),
                    demoArgument(args, 5));
            case "target" -> demoProbes.target(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3));
            case "offers" -> demoHooks.offers(ordinaryPlayer(demoArgument(args, 2)));
            case "flags" -> demoHooks.flags(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3), args.length > 4 ? args[4] : null);
            case "barter" -> demoHooks.barter(demoArgument(args, 2), args.length > 3 ? Integer.parseInt(args[3]) : 1);
            case "bite" -> demoHooks.bite(Integer.parseInt(demoArgument(args, 2)));
            case "brew-stamp" -> demoHooks.brewStamp(ordinaryPlayer(demoArgument(args, 2)));
            case "learn" -> demoProbes.learn(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3), Integer.parseInt(demoArgument(args, 4)));
            case "forget-placed" -> demoProbes.forgetPlaced(ordinaryPlayer(demoArgument(args, 2)), Integer.parseInt(demoArgument(args, 3)));
            case "mutate" -> demoProbes.mutate(ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3), demoArgument(args, 4));
            case "skin-export" -> DemoSkin.export(this, ordinaryPlayer(demoArgument(args, 2)), demoArgument(args, 3));
            default -> throw new IllegalArgumentException("Unknown demo command " + args[1]);
        };
    }

    private static String mountedJump(Player player) {
        Input input = player.getCurrentInput();
        return "ADAPT_QA DEMO MOUNTED_JUMP " + (player.getVehicle() instanceof Horse && input != null && input.isJump());
    }

    private String lumber(String[] args) {
        return switch (demoArgument(args, 2)) {
            case "scan" -> LumberProbeFixtures.scan(demoArgument(args, 3), Integer.parseInt(demoArgument(args, 4)), Integer.parseInt(demoArgument(args, 5)),
                    Integer.parseInt(demoArgument(args, 6)), getLogger());
            case "dump" -> LumberProbeFixtures.dump(demoArgument(args, 3), Integer.parseInt(demoArgument(args, 4)), Integer.parseInt(demoArgument(args, 5)),
                    Integer.parseInt(demoArgument(args, 6)), getLogger());
            case "node" -> LumberProbeFixtures.node(ordinaryPlayer(demoArgument(args, 3)), Integer.parseInt(demoArgument(args, 4)),
                    Integer.parseInt(demoArgument(args, 5)), Integer.parseInt(demoArgument(args, 6)), Integer.parseInt(demoArgument(args, 7)));
            default -> throw new IllegalArgumentException("Unknown lumber probe " + args[2]);
        };
    }

    private static String demoArgument(String[] args, int index) {
        if (index >= args.length) {
            throw new IllegalArgumentException("Missing argument for demo " + args[1]);
        }
        return args[index];
    }

    /** Replays the real ceremony without modifying the actor's progression. */
    private String flourish(String[] args) {
        PlayerRef actor = BukkitRefs.player(ordinaryPlayer(demoArgument(args, 2)));
        Skill<?> skill = AdaptApi.content().skill(Id.adapt(demoArgument(args, 3))).orElseThrow();
        String event = demoArgument(args, 4);
        switch (event) {
            case "level_up" -> FxPresets.levelUpBurst(skill, actor, Integer.parseInt(demoArgument(args, 5)));
            case "masterwork" -> MasterworkCeremonies.INSTANCE.play(skill, actor);
            case "mastery" -> {
                Id group = Id.adapt(demoArgument(args, 5));
                var mastery = skill.getMasteries().stream().filter(m -> group.equals(m.id())).findFirst().orElseThrow();
                MasterworkCeremonies.INSTANCE.group(skill, group, mastery.members(), actor);
            }
            default -> throw new IllegalArgumentException("Expected level_up, mastery or masterwork");
        }
        return "ADAPT_QA FLOURISH " + skill.getId() + " " + event;
    }

    private static boolean opponentRole(String[] args) {
        if (args.length <= 3) {
            return false;
        }
        if (!args[3].equals("opponent")) {
            throw new IllegalArgumentException("demo actor takes opponent as its only role, not " + args[3]);
        }
        return true;
    }

    private static boolean demoOperator(CommandSender sender) {
        return sender instanceof ConsoleCommandSender
                || sender instanceof RemoteConsoleCommandSender
                || sender instanceof Player player && player.isOp();
    }

    private void reportFailure(CommandSender sender, RuntimeException failure) {
        getLogger().log(Level.SEVERE, "Adapt gameplay fixture command failed", failure);
        sender.sendMessage("ADAPT_QA ERROR " + failure.getMessage());
    }

    private void sendJson(CommandSender sender, String response, JsonObject value) {
        String json = value.toString();
        int total = (json.length() + 2499) / 2500;
        for (int index = 0; index < total; index++) {
            sender.sendMessage("ADAPT_QA " + response + " " + index + " " + total + " "
                    + json.substring(index * 2500, Math.min(json.length(), (index + 1) * 2500)));
        }
    }

    private String loggedProbe(Player owner) {
        String report = GolemancyDemoFixtures.probe(owner);
        getLogger().info(report);
        return report;
    }

    private Player ordinaryPlayer(String name) {
        Player player = Objects.requireNonNull(Bukkit.getPlayerExact(name), "Player is not online");
        if (player.isOp() || !DemoScope.ownsDemoState(name)) {
            throw new IllegalArgumentException("Fixture actor must be an ordinary studio player");
        }
        return player;
    }

    private static FixtureSender sender(Player admin) {
        PlayerRef player = BukkitRefs.player(admin);
        return new FixtureSender() {
            @Override
            public void send(String text) {
                admin.sendMessage(text);
            }

            @Override
            public PlayerRef player() {
                return player;
            }

            @Override
            public boolean console() {
                return false;
            }
        };
    }

    private static FixtureSender consoleSender(CommandSender target) {
        return new FixtureSender() {
            @Override
            public void send(String text) {
                target.sendMessage(text);
            }

            @Override
            public PlayerRef player() {
                return target instanceof Player player ? BukkitRefs.player(player) : null;
            }

            @Override
            public boolean console() {
                return !(target instanceof Player);
            }
        };
    }
}
