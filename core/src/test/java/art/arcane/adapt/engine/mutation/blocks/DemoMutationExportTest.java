package art.arcane.adapt.engine.mutation.blocks;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.mutation.BarterGesture;
import art.arcane.adapt.api.mutation.BlockKey;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.PairText;
import art.arcane.adapt.api.mutation.Recipe;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.engine.mutation.kit.Kits;
import art.arcane.adapt.engine.mutation.pair.PairRegistry;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Writes one row per ordered mutation slot to {@code build/demo-manifest/mutation-slots.jsonl} for the demo footage
 * manifest. The function key of a slot is what the adaptation does: a signature class, or its blocks, form and
 * behaviour overrides.
 */
@Tag("media-export")
class DemoMutationExportTest {
  private static final Path OUT = Path.of(System.getProperty("user.dir")).resolve("build/demo-manifest");
  private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();

  @TempDir
  Path dataFolder;

  @Test
  void exportsEverySlotWithItsFunctionKey() throws IOException {
    List<String> rows = new ArrayList<>();
    Set<String> functions = new HashSet<>();
    List<Class<? extends SimpleSkill<?>>> types = BuiltinAddon.skills().stream()
        .<Class<? extends SimpleSkill<?>>>map(BuiltinAddon.Entry::type).toList();
    try (TestAdapt adapt = TestAdapt.start(TestPlatform.builder(dataFolder).build(), types)) {
      SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
      PairRegistry claims = registry.getPairRegistry();
      List<Skill<?>> skills = new ArrayList<>(registry.getSkills());
      skills.sort(Comparator.comparing((Skill<?> skill) -> skill.getId().path()));
      for (Skill<?> lead : skills) {
        for (Skill<?> partner : skills) {
          if (lead == partner) {
            continue;
          }
          MutatedText.Parents parents = new MutatedText.Parents(lead, partner, claims);
          SkillPair pair = parents.pair();
          List<MutatedAdaptation> composed = MutationRecipes.compose(pair, Kits.of(lead).triggerKind(),
              Kits.of(partner).triggerKind(), claims);
          for (MutatedAdaptation result : composed) {
            MutationSlot slot = result.slot();
            Recipe recipe = slot.recipe();
            Optional<String> signature = signature(slot);
            Optional<PairText> text = claims.text(slot).map(PairRegistry.Claim::value);
            boolean recentState = text.isPresent() && text.get().stateWindowSeconds() > 0;
            boolean withBlocks = text.isPresent() && text.get().blocks().isPresent();
            String function = signature.map((String name) -> "sig:" + name)
                .orElseGet(() -> "blocks=" + refs(result.blocks()) + ";form=" + result.form().name().toLowerCase(Locale.ROOT)
                    + ";window=" + result.stateWindowSeconds() + ";override=" + withBlocks);
            functions.add(function);
            JsonObject row = new JsonObject();
            row.addProperty("lead", lead.getId().path());
            row.addProperty("partner", partner.getId().path());
            row.addProperty("leadName", MutatedText.skillName(MutatedText.ENGLISH, lead));
            row.addProperty("partnerName", MutatedText.skillName(MutatedText.ENGLISH, partner));
            row.addProperty("recipe", recipe.name().toLowerCase(Locale.ROOT));
            row.addProperty("adaptation", AdaptApi.content().mutated(slot).orElseThrow().getId().toString());
            row.addProperty("name", MutatedText.name(MutatedText.ENGLISH, parents, recipe));
            JsonArray blocks = new JsonArray();
            for (BlockKey block : result.blocks()) {
              blocks.add(block.toString());
            }
            row.add("blocks", blocks);
            row.addProperty("form", result.form().name().toLowerCase(Locale.ROOT));
            row.addProperty("signature", signature.orElse(null));
            row.addProperty("recentState", recentState);
            row.addProperty("withBlocks", withBlocks);
            row.addProperty("function", function);
            row.addProperty("leadTrigger", Kits.of(lead).triggerKind().name().toLowerCase(Locale.ROOT));
            row.addProperty("partnerTrigger", Kits.of(partner).triggerKind().name().toLowerCase(Locale.ROOT));
            row.addProperty("gesture", BarterGesture.of(Kits.of(lead).reservedGestures(), Kits.of(partner).reservedGestures())
                .map((BarterGesture gesture) -> gesture.name().toLowerCase(Locale.ROOT)).orElse(null));
            rows.add(GSON.toJson(row));
          }
        }
      }
    }
    Files.createDirectories(OUT);
    Files.write(OUT.resolve("mutation-slots.jsonl"), rows, StandardCharsets.UTF_8);
    System.out.println("demo-manifest: slots=" + rows.size() + " distinctFunctions=" + functions.size());
    assertThat(rows).hasSize(2760);
    assertThat(functions).isNotEmpty();
  }

  private static Optional<String> signature(MutationSlot slot) {
    Adaptation<?> mutated = AdaptApi.content().mutated(slot).orElseThrow();
    return mutated instanceof Signature<?> ? Optional.of(mutated.getClass().getSimpleName()) : Optional.empty();
  }

  private static String refs(List<BlockKey> blocks) {
    List<String> parts = new ArrayList<>();
    for (BlockKey block : blocks) {
      parts.add(block.toString());
    }
    return String.join(" ", parts);
  }
}
