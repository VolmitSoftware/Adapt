package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.command.CommandContext;
import art.arcane.adapt.command.CommandSet;
import art.arcane.adapt.command.CommandSource;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.adaptation.AdaptationLearningTransaction;
import art.arcane.adapt.engine.adaptation.AdaptationLevelActions;
import art.arcane.adapt.engine.masterwork.MasterworkGroups;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.format.C;
import art.arcane.adapt.util.director.context.AdaptationListingHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class GolemancyMasterworkGroupsTest {
  private static final long PURSE = 10_000L;

  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer runtime;
  private PlayerProfile profile;
  private Skill<?> skill;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Golemancer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillGolemancy.class));
    runtime = adapt.join(player);
    profile = AdaptApi.players().require(player);
    profile.skill(SkillGolemancy.ID).setLevel(100);
    runtime.getData().setRegionPowerBonus(100);
    skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("golemancy");
    line().giveKnowledge(PURSE);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void golemancyDeclaresFiveGroupsAndLeavesFourAdaptationsAlone() {
    assertThat(skill.getMasterworkGroups()).extracting(group -> group.id().toString()).containsExactly(
        "adapt:golemancy/binding", "adapt:golemancy/golems", "adapt:golemancy/gathering", "adapt:golemancy/logistics",
        "adapt:golemancy/command");
    assertThat(MasterworkGroups.groupOf(skill, GolemBoneFrame.ID)).isNull();
    assertThat(MasterworkGroups.groupOf(skill, GolemGuardianCore.ID)).isNull();
    assertThat(MasterworkGroups.groupOf(skill, GolemRunicAugments.ID)).isNull();
    assertThat(MasterworkGroups.groupOf(skill, GolemMasterwork.ID)).isNull();
  }

  @Test
  void eachGroupSoundsLikeWhatItDoes() {
    assertThat(skill.getMasterworkGroups()).extracting(group -> group.id().path() + "=" + group.voice().sound().path()).containsExactly(
        "golemancy/binding=block.respawn_anchor.charge", "golemancy/golems=entity.iron_golem.repair",
        "golemancy/gathering=block.composter.ready", "golemancy/logistics=block.barrel.close",
        "golemancy/command=block.beacon.power_select");
    assertThat(skill.getMasterworkGroups()).extracting(group -> group.voice().key()).doesNotHaveDuplicates();
  }

  @Test
  void aMasterworkStartsEachGroupAtItsHighestLearnedLevelWithoutChargingOrRefunding() {
    set(GolemIronFrame.ID, 3);
    set(GolemCopperFrame.ID, 1);
    long knowledge = line().getKnowledge();

    masterwork();

    assertThat(level(GolemIronFrame.ID)).isEqualTo(3);
    assertThat(level(GolemCopperFrame.ID)).isEqualTo(3);
    assertThat(level(GolemFrostFrame.ID)).isEqualTo(3);
    assertThat(line().getKnowledge()).isEqualTo(knowledge);
  }

  @Test
  void raisedMembersRefundNothingSoUnlearningAGroupGivesBackOnlyWhatWasPaid() {
    set(GolemIronFrame.ID, 3);
    line().markGrantedLevels(adaptation(GolemIronFrame.ID), 0, 3, false);
    long paid = adaptation(GolemIronFrame.ID).getCostFor(3, 0);
    masterwork();
    long knowledge = line().getKnowledge();

    assertThat(AdaptationLearningTransaction.unlearn(adaptation(GolemFrostFrame.ID), player, 0, false))
        .isEqualTo(AdaptationLearningTransaction.Result.UNLEARNED);

    assertThat(level(GolemIronFrame.ID)).isZero();
    assertThat(level(GolemCopperFrame.ID)).isZero();
    assertThat(level(GolemFrostFrame.ID)).isZero();
    assertThat(line().getKnowledge() - knowledge).isEqualTo(paid);
  }

  @Test
  void aMemberActsAtTheLowerOfTheGroupLevelAndItsOwnMax() {
    set(GolemAnimusBinding.ID, 5);
    set(GolemOverseer.ID, 4);
    masterwork();

    assertThat(level(GolemStasis.ID)).isEqualTo(3);
    assertThat(level(GolemMending.ID)).isEqualTo(4);

    learn(GolemStasis.ID, 5);

    assertThat(level(GolemOverseer.ID)).isEqualTo(5);
    assertThat(level(GolemMending.ID)).isEqualTo(5);
    assertThat(level(GolemStasis.ID)).isEqualTo(3);
  }

  @Test
  void aGroupLevelCostsWhatItsDearestMemberChargesForIt() {
    set(GolemAnimusBinding.ID, 5);
    masterwork();
    long knowledge = line().getKnowledge();
    int dearest = Math.max(adaptation(GolemStasis.ID).getCostFor(1), adaptation(GolemOverseer.ID).getCostFor(1));

    assertThat(learn(GolemOverseer.ID, 1)).isEqualTo(AdaptationLearningTransaction.Result.LEARNED);

    assertThat(knowledge - line().getKnowledge()).isEqualTo(dearest);
    assertThat(level(GolemOverseer.ID)).isEqualTo(1);
    assertThat(level(GolemMending.ID)).isEqualTo(1);
    assertThat(level(GolemStasis.ID)).isEqualTo(1);
  }

  @Test
  void requirementsAreMetByTheGroupThatHoldsTheRequiredAdaptation() {
    masterwork();
    learn(GolemNodeWeaving.ID, 1);

    assertThat(level(GolemAnimusBinding.ID)).isEqualTo(1);
    assertThat(learn(GolemGathererCore.ID, 1)).isEqualTo(AdaptationLearningTransaction.Result.REQUIREMENTS_MISSING);
    assertThat(level(GolemSorterCore.ID)).isZero();

    learn(GolemFrostFrame.ID, 1);

    assertThat(learn(GolemGathererCore.ID, 1)).isEqualTo(AdaptationLearningTransaction.Result.LEARNED);
    assertThat(level(GolemSorterCore.ID)).isEqualTo(1);
  }

  @Test
  void theCommandNamesTheRequirementAnotherGroupMemberLacks() {
    set(GolemAnimusBinding.ID, 1);
    masterwork();
    Console console = new Console();
    CommandContext.touch(console);
    try {
      new CommandSet().adaptation(new AdaptationListingHandler.AdaptationProvider(GolemMending.ID.toString()), 1, false, player);
    } finally {
      CommandContext.remove();
    }

    assertThat(level(GolemMending.ID)).isZero();
    assertThat(console.messages.getLast()).contains("Golemancer needs Animus Binding Lv 2 before learning " + GolemMending.ID + ".");
  }

  @Test
  void theScreensNameTheRequirementAnotherGroupMemberLacks() {
    set(GolemAnimusBinding.ID, 1);
    masterwork();

    AdaptationLevelActions.Outcome outcome = AdaptationLevelActions.learn(adaptation(GolemMending.ID), player, 1);

    assertThat(outcome.result()).isEqualTo(AdaptationLearningTransaction.Result.REQUIREMENTS_MISSING);
    assertThat(outcome.message()).contains("Learn Animus Binding Lv 2 before learning");
    assertThat(level(GolemMending.ID)).isZero();
  }

  @Test
  void aGroupTakesOnePowerSlotAndAMasterworkRecountsPower() {
    set(GolemAnimusBinding.ID, 1);
    set(GolemFrostFrame.ID, 1);
    set(GolemCopperFrame.ID, 1);
    set(GolemIronFrame.ID, 1);
    assertThat(runtime.getData().getUsedPower()).isEqualTo(4);

    masterwork();

    assertThat(runtime.getData().getUsedPower()).isEqualTo(2);
    assertThat(level(GolemNodeWeaving.ID)).isEqualTo(1);
  }

  @Test
  void anUnmasterworkTakesBackTheLevelsTheGroupsGaveAndCountsPowerPerAdaptationAgain() {
    set(GolemAnimusBinding.ID, 2);
    set(GolemIronFrame.ID, 2);
    long knowledge = line().getKnowledge();
    masterwork();
    assertThat(level(GolemFrostFrame.ID)).isEqualTo(2);

    assertThat(profile.unmasterwork(SkillGolemancy.ID).succeeded()).isTrue();

    assertThat(level(GolemAnimusBinding.ID)).isEqualTo(2);
    assertThat(level(GolemNodeWeaving.ID)).isZero();
    assertThat(level(GolemFrostFrame.ID)).isZero();
    assertThat(level(GolemCopperFrame.ID)).isZero();
    assertThat(level(GolemIronFrame.ID)).isEqualTo(2);
    assertThat(line().getKnowledge()).isEqualTo(knowledge);
    assertThat(runtime.getData().getUsedPower()).isEqualTo(2);
  }

  @Test
  void aGroupLevelBoughtWhileMasterworkedIsRefundedAndItsMembersFallBack() {
    set(GolemAnimusBinding.ID, 5);
    long before = line().getKnowledge();
    masterwork();
    assertThat(learn(GolemOverseer.ID, 1)).isEqualTo(AdaptationLearningTransaction.Result.LEARNED);
    assertThat(line().getKnowledge()).isLessThan(before);

    assertThat(profile.unmasterwork(SkillGolemancy.ID).succeeded()).isTrue();

    long kept = 0L;
    for (Id member : List.of(GolemOverseer.ID, GolemMending.ID, GolemStasis.ID)) {
      for (int level = 1; level <= level(member); level++) {
        kept += adaptation(member).getCostFor(level);
      }
    }
    assertThat(List.of(level(GolemOverseer.ID), level(GolemMending.ID), level(GolemStasis.ID))).filteredOn((Integer level) -> level > 0)
        .hasSizeLessThanOrEqualTo(1);
    assertThat(before - line().getKnowledge()).isEqualTo(kept);
    assertThat(level(GolemAnimusBinding.ID)).isEqualTo(5);
  }

  @Test
  void golemancyGetsNoMasterworkBonusLevels() {
    set(GolemIronFrame.ID, 2);
    masterwork();

    assertThat(SkillMasterworks.bonusLevels(runtime.getData(), adaptation(GolemIronFrame.ID))).isZero();
    assertThat(adaptation(GolemIronFrame.ID).getActiveLevel(player)).isEqualTo(2);
  }

  @Test
  void withoutAMasterworkEachAdaptationIsLearnedAndPaidAlone() {
    set(GolemAnimusBinding.ID, 1);
    int used = runtime.getData().getUsedPower();
    long knowledge = line().getKnowledge();

    assertThat(learn(GolemFrostFrame.ID, 2)).isEqualTo(AdaptationLearningTransaction.Result.LEARNED);

    assertThat(knowledge - line().getKnowledge()).isEqualTo(adaptation(GolemFrostFrame.ID).getCostFor(2, 0));
    assertThat(level(GolemCopperFrame.ID)).isZero();
    assertThat(level(GolemIronFrame.ID)).isZero();
    assertThat(runtime.getData().getUsedPower()).isEqualTo(used + 1);
  }

  private void masterwork() {
    assertThat(profile.masterwork(SkillGolemancy.ID).succeeded()).isTrue();
  }

  private AdaptationLearningTransaction.Result learn(Id id, int level) {
    return AdaptationLearningTransaction.learn(adaptation(id), player, level, false);
  }

  private void set(Id id, int level) {
    line().setAdaptation(adaptation(id), level);
  }

  private int level(Id id) {
    return line().getAdaptationLevel(id.toString());
  }

  private PlayerSkillLine line() {
    return runtime.getData().getSkillLine("golemancy");
  }

  private Adaptation<?> adaptation(Id id) {
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation.getId().equals(id)) {
        return adaptation;
      }
    }
    throw new AssertionError("No adaptation " + id);
  }

  private static final class Console implements CommandSource {
    private final List<String> messages = new ArrayList<>();

    @Override
    public String name() {
      return "Console";
    }

    @Override
    public Optional<PlayerRef> player() {
      return Optional.empty();
    }

    @Override
    public boolean hasPermission(String node) {
      return true;
    }

    @Override
    public boolean isOp() {
      return true;
    }

    @Override
    public void sendSection(String sectionText) {
      messages.add(C.stripColor(sectionText));
    }

    @Override
    public void sendLiteral(String plainText) {
      messages.add(plainText);
    }

    @Override
    public void sendMarkup(String markup) {
      messages.add(C.stripColor(markup));
    }
  }
}
