package art.arcane.adapt.content;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.format.C;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A masterwork lifts an adaptation's active level past its max level by the configured bonus. Every adaptation of a
 * skill without masterwork groups either renders sound values at its max level plus the default bonus and plus the
 * largest bonus the config allows, or is listed here as holding at its max level, with the reason. Skills with
 * masterwork groups, such as Golemancy, take no bonus levels.
 */
class MasterworkHeadroomTest {
  private static final int LARGEST_BONUS = 10;
  private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?");
  private static final Pattern CHANCE = Pattern.compile("(?i)chance");
  private static final String ITEMS = "more levels would make more items";
  private static final String XP = "more levels would pay or refund more XP";
  private static final String DURABILITY = "more levels would spare or restore more durability";
  private static final Map<String, String> HELD_AT_MAX = new LinkedHashMap<>();

  static {
    held("adapt:architect/chalk_line", "its shapes are listed per level and end at the max");
    held("adapt:architect/gravity_shift", "its stat lines are keyed per level and end at the max");
    held("adapt:axe/chop", DURABILITY);
    held("adapt:blocking/shieldbearers_resolve", "a higher Resistance amplifier reaches full damage immunity");
    held("adapt:blocking/tempered_guard", DURABILITY);
    held("adapt:crafting/masterwork", DURABILITY);
    held("adapt:crafting/provisioner", ITEMS);
    held("adapt:crafting/thrifty_hands", "more levels would refund more ingredients");
    held("adapt:crafting/xp", XP);
    held("adapt:discovery/archaeologist", ITEMS);
    held("adapt:discovery/better_mending", DURABILITY);
    held("adapt:discovery/field_notes", XP);
    held("adapt:discovery/polymath", XP);
    held("adapt:discovery/relic_appraiser", XP);
    held("adapt:discovery/trailblazer", XP);
    held("adapt:discovery/unity", XP);
    held("adapt:discovery/xp_resist", XP);
    held("adapt:enchanting/anvil_savant", XP);
    held("adapt:enchanting/echo_of_knowledge", XP);
    held("adapt:enchanting/grindstone_recovery", XP);
    held("adapt:enchanting/infusion_transfer", XP);
    held("adapt:enchanting/soul_link", XP);
    held("adapt:enchanting/xp_return", XP);
    held("adapt:excavation/grave_digger", ITEMS);
    held("adapt:herbalism/compost_cascade", ITEMS);
    held("adapt:herbalism/growth_aura", "its food cost per growth turns negative and would feed the player");
    held("adapt:herbalism/hippo", "more levels would feed more per meal");
    held("adapt:herbalism/luck", ITEMS);
    held("adapt:hunter/big_game", ITEMS);
    held("adapt:hunter/trophy_skinner", ITEMS);
    held("adapt:nether/piglin_broker", ITEMS);
    held("adapt:nether/wither_harvest", ITEMS);
    held("adapt:pickaxe/autosmelt", ITEMS);
    held("adapt:pickaxe/chisel", ITEMS);
    held("adapt:pickaxe/gem_polish", XP);
    held("adapt:pickaxe/repair_rhythm", DURABILITY);
    held("adapt:pickaxe/unbreakable_pact", DURABILITY);
    held("adapt:seaborne/deep_salvager", ITEMS);
    held("adapt:stealth/cutpurse", ITEMS);
    held("adapt:sword/machete", "its cooldown and durability cost reach zero and below");
    held("adapt:tragoul/skeletal_servant", "more levels would consume fewer bones per summon");
  }

  @TempDir
  Path data;

  private TestAdapt adapt;

  private static void held(String adaptation, String reason) {
    HELD_AT_MAX.put(adaptation, reason);
  }

  @BeforeEach
  void start() {
    adapt = TestAdapt.start(TestPlatform.builder(data).build(), new BuiltinAddon());
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void exactlyTheListedAdaptationsHoldAtTheirMaxLevel() {
    Set<String> held = new TreeSet<>();
    for (Adaptation<?> adaptation : adaptations()) {
      if (!adaptation.scalesPastMaxLevel()) {
        held.add(adaptation.getId().toString());
      }
    }

    assertThat(held).containsExactlyInAnyOrderElementsOf(HELD_AT_MAX.keySet());
  }

  @Test
  void everyAdaptationRendersSoundValuesAtTheLevelAMasterworkGivesIt() {
    int bonus = AdaptConfig.get().getMasterwork().getBonusLevels();
    assertThat(bonus).isPositive();
    List<String> unsound = new ArrayList<>();
    List<Adaptation<?>> adaptations = adaptations();
    for (Adaptation<?> adaptation : adaptations) {
      int max = adaptation.getMaxLevel();
      List<String> atMax = stats(adaptation, max);
      for (int extra : new int[]{bonus, LARGEST_BONUS}) {
        int level = adaptation.scalesPastMaxLevel() ? max + extra : max;
        List<String> raised;
        try {
          raised = stats(adaptation, level);
        } catch (RuntimeException failure) {
          unsound.add(adaptation.getId() + " at " + level + " throws " + failure);
          continue;
        }
        unsound.addAll(compare(adaptation.getId() + " at " + level, atMax, raised));
      }
    }

    assertThat(adaptations).hasSizeGreaterThan(300);
    assertThat(unsound).isEmpty();
  }

  private static List<String> compare(String where, List<String> atMax, List<String> raised) {
    List<String> unsound = new ArrayList<>();
    if (atMax.size() != raised.size()) {
      unsound.add(where + " shows " + raised.size() + " stat lines instead of " + atMax.size());
      return unsound;
    }
    for (int index = 0; index < raised.size(); index++) {
      String before = atMax.get(index);
      String after = raised.get(index);
      if (after.contains("NaN") || after.contains("Infinity") || after.contains("[missing:")) {
        unsound.add(where + ": " + after);
        continue;
      }
      List<Double> was = numbers(before);
      List<Double> is = numbers(after);
      if (was.size() != is.size()) {
        continue;
      }
      for (int value = 0; value < is.size(); value++) {
        if (was.get(value) > 0D && is.get(value) <= 0D || was.get(value) == 0D && is.get(value) < 0D) {
          unsound.add(where + ": '" + before + "' became '" + after + "'");
        }
        if (CHANCE.matcher(after).find() && after.contains("%") && is.get(value) > 100D) {
          unsound.add(where + ": chance above 100% in '" + after + "'");
        }
      }
    }
    return unsound;
  }

  private static List<Double> numbers(String line) {
    List<Double> numbers = new ArrayList<>();
    Matcher matcher = NUMBER.matcher(line.replace(",", ""));
    while (matcher.find()) {
      numbers.add(Double.parseDouble(matcher.group()));
    }
    return numbers;
  }

  private static List<String> stats(Adaptation<?> adaptation, int level) {
    StatLines lines = new StatLines();
    adaptation.addLevelStats(level, lines);
    return lines.lines().stream().map(C::stripColor).toList();
  }

  private List<Adaptation<?>> adaptations() {
    List<Adaptation<?>> adaptations = new ArrayList<>();
    for (Skill<?> skill : adapt.core().getAdaptServer().getSkillRegistry().getSkills()) {
      if (skill.getMasterworkGroups().isEmpty()) {
        adaptations.addAll(skill.getAdaptations());
      }
    }
    return adaptations;
  }
}
