package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.client.view.CatalogViews;
import art.arcane.adapt.client.view.MasterworkGains;
import art.arcane.adapt.client.view.MasteryView;
import art.arcane.adapt.client.view.SkillView;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.MasterworkSummary;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.support.PlatformSupport;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeGameContent;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Masteries the running server cannot make work are neither listed, sold nor counted toward the capstone. */
class KineticsMasteryAvailabilityTest {
  @TempDir
  Path data;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> kinetics;

  @AfterEach
  void stop() {
    if (adapt != null) {
      adapt.close();
      assertThat(adapt.handlerFailures()).isEmpty();
    }
    PlatformSupport.reset();
  }

  @Test
  void masteriesLeftWithOneMemberAreNotOfferedWhereSpearsDoNotExist() {
    start(FakeGameContent.v1_21_1());

    assertThat(Masteries.offered(kinetics)).extracting((Mastery mastery) -> mastery.id()).containsExactly(Skyfall.ID);
  }

  @Test
  void everyMasteryIsOfferedWhereSpearsExist() {
    start(FakeGameContent.v26_3());

    assertThat(Masteries.offered(kinetics)).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(Skyfall.ID, Pikeman.ID, Charger.ID);
  }

  @Test
  void aMasteryWhoseCarrierIsDisabledIsNotOffered() {
    start(FakeGameContent.v26_3());
    Adaptation<?> impalePin = kinetics.getAdaptations().stream()
        .filter((Adaptation<?> adaptation) -> adaptation.getId().equals(KineticsImpalePin.ID)).findFirst().orElseThrow();
    ((AdaptationConfig) impalePin.getConfig()).enabled = false;

    assertThat(Masteries.offered(kinetics)).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(Skyfall.ID, Charger.ID);
  }

  @Test
  void aCarrierMustBeAMember() {
    start(FakeGameContent.v26_3());
    Mastery pikeman = Masteries.group(kinetics, Pikeman.ID);

    assertThatThrownBy(() -> new Mastery(pikeman.id(), pikeman.label(), pikeman.members(), List.of(KineticsChargeLance.ID),
        pikeman.voice(), false)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void theMasterworkPageListsNoSpearMasteryWhereSpearsDoNotExist() {
    start(FakeGameContent.v1_21_1());

    assertThat(MasterworkSummary.of(kinetics, profile.getData()).masteries())
        .extracting((MasterworkGains.Mastery mastery) -> mastery.id())
        .containsExactly(Skyfall.ID.toString());
  }

  @Test
  void theClientCatalogListsNoSpearMasteryWhereSpearsDoNotExist() {
    start(FakeGameContent.v1_21_1());
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();

    SkillView view = CatalogViews.build(registry, profile.getData().ownerPlayer().uuid(), List.of(), false).skills().stream()
        .filter((SkillView skill) -> skill.masteries().stream().anyMatch((MasteryView mastery) -> mastery.id().equals(Skyfall.ID.toString())))
        .findFirst().orElseThrow();

    assertThat(view.masteries()).extracting(MasteryView::id).containsExactly(Skyfall.ID.toString());
  }

  @Test
  void aSpearMasteryCannotBeBoughtWhereSpearsDoNotExist() {
    start(FakeGameContent.v1_21_1());

    assertThat(Masteries.buy(profile.getData(), kinetics, Masteries.group(kinetics, Pikeman.ID)))
        .isEqualTo(Masteries.Purchase.UNAVAILABLE);
    assertThat(profile.getData().hasMastery(Pikeman.ID)).isFalse();
  }

  @Test
  void theCapstoneNeedsOnlyTheOfferedMasteriesWhereSpearsDoNotExist() {
    start(FakeGameContent.v1_21_1());
    buy(Skyfall.ID);

    assertThat(Masteries.buyCapstone(profile.getData(), kinetics)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  @Test
  void theCapstoneStillNeedsTheSpearMasteriesWhereSpearsExist() {
    start(FakeGameContent.v26_3());
    buy(Skyfall.ID);

    assertThat(Masteries.buyCapstone(profile.getData(), kinetics)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
  }

  private void start(FakeGameContent game) {
    TestPlatform platform = TestPlatform.builder(data).build();
    platform.host().runGame(game);
    adapt = TestAdapt.start(platform, List.of(SkillKinetics.class));
    profile = adapt.join(platform.player("Lancer", 0.5D, 61D, 0.5D));
    kinetics = adapt.core().getAdaptServer().getSkillRegistry().getSkill("kinetics");
    PlayerSkillLine line = profile.getData().getSkillLine("kinetics");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), kinetics)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(5000L);
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), kinetics, Masteries.group(kinetics, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }
}
