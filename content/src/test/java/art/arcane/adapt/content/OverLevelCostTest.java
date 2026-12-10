package art.arcane.adapt.content;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.adaptation.agility.AgilityMarathoner;
import art.arcane.adapt.content.adaptation.agility.AgilityRollLanding;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryVillagerAtt;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingLapisReturn;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingOfferReroll;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingTomeRebinding;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismBeeShepherd;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSporeBloom;
import art.arcane.adapt.content.adaptation.nether.NetherLavaWalker;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.sword.SwordsCrimsonCyclone;
import art.arcane.adapt.content.adaptation.tragoul.TragoulHealing;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A masterwork bonus lifts an adaptation past its max level, but never makes it cheaper to use: every level-scaled
 * cost reads at least its max-level value above the max, and every saving on a cost at most its max-level value.
 */
class OverLevelCostTest {
  /** The most levels {@code masterwork.bonusLevels} can add. */
  private static final int MAX_BONUS = 10;
  private static final Pattern COST_NAME = Pattern.compile("(?i).*(cost|hunger|drain|refund|consum|spend|taken|price).*");
  /**
   * Methods with a cost-like name that are no cost: a queue drain bounded by a count, the lapis an enchanting button
   * takes (no level), and the food a stealth kill grants.
   */
  private static final Set<String> NOT_COSTS = Set.of("DiscoveryInsight.drainMovedViewers",
      "EnchantingLapisReturn.lapisCost", "StealthUmbralRecovery.getRefund");

  @TempDir
  Path data;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    adapt = TestAdapt.start(TestPlatform.builder(data).build(), new BuiltinAddon());
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  static Stream<Formula> formulas() {
    return Stream.of(
        Formula.cost(SwordsCrimsonCyclone.class, "getDurabilityCost"),
        Formula.cost(SwordsCrimsonCyclone.class, "getHungerCost"),
        Formula.cost(PickaxeQuarrySense.class, "getDurabilityCostPercent"),
        Formula.cost(NetherLavaWalker.class, "getHungerCost"),
        Formula.cost(HerbalismBeeShepherd.class, "getFoodCost"),
        Formula.cost(HerbalismSporeBloom.class, "getFoodCost"),
        Formula.cost(HerbalismSporeBloom.class, "getSporeCost"),
        Formula.cost(AgilityRollLanding.class, "getHungerPerDamage"),
        Formula.cost(EnchantingOfferReroll.class, "getLapisCost"),
        Formula.cost(EnchantingTomeRebinding.class, "getXpCost"),
        Formula.cost(DiscoveryVillagerAtt.class, "getXpTaken"),
        Formula.cost(RiftBlink.class, "getPearlDamage"),
        Formula.cost(TragoulHealing.class, "getDrainDamage"),
        Formula.cost(ChronosTimeInABottle.class, "bottle", "getGrowthLevelScale"),
        Formula.saving(AgilityMarathoner.class, "getDrainReduction"),
        Formula.saving(EnchantingLapisReturn.class, "getRefundChance"));
  }

  @ParameterizedTest
  @MethodSource("formulas")
  void anOverLevelNeverCostsLessThanTheMaxLevel(Formula formula) throws ReflectiveOperationException {
    Adaptation<?> adaptation = registered(formula.type());
    int max = adaptation.getMaxLevel();
    double atMax = formula.at(adaptation, max);

    for (int level = max + 1; level <= max + MAX_BONUS; level++) {
      double over = formula.at(adaptation, level);
      if (formula.saving()) {
        assertThat(over).as("%s at level %d against max %d", formula, level, max).isLessThanOrEqualTo(atMax);
      } else {
        assertThat(over).as("%s at level %d against max %d", formula, level, max).isGreaterThanOrEqualTo(atMax);
      }
    }
  }

  @Test
  void everyLevelScaledCostOfAnAdaptationThatActsPastItsMaxIsChecked() {
    Set<String> checked = formulas().map(Formula::toString).collect(Collectors.toSet());
    List<String> unchecked = new ArrayList<>();
    for (Skill<?> skill : adapt.core().getAdaptServer().getSkillRegistry().getSkills()) {
      for (Adaptation<?> adaptation : skill.getAdaptations()) {
        if (!adaptation.scalesPastMaxLevel()) {
          continue;
        }
        for (Method method : adaptation.getClass().getDeclaredMethods()) {
          String name = adaptation.getClass().getSimpleName() + "." + method.getName();
          if (levelScaled(method) && COST_NAME.matcher(method.getName()).matches()
              && !method.getName().contains("Cooldown") && !checked.contains(name) && !NOT_COSTS.contains(name)) {
            unchecked.add(name);
          }
        }
      }
    }

    assertThat(unchecked).isEmpty();
  }

  private static boolean levelScaled(Method method) {
    Class<?> result = method.getReturnType();
    return method.getParameterCount() == 1 && method.getParameterTypes()[0] == int.class
        && (result == int.class || result == long.class || result == double.class || result == float.class);
  }

  private Adaptation<?> registered(Class<?> type) {
    return adapt.core().getAdaptServer().getSkillRegistry().getSkills().stream()
        .flatMap((Skill<?> skill) -> skill.getAdaptations().stream())
        .filter(type::isInstance)
        .findFirst()
        .orElseThrow();
  }

  /** A level-scaled method of {@code type}, or of the object in its {@code field}; a saving falls as a cost would. */
  record Formula(Class<?> type, String field, String method, boolean saving) {
    static Formula cost(Class<?> type, String method) {
      return new Formula(type, null, method, false);
    }

    static Formula cost(Class<?> type, String field, String method) {
      return new Formula(type, field, method, false);
    }

    static Formula saving(Class<?> type, String method) {
      return new Formula(type, null, method, true);
    }

    double at(Adaptation<?> adaptation, int level) throws ReflectiveOperationException {
      Object receiver = adaptation;
      if (field != null) {
        Field holder = type.getDeclaredField(field);
        holder.setAccessible(true);
        receiver = holder.get(adaptation);
      }
      Method formula = receiver.getClass().getDeclaredMethod(method, int.class);
      formula.setAccessible(true);
      try {
        return ((Number) formula.invoke(receiver, level)).doubleValue();
      } catch (InvocationTargetException failure) {
        throw new AssertionError(this + " threw at level " + level, failure.getCause());
      }
    }

    @Override
    public String toString() {
      return type.getSimpleName() + "." + method;
    }
  }
}
