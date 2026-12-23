package art.arcane.adapt.gameplay.proof;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.item.GiveItem;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.api.player.MasterworkResult;
import art.arcane.adapt.api.player.MutationResult;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.client.server.ClientUiService;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.engine.adaptation.AdaptationLearningTransaction;
import art.arcane.adapt.engine.adaptation.PlayerStateRegistry;
import art.arcane.adapt.engine.item.GiveCatalog;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.minion.MinionBurden;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.engine.player.EnginePlayerProfile;
import art.arcane.adapt.engine.player.EngineSkillProgress;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptDebugMode;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.gameplay.FixtureSender;
import art.arcane.adapt.gameplay.Fixtures;
import art.arcane.adapt.gameplay.GameplayFixture;
import art.arcane.adapt.gameplay.PaperFallback;
import art.arcane.adapt.gameplay.demo.DemoProbes;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.scheduling.Tasks;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.Vector;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * {@code /adaptqa proof <subcommand> <player> ... <token>}: the state fixtures of the live proof harness. Every change
 * goes through the path production takes (the player profile the commands use, the masterwork and Mastery purchase
 * rules, the mutation rules, the give catalog), on the actor's own thread; the reply is chunked JSON under
 * {@code PROOF <token>}. A refusal by the game rules is a reply with {@code ok: false} and the rule's result, never an
 * error; an error means the request itself was wrong.
 */
public final class ProofFixtures {
    private static final Id MAX_HEALTH = Id.minecraft("max_health");
    private static final String PERK_SUFFIX = "/masterwork_perk";

    private ProofFixtures() {
    }

    public static boolean handles(String[] args) {
        return args.length >= 4 && args[0].equals("proof");
    }

    /**
     * Runs the subcommand on the actor's thread and replies to the operator on theirs, or on the global thread to the
     * console. A remote console's reply is also logged by the server console, since it can arrive after RCON returned.
     */
    public static void execute(CommandSender admin, Player actor, String[] args) {
        String token = args[args.length - 1];
        String subcommand = args[1];
        requireArity(subcommand, args.length);
        PlayerRef adminRef = admin instanceof Player player ? BukkitRefs.player(player) : null;
        PlayerRef actorRef = BukkitRefs.player(actor);
        FixtureSender sender = sender(admin, adminRef);
        Runnable task = () -> {
            CompletableFuture<JsonObject> reply;
            try {
                reply = run(subcommand, actor, args);
            } catch (RuntimeException failure) {
                reply = CompletableFuture.failedFuture(failure);
            }
            reply.whenComplete((JsonObject value, Throwable failure) -> replyOn(adminRef, () -> {
                if (failure != null) {
                    Throwable cause = failure.getCause() != null && failure instanceof java.util.concurrent.CompletionException ? failure.getCause() : failure;
                    AdaptLog.error("Adapt proof fixture " + subcommand + " failed", cause);
                    sender.send("ADAPT_QA ERROR proof " + subcommand + " " + token + ": " + cause.getMessage());
                    return;
                }
                value.addProperty("command", subcommand);
                value.addProperty("token", token);
                GameplayFixture.sendJson(sender, "PROOF " + token, value);
            }));
        };
        if (!Tasks.runEntity(actorRef, task, () -> sender.send("ADAPT_QA ERROR proof " + subcommand + " " + token + ": actor left"))) {
            sender.send("ADAPT_QA ERROR proof " + subcommand + " " + token + ": actor thread refused the task");
        }
    }

    private static void requireArity(String subcommand, int length) {
        boolean valid = switch (subcommand) {
            case "reset", "cooldowns", "probe" -> length == 4;
            case "power", "unmutate", "debug", "fired", "channel" -> length == 5;
            case "skill", "knowledge", "learn", "masterwork", "perk", "mastery", "capstone", "mutate", "face" -> length == 6;
            case "place" -> length == 7;
            case "give" -> length == 6 || length == 7;
            case "target" -> length == 5;
            case "golem" -> length >= 5;
            case "exploit" -> length >= 5;
            case "durability" -> length >= 5;
            case "skillx" -> length >= 5;
            case "race" -> length >= 5;
            default -> throw new IllegalArgumentException("Unknown proof subcommand " + subcommand);
        };
        if (!valid) {
            throw new IllegalArgumentException("Wrong argument count for proof " + subcommand);
        }
    }

    private static CompletableFuture<JsonObject> run(String subcommand, Player actor, String[] args) {
        return switch (subcommand) {
            case "reset" -> reset(actor);
            case "probe" -> done(ProofProbe.probe(actor));
            case "fired" -> done(ProofCooldowns.fired(actor.getUniqueId(), args[3], ProofProbe.tick(actor)));
            case "cooldowns" -> done(cooldowns(actor));
            case "skill" -> done(skill(actor, args[3], integer(args[4])));
            case "knowledge" -> done(knowledge(actor, args[3], integer(args[4])));
            case "power" -> done(power(actor, integer(args[3])));
            case "learn" -> done(learn(actor, args[3], integer(args[4])));
            case "masterwork" -> done(masterwork(actor, args[3], toggle(args[4])));
            case "perk" -> done(perk(actor, args[3], args[4]));
            case "mastery" -> done(mastery(actor, args[3], args[4]));
            case "capstone" -> done(capstone(actor, args[3], args[4]));
            case "mutate" -> done(mutate(actor, args[3], args[4]));
            case "face" -> face(actor, args[3], decimal(args[4]));
            case "place" -> place(actor, decimal(args[3]), decimal(args[4]), decimal(args[5]));
            case "unmutate" -> done(unmutate(actor, args[3]));
            case "give" -> done(give(actor, args[3], integer(args[4]), args.length == 7 ? args[5] : null));
            case "debug" -> done(debug(actor, toggle(args[3])));
            case "target" -> done(ProofTargets.target(actor, args[3]));
            case "channel" -> done(ProofChannels.run(actor, args[3]));
            case "exploit" -> ProofExploits.run(actor, args);
            case "durability" -> ProofDurabilityExploits.run(actor, args);
            case "skillx" -> ProofSkillExploits.run(actor, args);
            case "race" -> ProofRaces.run(actor, args);
            case "golem" -> {
                if (args.length != ProofGolems.arity(args[3])) {
                    throw new IllegalArgumentException("Wrong argument count for proof golem " + args[3]);
                }
                yield done(ProofGolems.run(actor, args));
            }
            default -> throw new IllegalArgumentException("Unknown proof subcommand " + subcommand);
        };
    }

    private static CompletableFuture<JsonObject> done(JsonObject value) {
        return CompletableFuture.completedFuture(value);
    }

    // ---- reset ------------------------------------------------------------------------------------------------------

    /**
     * Takes the player back through every undo path production has (unmutate, unmasterwork with refunds, unlearn every
     * adaptation, debug off, cooldowns, golems and minions), then {@code /adapt reset}'s live data reset, then the
     * vanilla state a fresh join has; replies with what it undid and what it cannot reach.
     */
    private static CompletableFuture<JsonObject> reset(Player player) {
        PlayerRef ref = BukkitRefs.player(player);
        UUID uuid = player.getUniqueId();
        EnginePlayerProfile profile = profile(ref);
        PlayerData data = profile.runtime().getData();
        JsonObject result = new JsonObject();
        JsonArray unmutated = new JsonArray();
        for (SkillPair pair : profile.unmutateAll()) {
            unmutated.add(pair.key());
        }
        result.add("unmutated", unmutated);
        JsonArray unmasterworked = new JsonArray();
        for (Id skill : List.copyOf(data.getMasterworks())) {
            MasterworkResult removal = profile.unmasterwork(skill);
            unmasterworked.add(skill.path() + ":" + removal.status().name());
        }
        result.add("unmasterworked", unmasterworked);
        int stray = 0;
        for (Id mastery : List.copyOf(data.getMasteries())) {
            data.removeMastery(mastery);
            stray++;
        }
        for (Id capstone : List.copyOf(data.getCapstones())) {
            data.removeCapstone(capstone);
            stray++;
        }
        result.addProperty("strayMasteriesRemoved", stray);
        result.addProperty("adaptationsBefore", learnedCount(data));
        profile.clearAdaptations();
        AdaptDebugMode.setActive(uuid, false);
        int cooldowns = ProofCooldowns.clear(uuid);
        // demo trace, luck and config change shared ability configs, which outlive the player
        result.addProperty("configFieldsRestored", DemoProbes.restoreAll());
        result.addProperty("golemsReleased", releaseGolems(uuid));
        result.addProperty("minionsRemoved", removeMinions(uuid));
        result.addProperty("petsRemoved", removePets(player));
        vanilla(player, ref);
        AdaptServer server = Objects.requireNonNull(AdaptCore.get().getAdaptServer(), "Adapt server is not running");
        JsonArray quitFailures = new JsonArray();
        QuitCleanup.run(ref, QuitCleanup.abilities(server.getSkillRegistry())).forEach(quitFailures::add);
        result.add("quitFailures", quitFailures);
        return server.resetPlayerData(uuid).thenCompose((AdaptServer.PlayerDataResetResult reset) -> onEntity(ref, () -> {
            if (reset != AdaptServer.PlayerDataResetResult.LIVE) {
                throw new IllegalStateException("Adapt live reset returned " + reset);
            }
            // What a quit drops: per-player maps (flow stacks, toggles, debug mode) and the HUD.
            PlayerStateRegistry.clearPlayer(uuid);
            int left = ProofCooldowns.clear(uuid);
            vanilla(player, ref);
            result.addProperty("reset", reset.name());
            result.addProperty("cooldownsCleared", cooldowns + left);
            result.addProperty("ok", true);
            JsonArray notCleared = new JsonArray();
            notCleared.add("ender chest contents");
            notCleared.add("blocks, dropped items and other world state the player changed");
            notCleared.add("entities an ability spawned that are neither registered minions, golems nor tamed pets within 96 blocks");
            notCleared.add("vanilla advancements and statistics");
            notCleared.add("cooldown gates keyed by an id other than the player (proc gates keyed by a target)");
            result.add("notCleared", notCleared);
            result.add("after", ProofProbe.probe(player));
            return result;
        }));
    }

    private static void vanilla(Player player, PlayerRef ref) {
        player.closeInventory();
        player.getInventory().clear();
        player.setItemOnCursor(null);
        for (PotionEffect effect : List.copyOf(player.getActivePotionEffects())) {
            player.removePotionEffect(effect.getType());
        }
        player.setGameMode(GameMode.SURVIVAL);
        if (!player.isDead()) {
            player.setHealth(ref.attributeValue(MAX_HEALTH));
        }
        player.setFoodLevel(20);
        player.setSaturation(5F);
        player.setExhaustion(0F);
        player.setFireTicks(0);
        player.setFreezeTicks(0);
        player.setFallDistance(0F);
        player.setVelocity(new Vector());
        player.setRemainingAir(player.getMaximumAir());
        player.setAbsorptionAmount(0D);
        player.setNoDamageTicks(0);
        player.setLevel(0);
        player.setExp(0F);
        Fixtures.platform().forgetCombat(ref);
        player.updateInventory();
    }

    /** Releases every loaded golem the player owns through the admin release path, then removes its body. */
    private static int releaseGolems(UUID owner) {
        GolemRegistry registry = GolemancyRuntime.registry().orElse(null);
        if (registry == null) {
            return 0;
        }
        int released = 0;
        for (GolemHandle handle : List.copyOf(registry.loadedOf(owner))) {
            LivingRef body = handle.entity();
            registry.releaseFor(owner, handle.id()).whenComplete((GolemRegistry.AdminRelease ignored, Throwable failure) ->
                    Tasks.runEntity(body, body::remove));
            released++;
        }
        return released;
    }

    /** Removes every minion Adapt registered to the player (summons, servants) and drops it from the burden tracker. */
    @SuppressWarnings("unchecked")
    private static int removeMinions(UUID owner) {
        MinionBurden burden = MinionBurden.get();
        if (burden == null) {
            return 0;
        }
        MinionBurden.MinionRegistry registry = (MinionBurden.MinionRegistry) field(burden, "registry");
        Map<UUID, LivingRef> minions = (Map<UUID, LivingRef>) field(burden, "minions");
        int removed = 0;
        for (UUID id : Set.copyOf(registry.minions(owner))) {
            LivingRef minion = minions.get(id);
            if (minion != null) {
                burden.unregister(owner, minion);
                Tasks.runEntity(minion, minion::remove);
                removed++;
            }
        }
        burden.clearOwner(owner);
        return removed;
    }

    private static int removePets(Player player) {
        int removed = 0;
        for (Entity entity : player.getNearbyEntities(96, 96, 96)) {
            if (entity instanceof Tameable pet && player.getUniqueId().equals(PaperFallback.ownerId(pet))) {
                Tasks.runEntity(BukkitRefs.entity(entity), entity::remove);
                removed++;
            }
        }
        return removed;
    }

    // ---- progress ---------------------------------------------------------------------------------------------------

    private static JsonObject skill(Player player, String name, int level) {
        EnginePlayerProfile profile = profile(BukkitRefs.player(player));
        Skill<?> skill = skill(name);
        EngineSkillProgress progress = profile.skill(skill.getId());
        if (!progress.isAvailable()) {
            return refused("UNAVAILABLE");
        }
        progress.setLevel(level);
        JsonObject result = ok();
        result.addProperty("skill", skill.getId().path());
        result.addProperty("level", progress.level());
        result.addProperty("xp", progress.xp());
        return result;
    }

    private static JsonObject knowledge(Player player, String name, int amount) {
        EnginePlayerProfile profile = profile(BukkitRefs.player(player));
        Skill<?> skill = skill(name);
        EngineSkillProgress progress = profile.skill(skill.getId());
        if (!progress.isAvailable()) {
            return refused("UNAVAILABLE");
        }
        long before = progress.knowledge();
        progress.addKnowledge(amount - before);
        JsonObject result = ok();
        result.addProperty("skill", skill.getId().path());
        result.addProperty("before", before);
        result.addProperty("knowledge", progress.knowledge());
        return result;
    }

    /** Raises the master XP until {@code amount} power is free; power is floor(scale * sqrt(master level)). */
    private static JsonObject power(Player player, int amount) {
        PlayerData data = runtime(BukkitRefs.player(player)).getData();
        int needed = data.getUsedPower() + Math.max(0, amount);
        double scale = AdaptConfig.get().getMaxPowerScale();
        int maximumLevel = AdaptConfig.get().experienceMaxLevel;
        for (int level = Math.max(1, data.getLevel()); data.getAvailablePower() < amount && level <= maximumLevel; level++) {
            if (Math.floor(scale * Math.sqrt(level)) >= needed) {
                data.giveMasterXp(Math.max(0D, XP.getXpForLevel(level + 0.5D) - XP.getXpForLevel(data.getLevel())));
            }
        }
        JsonObject result = data.getAvailablePower() >= amount ? ok() : refused("MASTER_LEVEL_CAP");
        result.addProperty("used", data.getUsedPower());
        result.addProperty("max", data.getMaxPower());
        result.addProperty("available", data.getAvailablePower());
        result.addProperty("masterLevel", data.getLevel());
        return result;
    }

    /** Sets an adaptation, ability or upgrade to {@code level} without costs, the way the learning screens apply a level. */
    private static JsonObject learn(Player player, String id, int level) {
        PlayerRef ref = BukkitRefs.player(player);
        AdaptPlayer runtime = runtime(ref);
        Adaptation<?> adaptation = adaptation(runtime.getData(), id);
        PlayerSkillLine line = runtime.getData().getSkillLine(SkillHost.lineKey(adaptation.getSkill()));
        int from = line == null ? 0 : line.getAdaptationLevel(adaptation.getId().toString());
        AdaptationLearningTransaction.Result outcome = level > from
                ? AdaptationLearningTransaction.learn(adaptation, ref, level, true)
                : level < from ? AdaptationLearningTransaction.unlearn(adaptation, ref, level, true)
                : AdaptationLearningTransaction.Result.NO_CHANGE;
        PlayerSkillLine after = runtime.getData().getSkillLineNullable(SkillHost.lineKey(adaptation.getSkill()));
        boolean applied = outcome == AdaptationLearningTransaction.Result.LEARNED || outcome == AdaptationLearningTransaction.Result.UNLEARNED
                || outcome == AdaptationLearningTransaction.Result.NO_CHANGE;
        JsonObject result = applied ? ok() : refused(outcome.name());
        result.addProperty("result", outcome.name());
        result.addProperty("adaptation", adaptation.getId().toString());
        result.addProperty("line", SkillHost.lineKey(adaptation.getSkill()));
        result.addProperty("from", from);
        result.addProperty("level", after == null ? 0 : after.getAdaptationLevel(adaptation.getId().toString()));
        result.addProperty("maxLevel", adaptation.getMaxLevel());
        return result;
    }

    // ---- masterwork -------------------------------------------------------------------------------------------------

    private static JsonObject masterwork(Player player, String name, boolean on) {
        EnginePlayerProfile profile = profile(BukkitRefs.player(player));
        Skill<?> skill = skill(name);
        PlayerData data = profile.runtime().getData();
        long before = knowledgeOf(data, skill);
        MasterworkResult outcome = on ? profile.masterwork(skill.getId()) : profile.unmasterwork(skill.getId());
        boolean applied = outcome.status() == (on ? MasterworkResult.Status.MASTERWORKED : MasterworkResult.Status.UNMASTERWORKED);
        JsonObject result = applied ? ok() : refused(outcome.status().name());
        result.addProperty("result", outcome.status().name());
        result.addProperty("skill", skill.getId().path());
        result.addProperty("masterworked", data.isMasterworked(skill.getId()));
        result.addProperty("knowledgeBefore", before);
        result.addProperty("knowledge", knowledgeOf(data, skill));
        result.addProperty("refund", knowledgeOf(data, skill) - before);
        return result;
    }

    /**
     * The masterwork perk of a skill. On this build a skill has exactly one perk and the masterwork grants it, so there
     * is nothing to pick: naming the skill's perk reports whether it is held, and {@code none} is refused.
     */
    private static JsonObject perk(Player player, String name, String perk) {
        PlayerData data = runtime(BukkitRefs.player(player)).getData();
        Skill<?> skill = skill(name);
        String id = perkId(skill);
        boolean offered = !SkillHost.of(skill).masterworkPerk().isEmpty();
        boolean masterworked = data.isMasterworked(skill.getId());
        JsonObject result;
        if (perk.equals("none")) {
            result = refused("PERK_BOUND_TO_MASTERWORK");
        } else if (!offered || !(perk.equals(id) || perk.equals(id.substring(id.indexOf(':') + 1)) || perk.equals("masterwork_perk"))) {
            result = refused(offered ? "UNKNOWN_PERK" : "NO_PERK");
        } else {
            result = masterworked ? ok() : refused("NOT_MASTERWORKED");
        }
        result.addProperty("result", result.get("ok").getAsBoolean() ? "HELD" : result.get("refused").getAsString());
        result.addProperty("skill", skill.getId().path());
        result.addProperty("perk", offered ? id : null);
        result.addProperty("active", offered && masterworked);
        result.addProperty("selectable", false);
        result.addProperty("text", SkillHost.of(skill).masterworkPerk());
        return result;
    }

    static String perkId(Skill<?> skill) {
        return skill.getId() + PERK_SUFFIX;
    }

    private static JsonObject mastery(Player player, String name, String action) {
        PlayerRef ref = BukkitRefs.player(player);
        AdaptPlayer runtime = runtime(ref);
        PlayerData data = runtime.getData();
        Skill<?> skill = null;
        Mastery mastery = null;
        Id wanted = masteryId(name);
        for (Skill<?> candidate : registry().getSkills()) {
            Mastery found = candidate instanceof MutatedSkill ? null : Masteries.group(candidate, wanted);
            if (found != null) {
                skill = candidate;
                mastery = found;
            }
        }
        if (mastery == null) {
            throw new IllegalArgumentException("No Mastery " + name + " (as " + wanted + ")");
        }
        long before = knowledgeOf(data, skill);
        JsonObject result = switch (action) {
            case "buy" -> {
                Masteries.Purchase purchase = Masteries.buy(data, skill, mastery);
                JsonObject bought = purchase == Masteries.Purchase.BOUGHT ? ok() : refused(purchase.name());
                bought.addProperty("result", purchase.name());
                yield bought;
            }
            case "grant" -> {
                boolean granted = !data.hasMastery(mastery.id());
                if (granted) {
                    data.addMastery(mastery.id(), 0);
                }
                yield withResult(ok(), granted ? "GRANTED" : "ALREADY_BOUGHT");
            }
            case "reset" -> {
                boolean held = data.hasMastery(mastery.id());
                int refund = data.removeMastery(mastery.id());
                PlayerSkillLine line = data.getSkillLineNullable(SkillHost.lineKey(skill));
                if (line != null && refund > 0) {
                    line.giveKnowledge(refund);
                }
                JsonObject removed = withResult(ok(), held ? "RESET" : "NOT_BOUGHT");
                removed.addProperty("refund", refund);
                yield removed;
            }
            default -> throw new IllegalArgumentException("Mastery action must be buy, grant or reset");
        };
        if (!action.equals("buy")) {
            changed(ref, skill, data.isMasterworked(skill.getId()));
        }
        ClientUiService.changed(runtime);
        result.addProperty("mastery", mastery.id().toString());
        result.addProperty("skill", skill.getId().path());
        result.addProperty("held", data.hasMastery(mastery.id()));
        result.addProperty("active", data.isMasterworked(skill.getId()) && data.hasMastery(mastery.id()));
        result.addProperty("cost", Masteries.masteryCost());
        result.addProperty("knowledgeBefore", before);
        result.addProperty("knowledge", knowledgeOf(data, skill));
        JsonArray members = new JsonArray();
        for (Id member : mastery.members()) {
            members.add(member.toString());
        }
        result.add("members", members);
        result.addProperty("usedPower", data.getUsedPower());
        return result;
    }

    private static JsonObject capstone(Player player, String name, String action) {
        PlayerRef ref = BukkitRefs.player(player);
        AdaptPlayer runtime = runtime(ref);
        PlayerData data = runtime.getData();
        Skill<?> skill = skill(name);
        long before = knowledgeOf(data, skill);
        JsonObject result = switch (action) {
            case "buy" -> {
                Masteries.Purchase purchase = Masteries.buyCapstone(data, skill);
                JsonObject bought = purchase == Masteries.Purchase.BOUGHT ? ok() : refused(purchase.name());
                bought.addProperty("result", purchase.name());
                yield bought;
            }
            case "grant" -> {
                if (!Masteries.hasCapstone(skill)) {
                    yield withResult(refused("UNAVAILABLE"), "UNAVAILABLE");
                }
                boolean granted = !data.hasCapstone(skill.getId());
                if (granted) {
                    data.addCapstone(skill.getId(), 0);
                }
                yield withResult(ok(), granted ? "GRANTED" : "ALREADY_BOUGHT");
            }
            case "reset" -> {
                boolean held = data.hasCapstone(skill.getId());
                int refund = data.removeCapstone(skill.getId());
                PlayerSkillLine line = data.getSkillLineNullable(SkillHost.lineKey(skill));
                if (line != null && refund > 0) {
                    line.giveKnowledge(refund);
                }
                JsonObject removed = withResult(ok(), held ? "RESET" : "NOT_BOUGHT");
                removed.addProperty("refund", refund);
                yield removed;
            }
            default -> throw new IllegalArgumentException("Capstone action must be buy, grant or reset");
        };
        if (!action.equals("buy")) {
            changed(ref, skill, data.isMasterworked(skill.getId()));
        }
        ClientUiService.changed(runtime);
        result.addProperty("skill", skill.getId().path());
        result.addProperty("held", data.hasCapstone(skill.getId()));
        result.addProperty("active", data.isMasterworked(skill.getId()) && data.hasCapstone(skill.getId()));
        result.addProperty("allMasteries", Masteries.complete(data, skill));
        result.addProperty("cost", Masteries.capstoneCost());
        result.addProperty("knowledgeBefore", before);
        result.addProperty("knowledge", knowledgeOf(data, skill));
        result.addProperty("text", Masteries.capstoneText(skill));
        return result;
    }

    /** What {@code SkillMasterworks.changed} tells content after a Mastery or capstone changes; it is package-private there. */
    private static void changed(PlayerRef player, Skill<?> skill, boolean masterworked) {
        skill.onMasterworkChanged(player, masterworked);
        for (Adaptation<?> adaptation : skill.getAdaptations()) {
            adaptation.onMasterworkChanged(player, masterworked);
        }
    }

    // ---- mutation ---------------------------------------------------------------------------------------------------

    private static JsonObject mutate(Player player, String leadName, String partnerName) {
        EnginePlayerProfile profile = profile(BukkitRefs.player(player));
        Skill<?> lead = skill(leadName);
        Skill<?> partner = skill(partnerName);
        PlayerData data = profile.runtime().getData();
        long leadKnowledge = knowledgeOf(data, lead);
        long partnerKnowledge = knowledgeOf(data, partner);
        MutationResult outcome = profile.mutate(lead.getId(), partner.getId());
        JsonObject result = outcome.status() == MutationResult.Status.MUTATED ? ok() : refused(outcome.status().name());
        result.addProperty("result", outcome.status().name());
        SkillPair pair = outcome.pair().orElse(null);
        result.addProperty("line", pair == null ? null : pair.key());
        MutatedSkill mutated = pair == null ? null : registry().getMutatedSkill(pair);
        result.addProperty("skill", mutated == null ? null : mutated.getId().toString());
        result.addProperty("leadKnowledgeBefore", leadKnowledge);
        result.addProperty("partnerKnowledgeBefore", partnerKnowledge);
        PlayerSkillLine line = pair == null ? null : data.getSkillLineNullable(pair.key());
        result.addProperty("knowledge", line == null ? null : line.getKnowledge());
        result.addProperty("level", line == null ? null : line.getLevel());
        return result;
    }

    private static JsonObject unmutate(Player player, String name) {
        EnginePlayerProfile profile = profile(BukkitRefs.player(player));
        PlayerData data = profile.runtime().getData();
        List<SkillPair> targets = new ArrayList<>();
        if (name.equals("all")) {
            targets.addAll(data.getMutations());
        } else {
            profile.mutationOf(skill(name).getId()).ifPresent(targets::add);
        }
        JsonObject merged = new JsonObject();
        for (SkillPair pair : targets) {
            PlayerSkillLine line = data.getSkillLineNullable(pair.key());
            merged.addProperty(pair.key(), line == null ? 0L : line.getKnowledge());
        }
        JsonArray unmutated = new JsonArray();
        String status;
        if (name.equals("all")) {
            for (SkillPair pair : profile.unmutateAll()) {
                unmutated.add(pair.key());
            }
            status = unmutated.isEmpty() ? MutationResult.Status.NOT_MUTATED.name() : MutationResult.Status.UNMUTATED.name();
        } else {
            MutationResult outcome = profile.unmutate(skill(name).getId());
            outcome.pair().ifPresent(pair -> unmutated.add(pair.key()));
            status = outcome.status().name();
        }
        JsonObject result = status.equals(MutationResult.Status.UNMUTATED.name()) ? ok() : refused(status);
        result.addProperty("result", status);
        result.add("unmutated", unmutated);
        result.add("mergedKnowledgeBefore", merged);
        JsonObject refunds = new JsonObject();
        for (SkillPair pair : targets) {
            for (Id parent : List.of(pair.lead(), pair.partner())) {
                PlayerSkillLine line = data.getSkillLineNullable(parent.path());
                JsonObject parentState = new JsonObject();
                parentState.addProperty("knowledge", line == null ? 0L : line.getKnowledge());
                parentState.addProperty("level", line == null ? 0 : line.getLevel());
                refunds.add(parent.path(), parentState);
            }
        }
        result.add("refunds", refunds);
        return result;
    }

    // ---- items, debug, cooldowns ------------------------------------------------------------------------------------

    /** Gives a {@code /adapt give} catalog item the way the command does; replies with the slots that changed. */
    private static JsonObject give(Player player, String id, int amount, String variant) {
        String name = id.startsWith("adapt:") ? id.substring("adapt:".length())
                : id.startsWith("golemancy:") ? "golemancy/" + id.substring("golemancy:".length()) : id;
        if (variant != null) {
            name = name + "/" + variant;
        }
        PlayerRef ref = BukkitRefs.player(player);
        GiveItem item;
        if (id.startsWith("minecraft:")) {
            Material material = Material.matchMaterial(id);
            if (material == null || !material.isItem() || variant != null) {
                throw new IllegalArgumentException("No vanilla item " + id + (variant != null ? " (vanilla items take no variant)" : ""));
            }
            item = new GiveItem(Id.parse(id), () -> BukkitRefs.item(new ItemStack(material)));
        } else {
            List<GiveItem> chosen = GiveCatalog.select(GiveCatalog.items(registry()), name);
            GiveItem form = chosen.isEmpty() ? ProofGiveForms.form(name, player.getUniqueId()) : null;
            if (form != null) {
                chosen = List.of(form);
            }
            if (chosen.size() != 1) {
                throw new IllegalArgumentException(chosen.isEmpty() ? "No give item " + name : name + " names " + chosen.size() + " items, not one");
            }
            item = chosen.getFirst();
        }
        PlayerInventory inventory = player.getInventory();
        ItemStack[] before = inventory.getContents().clone();
        int given = 0;
        int dropped = 0;
        for (ItemRef stack : GiveCatalog.stacks(item, amount)) {
            given += stack.amount();
            for (ItemRef leftover : ref.inventory().addItem(stack)) {
                ref.world().dropItemNaturally(ref.location().position(), leftover);
                dropped += leftover.amount();
            }
        }
        player.updateInventory();
        ItemStack[] after = inventory.getContents();
        JsonArray slots = new JsonArray();
        for (int slot = 0; slot < after.length; slot++) {
            ItemStack now = after[slot];
            if (now != null && !now.getType().isAir() && !now.equals(before[slot])) {
                slots.add(ProofProbe.item(slot, now));
            }
        }
        JsonObject result = ok();
        result.addProperty("item", item.id().toString());
        result.addProperty("given", given);
        result.addProperty("dropped", dropped);
        result.add("slots", slots);
        return result;
    }

    private static JsonObject debug(Player player, boolean on) {
        AdaptDebugMode.setActive(player.getUniqueId(), on);
        JsonObject result = ok();
        result.addProperty("debug", AdaptDebugMode.isActive(player.getUniqueId()));
        return result;
    }

    private static JsonObject cooldowns(Player player) {
        JsonObject before = ProofCooldowns.running(player.getUniqueId());
        int cleared = ProofCooldowns.clear(player.getUniqueId());
        int items = 0;
        for (Material material : Material.values()) {
            if (material.isItem() && !material.isLegacy() && !material.isAir() && player.getCooldown(material) > 0) {
                player.setCooldown(material, 0);
                items++;
            }
        }
        JsonObject result = ok();
        result.add("before", before);
        result.addProperty("cleared", cleared);
        result.addProperty("itemCooldownsCleared", items);
        result.add("after", ProofCooldowns.running(player.getUniqueId()));
        return result;
    }

    // ---- positioning ------------------------------------------------------------------------------------------------

    /**
     * Puts the actor {@code distance} blocks in front of {@code other} (along the other's horizontal facing), and turns
     * both to face each other; replies once both teleports landed.
     */
    private static CompletableFuture<JsonObject> face(Player actor, String otherName, double distance) {
        Player other = Objects.requireNonNull(org.bukkit.Bukkit.getPlayerExact(otherName), "Player is not online: " + otherName);
        if (other.getUniqueId().equals(actor.getUniqueId())) {
            throw new IllegalArgumentException("face needs two different players");
        }
        if (distance <= 0D || distance > 16D) {
            throw new IllegalArgumentException("Distance must be above 0 and at most 16");
        }
        org.bukkit.Location anchor = other.getLocation();
        Vector forward = anchor.getDirection().setY(0);
        if (forward.lengthSquared() < 1.0E-6) {
            forward = new Vector(0, 0, 1);
        }
        forward.normalize();
        org.bukkit.Location standing = anchor.clone().add(forward.clone().multiply(distance));
        standing.setDirection(forward.clone().multiply(-1));
        standing.setPitch(0F);
        org.bukkit.Location turned = anchor.clone();
        turned.setDirection(forward);
        turned.setPitch(0F);
        CompletableFuture<Boolean> moved = ProofTeleport.to(actor, standing);
        CompletableFuture<Boolean> rotated = ProofTeleport.to(other, turned);
        return moved.thenCombine(rotated, (Boolean actorMoved, Boolean otherTurned) -> {
            JsonObject result = actorMoved && otherTurned ? ok() : refused("TELEPORT_REFUSED");
            result.addProperty("result", actorMoved && otherTurned ? "PLACED" : "TELEPORT_REFUSED");
            result.addProperty("other", other.getName());
            result.addProperty("distance", distance);
            result.add("actorLocation", ProofProbe.location(standing));
            result.add("otherLocation", ProofProbe.location(turned));
            return result;
        });
    }

    /** Teleports the actor to block coordinates in their current world, keeping their facing. */
    private static CompletableFuture<JsonObject> place(Player actor, double x, double y, double z) {
        org.bukkit.Location target = actor.getLocation().clone();
        target.setX(x);
        target.setY(y);
        target.setZ(z);
        return ProofTeleport.to(actor, target).thenApply((Boolean moved) -> {
            JsonObject result = moved ? ok() : refused("TELEPORT_REFUSED");
            result.addProperty("result", moved ? "PLACED" : "TELEPORT_REFUSED");
            result.add("location", ProofProbe.location(target));
            return result;
        });
    }

    // ---- lookups ----------------------------------------------------------------------------------------------------

    static AdaptPlayer runtime(PlayerRef player) {
        AdaptPlayer adaptPlayer = Fixtures.adaptPlayer(player);
        if (adaptPlayer == null || !adaptPlayer.isRuntimeReady()) {
            throw new IllegalStateException("Adapt player is not ready");
        }
        return adaptPlayer;
    }

    private static EnginePlayerProfile profile(PlayerRef player) {
        EnginePlayerProfile profile = PlayerApi.directory().profile(player);
        if (profile == null || !profile.isReady()) {
            throw new IllegalStateException("Adapt profile is not ready");
        }
        return profile;
    }

    private static SkillRegistry registry() {
        return Objects.requireNonNull(AdaptCore.get().getAdaptServer(), "Adapt server is not running").getSkillRegistry();
    }

    private static Skill<?> skill(String name) {
        String key = name.startsWith("adapt:") ? name.substring("adapt:".length()) : name;
        Skill<?> skill = registry().getSkill(key);
        if (skill == null || skill instanceof MutatedSkill) {
            throw new IllegalArgumentException("Unknown skill " + name);
        }
        return skill;
    }

    /** {@code swords.venomed-edge}, {@code swords/venomed_edge} and {@code adapt:swords/venomed_edge} all name one Mastery. */
    static Id masteryId(String name) {
        String path = name.startsWith("adapt:") ? name.substring("adapt:".length()) : name;
        int dot = path.indexOf('.');
        if (dot >= 0 && path.indexOf('/') < 0) {
            path = path.substring(0, dot) + "/" + path.substring(dot + 1);
        }
        return Id.adapt(path.replace('-', '_').toLowerCase(Locale.ROOT));
    }

    /** Any adaptation the player can hold, as the demo learn probe finds it: their mutations' parts, then every registered one. */
    private static Adaptation<?> adaptation(PlayerData data, String id) {
        SkillRegistry registry = registry();
        for (SkillPair mutation : data.getMutations()) {
            MutatedSkill skill = registry.getMutatedSkill(mutation);
            if (skill != null) {
                for (Adaptation<?> candidate : skill.switchedAdaptations()) {
                    if (candidate.getId().toString().equals(id)) {
                        return candidate;
                    }
                }
            }
        }
        for (Skill<?> skill : registry.getAllSkills()) {
            for (Adaptation<?> candidate : skill.getAdaptations()) {
                if (candidate.getId().toString().equals(id)) {
                    return candidate;
                }
            }
        }
        Id parsed = Id.tryParseAdapt(id);
        Adaptation<?> registered = parsed == null ? null : registry.getAdaptation(parsed);
        if (registered == null) {
            throw new IllegalArgumentException("The player can hold no adaptation " + id);
        }
        return registered;
    }

    private static long knowledgeOf(PlayerData data, Skill<?> skill) {
        PlayerSkillLine line = data.getSkillLineNullable(SkillHost.lineKey(skill));
        return line == null ? 0L : line.getKnowledge();
    }

    private static JsonObject ok() {
        JsonObject result = new JsonObject();
        result.addProperty("ok", true);
        return result;
    }

    private static JsonObject withResult(JsonObject result, String outcome) {
        result.addProperty("result", outcome);
        return result;
    }

    private static double decimal(String value) {
        try {
            double parsed = Double.parseDouble(value);
            if (!Double.isFinite(parsed)) {
                throw new NumberFormatException();
            }
            return parsed;
        } catch (NumberFormatException failure) {
            throw new IllegalArgumentException("Not a number: " + value);
        }
    }

    private static JsonObject refused(String reason) {
        JsonObject result = new JsonObject();
        result.addProperty("ok", false);
        result.addProperty("refused", reason);
        return result;
    }

    private static int integer(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException failure) {
            throw new IllegalArgumentException("Not a whole number: " + value);
        }
    }

    private static boolean toggle(String value) {
        return switch (value) {
            case "on" -> true;
            case "off" -> false;
            default -> throw new IllegalArgumentException("Expected on or off, found " + value);
        };
    }

    private static <T> CompletableFuture<T> onEntity(PlayerRef player, Supplier<T> task) {
        CompletableFuture<T> result = new CompletableFuture<>();
        boolean accepted = Tasks.runEntity(player, () -> {
            try {
                result.complete(task.get());
            } catch (RuntimeException failure) {
                result.completeExceptionally(failure);
            }
        }, () -> result.completeExceptionally(new IllegalStateException("actor left")));
        if (!accepted) {
            result.completeExceptionally(new IllegalStateException("actor thread refused the task"));
        }
        return result;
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

    private static void replyOn(PlayerRef adminRef, Runnable reply) {
        if (adminRef == null) {
            Tasks.s(reply);
        } else {
            Tasks.runEntity(adminRef, reply);
        }
    }

    private static FixtureSender sender(CommandSender admin, PlayerRef adminRef) {
        return new FixtureSender() {
            @Override
            public void send(String text) {
                admin.sendMessage(text);
                if (adminRef == null && !(admin instanceof ConsoleCommandSender)) {
                    Bukkit.getConsoleSender().sendMessage(text);
                }
            }

            @Override
            public PlayerRef player() {
                return adminRef;
            }

            @Override
            public boolean console() {
                return adminRef == null;
            }
        };
    }

    private static int learnedCount(PlayerData data) {
        int count = 0;
        for (PlayerSkillLine line : data.getSkillLines().values()) {
            if (line == null) {
                continue;
            }
            for (art.arcane.adapt.engine.world.PlayerAdaptation held : line.getAdaptations().values()) {
                if (held != null && held.getLevel() > 0) {
                    count++;
                }
            }
        }
        return count;
    }
}
