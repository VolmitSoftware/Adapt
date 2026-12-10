package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.golem.GolemGroupPerks;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GolemancyMasteriesTest {
  @TempDir
  Path data;

  private AdaptPlayer runtime;
  private TestAdapt adapt;
  private PlayerProfile profile;
  private Skill<?> skill;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer player = platform.player("Golemancer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillGolemancy.class));
    runtime = adapt.join(player);
    profile = AdaptApi.players().require(player);
    profile.skill(SkillGolemancy.ID).setLevel(100);
    skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("golemancy");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void golemancyDeclaresFiveInheritedMasteriesThenBodyguardsAndACapstone() {
    assertThat(skill.getMasteries()).extracting(Mastery::id).containsExactly(GolemGroupPerks.BINDING, GolemGroupPerks.GOLEMS,
        GolemGroupPerks.GATHERING, GolemGroupPerks.LOGISTICS, GolemGroupPerks.COMMAND, Bodyguards.ID);
    assertThat(skill.getMasteries()).filteredOn(Mastery::inherited).hasSize(5).noneMatch((Mastery mastery) -> mastery.id().equals(Bodyguards.ID));
    assertThat(Masteries.hasCapstone(skill)).isTrue();
  }

  @Test
  void aMasteryIsRefusedBeforeTheMasterworkThenWithoutTheKnowledgeAndBoughtOnce() {
    Mastery binding = Masteries.group(skill, GolemGroupPerks.BINDING);
    line().setKnowledge(19L);
    assertThat(Masteries.buy(data(), skill, binding)).isEqualTo(Masteries.Purchase.NOT_MASTERWORKED);

    masterwork();
    assertThat(Masteries.buy(data(), skill, binding)).isEqualTo(Masteries.Purchase.KNOWLEDGE_MISSING);
    line().setKnowledge(25L);
    assertThat(Masteries.buy(data(), skill, binding)).isEqualTo(Masteries.Purchase.BOUGHT);

    assertThat(line().getKnowledge()).isEqualTo(5L);
    assertThat(Masteries.buy(data(), skill, binding)).isEqualTo(Masteries.Purchase.ALREADY_BOUGHT);
  }

  @Test
  void theMembersOfABoughtMasteryShareOnePowerSlotAndTheSecondCostsNone() {
    masterwork();
    set(GolemAnimusBinding.ID, 1);
    Adaptation<?> weaving = adaptation(GolemNodeWeaving.ID);
    assertThat(Masteries.powerCost(data(), weaving, 1, 0)).isEqualTo(weaving.getPowerCostFor(1, 0));
    set(GolemNodeWeaving.ID, 1);
    assertThat(data().getUsedPower()).isEqualTo(2);

    line().setKnowledge(20L);
    assertThat(Masteries.buy(data(), skill, Masteries.group(skill, GolemGroupPerks.BINDING))).isEqualTo(Masteries.Purchase.BOUGHT);

    assertThat(data().getUsedPower()).isEqualTo(1);
    set(GolemNodeWeaving.ID, 0);
    assertThat(Masteries.powerCost(data(), weaving, 1, 0)).isZero();
  }

  @Test
  void anUnmasterworkTakesTheMasteriesBackAndReturnsWhatWasPaid() {
    masterwork();
    line().setKnowledge(45L);
    assertThat(Masteries.buy(data(), skill, Masteries.group(skill, GolemGroupPerks.BINDING))).isEqualTo(Masteries.Purchase.BOUGHT);
    assertThat(Masteries.buy(data(), skill, Masteries.group(skill, GolemGroupPerks.GOLEMS))).isEqualTo(Masteries.Purchase.BOUGHT);

    assertThat(SkillMasterworks.unmasterwork(data(), SkillGolemancy.ID)).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);

    assertThat(line().getKnowledge()).isEqualTo(45L);
    assertThat(data().hasMastery(GolemGroupPerks.BINDING)).isFalse();
  }

  @Test
  void dataSavedBeforeMasteriesWereBoughtKeepsEveryInheritedGolemancyMasteryForFree() {
    masterwork();
    set(GolemAnimusBinding.ID, 2);
    line().setKnowledge(7L);
    JsonObject saved = JsonParser.parseString(data().toJson(true)).getAsJsonObject();
    saved.remove("masteries");
    saved.remove("capstones");

    PlayerData loaded = PlayerData.fromJson(saved.toString());

    assertThat(skill.getMasteries()).allMatch((Mastery mastery) -> loaded.hasMastery(mastery.id()) == mastery.inherited());
    assertThat(loaded.getSkillLine("golemancy").getKnowledge()).isEqualTo(7L);
    assertThat(loaded.getSkillLine("golemancy").getAdaptationLevel(GolemAnimusBinding.ID.toString())).isEqualTo(2);
  }

  @Test
  void inheritedMasteriesCostNothingSoUndoingTheMasterworkReturnsNoKnowledge() {
    masterwork();
    line().setKnowledge(7L);
    JsonObject saved = JsonParser.parseString(data().toJson(true)).getAsJsonObject();
    saved.remove("masteries");
    PlayerData loaded = PlayerData.fromJson(saved.toString());

    assertThat(SkillMasterworks.unmasterwork(loaded, SkillGolemancy.ID)).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);

    assertThat(loaded.getSkillLine("golemancy").getKnowledge()).isEqualTo(7L);
    assertThat(skill.getMasteries()).noneMatch((Mastery mastery) -> loaded.hasMastery(mastery.id()));
  }

  @Test
  void dataSavedBeforeMasteriesInheritsNoneWithoutTheGolemancyMasterwork() {
    set(GolemAnimusBinding.ID, 1);
    JsonObject saved = JsonParser.parseString(data().toJson(true)).getAsJsonObject();
    saved.remove("masteries");

    PlayerData loaded = PlayerData.fromJson(saved.toString());

    assertThat(skill.getMasteries()).noneMatch((Mastery mastery) -> loaded.hasMastery(mastery.id()));
  }

  @Test
  void dataSavedWithMasteriesLoadsOnlyWhatWasBought() {
    masterwork();
    line().setKnowledge(20L);
    assertThat(Masteries.buy(data(), skill, Masteries.group(skill, GolemGroupPerks.COMMAND))).isEqualTo(Masteries.Purchase.BOUGHT);

    PlayerData loaded = PlayerData.fromJson(data().toJson(true));

    assertThat(loaded.hasMastery(GolemGroupPerks.COMMAND)).isTrue();
    assertThat(loaded.hasMastery(GolemGroupPerks.BINDING)).isFalse();
  }

  private void masterwork() {
    assertThat(profile.masterwork(SkillGolemancy.ID).succeeded()).isTrue();
  }

  private PlayerData data() {
    return runtime.getData();
  }

  private void set(Id id, int level) {
    line().setAdaptation(adaptation(id), level);
  }

  private PlayerSkillLine line() {
    return data().getSkillLine("golemancy");
  }

  private Adaptation<?> adaptation(Id id) {
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation.getId().equals(id)) {
        return adaptation;
      }
    }
    throw new AssertionError("No adaptation " + id);
  }
}
