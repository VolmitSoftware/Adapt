package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.client.view.CatalogViews;
import art.arcane.adapt.client.view.MasterworkGains;
import art.arcane.adapt.client.view.MasteryView;
import art.arcane.adapt.client.view.SkillView;
import art.arcane.adapt.content.golem.GolemGroupPerks;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.MasterworkSummary;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.support.PlatformSupport;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.testkit.FakeGameContent;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Logistics needs the Sorter Core, so it is neither listed nor sold where copper golems do not exist. */
class GolemancyMasteryAvailabilityTest {
  @TempDir
  Path data;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> golemancy;

  @AfterEach
  void stop() {
    if (adapt != null) {
      adapt.close();
      assertThat(adapt.handlerFailures()).isEmpty();
    }
    PlatformSupport.reset();
  }

  @Test
  void logisticsIsNotOfferedOn1211() {
    start(FakeGameContent.v1_21_1());

    assertThat(Masteries.offered(golemancy)).extracting((Mastery mastery) -> mastery.id())
        .contains(GolemGroupPerks.BINDING).doesNotContain(GolemGroupPerks.LOGISTICS);
  }

  @Test
  void logisticsIsNotOfferedOn1201() {
    start(FakeGameContent.v1_20_1());

    assertThat(Masteries.offered(golemancy)).extracting((Mastery mastery) -> mastery.id())
        .contains(GolemGroupPerks.BINDING).doesNotContain(GolemGroupPerks.LOGISTICS);
  }

  @Test
  void logisticsIsOfferedWhereCopperGolemsExist() {
    start(FakeGameContent.v26_3());

    assertThat(Masteries.offered(golemancy)).extracting((Mastery mastery) -> mastery.id())
        .contains(GolemGroupPerks.LOGISTICS);
  }

  @Test
  void logisticsCannotBeBoughtOn1211() {
    start(FakeGameContent.v1_21_1());

    assertUnavailable();
  }

  @Test
  void logisticsCannotBeBoughtOn1201() {
    start(FakeGameContent.v1_20_1());

    assertUnavailable();
  }

  @Test
  void theMasterworkPageOmitsLogisticsOn1211() {
    start(FakeGameContent.v1_21_1());

    assertSummaryOmitsLogistics();
  }

  @Test
  void theMasterworkPageOmitsLogisticsOn1201() {
    start(FakeGameContent.v1_20_1());

    assertSummaryOmitsLogistics();
  }

  @Test
  void theClientCatalogOmitsLogisticsOn1211() {
    start(FakeGameContent.v1_21_1());

    assertCatalogOmitsLogistics();
  }

  @Test
  void theClientCatalogOmitsLogisticsOn1201() {
    start(FakeGameContent.v1_20_1());

    assertCatalogOmitsLogistics();
  }

  private void assertUnavailable() {
    assertThat(Masteries.buy(profile.getData(), golemancy, Masteries.group(golemancy, GolemGroupPerks.LOGISTICS)))
        .isEqualTo(Masteries.Purchase.UNAVAILABLE);
    assertThat(profile.getData().hasMastery(GolemGroupPerks.LOGISTICS)).isFalse();
  }

  private void assertSummaryOmitsLogistics() {
    assertThat(MasterworkSummary.of(golemancy, profile.getData()).masteries())
        .extracting((MasterworkGains.Mastery mastery) -> mastery.id())
        .contains(GolemGroupPerks.BINDING.toString()).doesNotContain(GolemGroupPerks.LOGISTICS.toString());
  }

  private void assertCatalogOmitsLogistics() {
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    SkillView view = CatalogViews.build(registry, profile.getData().ownerPlayer().uuid(), List.of(), false).skills().stream()
        .filter((SkillView skill) -> skill.masteries().stream()
            .anyMatch((MasteryView mastery) -> mastery.id().equals(GolemGroupPerks.BINDING.toString())))
        .findFirst().orElseThrow();

    assertThat(view.masteries()).extracting(MasteryView::id).doesNotContain(GolemGroupPerks.LOGISTICS.toString());
  }

  private void start(FakeGameContent game) {
    TestPlatform platform = TestPlatform.builder(data).build();
    platform.host().runGame(game);
    adapt = TestAdapt.start(platform, List.of(SkillGolemancy.class));
    profile = adapt.join(platform.player("Golemancer", 0.5D, 61D, 0.5D));
    golemancy = adapt.core().getAdaptServer().getSkillRegistry().getSkill("golemancy");
    PlayerSkillLine line = profile.getData().getSkillLine("golemancy");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), golemancy)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(5000L);
  }
}
