package art.arcane.adapt.engine.mutation.upgrade;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.content.adaptation.chronos.ChronosAccelerate;
import art.arcane.adapt.content.adaptation.chronos.ChronosOvertime;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.adaptation.AdaptationUsage;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.format.C;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReplacedOriginalsTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Keeper", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class, SkillHunter.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    platform.scheduler().advance(200);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void anOriginalIsLearnedAsItselfUntilItsLineIsMutatedThenAsTheUpgradeThatReplacesIt() {
    Adaptation<?> bottle = registry.getAdaptation(ChronosTimeInABottle.ID);
    assertThat(Lending.learnableName(bottle, profile.getData())).isEqualTo(name(ChronosTimeInABottle.ID));

    mutate();

    assertThat(Lending.learnable(bottle, profile.getData())).containsExactly(registry.getAdaptation(TimeLord.ID));
    assertThat(Lending.learnableName(bottle, profile.getData())).isEqualTo(name(TimeLord.ID));
    assertThat(Lending.learnableName(registry.getAdaptation(TimeLord.ID), profile.getData())).isEqualTo(name(TimeLord.ID));
  }

  @Test
  void anUpgradeNamesTheOriginalsItReplacesInItsSkillsOrder() {
    SkillUpgrade<?> timeLord = (SkillUpgrade<?>) registry.getAdaptation(TimeLord.ID);

    assertThat(Lending.replacedNames(timeLord)).containsExactlyInAnyOrder(name(ChronosTimeInABottle.ID),
        name(ChronosAccelerate.ID), name(ChronosOvertime.ID));
  }

  @Test
  void aPairAbilityNamesWhatItNeedsAndMarksItMetOnceLearned() {
    mutate();
    MutationAdaptation slowBlood = ability(List.of(StalkersTrail.ID, FrozenMoment.ID));

    assertThat(PairNeeds.of(slowBlood, player, profile.getData()))
        .extracting(PairNeeds.Need::met).containsOnly(false);
    assertThat(slowBlood.getSignature().requirementsMet(player)).isFalse();

    profile.getData().getSkillLine("hunter").setAdaptation(registry.getAdaptation(StalkersTrail.ID), 1);
    profile.getData().getSkillLine("chronos").setAdaptation(registry.getAdaptation(FrozenMoment.ID), 1);

    assertThat(PairNeeds.of(slowBlood, player, profile.getData()))
        .extracting(PairNeeds.Need::name).containsExactly(name(StalkersTrail.ID), name(FrozenMoment.ID));
    assertThat(PairNeeds.of(slowBlood, player, profile.getData()))
        .extracting(PairNeeds.Need::met).containsOnly(true);
    assertThat(slowBlood.getSignature().requirementsMet(player)).isTrue();
    assertThat(PairNeeds.lore(slowBlood, player, profile.getData())).allMatch((String line) -> line.startsWith(C.GREEN.toString()));
  }

  @Test
  void aDisabledOriginalStillWorksThroughTheLevelAnEnabledUpgradeLendsIt() {
    mutate();
    Adaptation<?> bottle = registry.getAdaptation(ChronosTimeInABottle.ID);
    ((AdaptationConfig) bottle.getConfig()).enabled = false;
    try {
      assertThat(Signature.works(ChronosTimeInABottle.ID, player)).isFalse();

      profile.getData().getSkillLine("chronos").setAdaptation(registry.getAdaptation(TimeLord.ID), 1);

      assertThat(Signature.works(ChronosTimeInABottle.ID, player)).isTrue();
    } finally {
      ((AdaptationConfig) bottle.getConfig()).enabled = true;
    }
  }

  @Test
  void anUpgradeShowsTheUsageOfEachOriginalItReplaces() {
    int checked = 0;
    for (SkillUpgrade<?> upgrade : List.of((SkillUpgrade<?>) registry.getAdaptation(SecondChance.ID),
        (SkillUpgrade<?>) registry.getAdaptation(StalkersTrail.ID))) {
      List<String> shown = List.of(AdaptationUsage.shown(upgrade).split("\n"));
      for (Adaptation<?> original : upgrade.getSkill().getAdaptations()) {
        if (upgrade.isSource(original) && original.getUsage() != null && !original.getUsage().isBlank()) {
          assertThat(shown).contains(C.stripColor(original.getDisplayName()) + ": " + original.getUsage().trim());
          checked++;
        }
      }
    }
    assertThat(checked).isPositive();
  }

  @Test
  void anUpgradeWithItsOwnUsageStillShowsTheUsageOfEachOriginalItReplaces() {
    SkillUpgrade<?> timeLord = (SkillUpgrade<?>) registry.getAdaptation(TimeLord.ID);
    assertThat(timeLord.getUsage()).isNotBlank();
    List<String> shown = List.of(AdaptationUsage.shown(timeLord).split("\n"));

    assertThat(shown.get(0)).isEqualTo(timeLord.getUsage().trim());
    int checked = 0;
    for (Adaptation<?> original : timeLord.getSkill().getAdaptations()) {
      if (timeLord.isSource(original) && original.getUsage() != null && !original.getUsage().isBlank()) {
        assertThat(shown).contains(C.stripColor(original.getDisplayName()) + ": " + original.getUsage().trim());
        checked++;
      }
    }
    assertThat(checked).isPositive();
  }

  @Test
  void anUnpaidOverchargeTellsThePlayerOnceInAWhile() {
    FuelLines.forget(player.uuid());

    assertThat(FuelLines.unpaid(player, registry.getSkill(SkillHunter.ID))).isTrue();
    assertThat(FuelLines.unpaid(player, registry.getSkill(SkillHunter.ID))).isFalse();
    FuelLines.forget(player.uuid());
    assertThat(FuelLines.unpaid(player, registry.getSkill(SkillHunter.ID))).isTrue();
  }

  private MutationAdaptation ability(List<Id> required) {
    for (SkillPair pair : List.of(new SkillPair(SkillHunter.ID, SkillChronos.ID), new SkillPair(SkillChronos.ID, SkillHunter.ID))) {
      for (Adaptation<?> adaptation : registry.getMutatedSkill(pair).getMutationAdaptations()) {
        if (adaptation instanceof MutationAdaptation mutated && mutated.getSignature().getRequired().equals(required)) {
          return mutated;
        }
      }
    }
    throw new AssertionError("no ability requires " + required);
  }

  private String name(Id id) {
    return C.stripColor(registry.getAdaptation(id).getDisplayName());
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("chronos", "hunter")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill(Id.adapt("chronos")),
        registry.getSkill(SkillHunter.ID), "Keeper")).isEqualTo(SkillMutations.Result.MUTATED);
  }
}
