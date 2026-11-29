package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.Adapt;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.engine.adaptation.AdaptationLearningTransaction;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.mutation.engine.MutationEngine;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.gameplay.GameplayFixture;
import com.google.gson.JsonObject;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Console probes for the footage runner's assertions: the gameplay snapshot (written to a file, since it is larger than
 * one RCON packet), the cooldown stamp of a mutated adaptation, and a direct mutation grant.
 */
public final class DemoProbes {
    private static final String READY_AT = "readyAt";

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
        Path folder = plugin.getDataFolder().toPath().resolve("demo-probes");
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

    /** The time the mutated adaptation is next ready for the player, in epoch milliseconds; 0 when it never fired. */
    public String fired(Player player, String adaptation) {
        Map<String, Long> stamps = readyAt().get(player.getUniqueId());
        long stamp = stamps == null ? 0L : stamps.getOrDefault(adaptation, 0L);
        return "ADAPT_QA DEMO FIRED " + adaptation + " " + stamp;
    }

    /** Clears every mutation cooldown of the player, which `adapt mutation-reset` keeps, so each take starts ready. */
    public String cooldownReset(Player player) {
        readyAt().remove(player.getUniqueId());
        return "ADAPT_QA DEMO COOLDOWN_RESET " + player.getName();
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
        AdaptationLearningTransaction.Result result = AdaptationLearningTransaction.learn(adaptation, BukkitRefs.player(player), level, true);
        if (result != AdaptationLearningTransaction.Result.LEARNED) {
            throw new IllegalStateException("Learning " + id + " refused: " + result);
        }
        return "ADAPT_QA DEMO LEARN " + id + " " + level;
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
