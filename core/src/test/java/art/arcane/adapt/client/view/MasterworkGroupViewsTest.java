package art.arcane.adapt.client.view;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.MasterworkGroup;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.adaptation.golemancy.GolemAnimusBinding;
import art.arcane.adapt.content.adaptation.golemancy.GolemCopperFrame;
import art.arcane.adapt.content.adaptation.golemancy.GolemFrostFrame;
import art.arcane.adapt.content.adaptation.golemancy.GolemIronFrame;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.adaptation.AdaptationLearningTransaction;
import art.arcane.adapt.engine.masterwork.MasterworkGroups;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MasterworkGroupViewsTest {
  private static final String GOLEMS = "adapt:golemancy/golems";
  private static final String COPPER = GolemCopperFrame.ID.toString();

  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer runtime;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Golemancer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillGolemancy.class));
    runtime = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    PlayerSkillLine line = runtime.getData().getSkillLine("golemancy");
    line.setXp(XP.getXpForLevel(AdaptConfig.get().getMutations().getRequiredSkillLevel()) + 1D);
    line.settleWithoutRewards();
    line.setAdaptation(adaptation(GolemAnimusBinding.ID), 1);
    line.setAdaptation(adaptation(GolemCopperFrame.ID), 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void theCatalogCarriesEachGroupWithItsCostsAndOnePowerSlot() {
    SkillView golemancy = catalog().skill(SkillGolemancy.ID.toString());

    assertThat(golemancy.masterworkGroups()).extracting((MasterworkGroupView group) -> group.entry().id())
        .containsExactly("adapt:golemancy/binding", GOLEMS, "adapt:golemancy/gathering", "adapt:golemancy/logistics", "adapt:golemancy/command");
    assertThat(golemancy.masterworkGroupNames()).isEqualTo("Binding, Golems, Gathering, Logistics, Command");
    MasterworkGroupView golems = golemancy.masterworkGroupOf(COPPER);
    assertThat(golems.entry().id()).isEqualTo(GOLEMS);
    assertThat(golems.entry().name()).isEqualTo("Golems");
    List<Adaptation<?>> members = MasterworkGroups.members(skill(), group(GOLEMS));
    assertThat(golems.members()).containsExactlyElementsOf(members.stream().map((Adaptation<?> member) -> member.getId().toString()).toList());
    assertThat(golems.entry().maxLevel()).isEqualTo(MasterworkGroups.maxLevel(members));
    List<Integer> costs = new ArrayList<>();
    for (int level = 1; level <= golems.entry().maxLevel(); level++) {
      costs.add(MasterworkGroups.costFor(members, level));
    }
    assertThat(golems.entry().knowledgeCosts()).isEqualTo(costs);
    assertThat(golems.entry().powerCosts().getFirst()).isEqualTo(1);
    assertThat(golems.entry().powerCosts().subList(1, golems.entry().powerCosts().size())).containsOnly(0);
  }

  @Test
  void aGroupsEntrySaysWhatItIsAndEachLevelGivesAHeadingPerMemberOverItsStats() {
    AdaptationView golems = catalog().adaptation(GOLEMS);

    assertThat(golems.description()).startsWith("The frost, copper and iron golems you bind.\nPerk: Apex Forms: ").doesNotContain("{");
    assertThat(golems.statLines().getFirst().stream().filter(MasterworkGroupView::heading))
        .containsExactly("Frost Frame I", "Copper Frame I", "Iron Frame I");
    assertThat(golems.statLines().get(1).stream().filter(MasterworkGroupView::heading))
        .containsExactly("Frost Frame I \u00bb II", "Copper Frame I \u00bb II", "Iron Frame I \u00bb II");
    assertThat(golems.statLines().get(1).stream().filter((String line) -> !MasterworkGroupView.heading(line))).isNotEmpty();
  }

  @Test
  void aMasterworkedPlayerSeesGroupsAsSingleEntriesInOneSlotEach() {
    assertThat(PlayerApi.directory().require(player).masterwork(SkillGolemancy.ID).succeeded()).isTrue();
    CatalogIndex catalog = catalog();
    PlayerView view = PlayerViews.build(registry, runtime);
    SkillView golemancy = catalog.skill(SkillGolemancy.ID.toString());

    assertThat(view.adaptationLevels()).containsEntry(GOLEMS, 1).containsEntry(COPPER, 1);
    assertThat(catalog.grouped(view, golemancy.id())).isTrue();
    List<String> shown = catalog.entries(view, golemancy).stream().map(AdaptationView::id).toList();
    assertThat(shown).contains(GOLEMS).doesNotContain(COPPER);
    assertThat(catalog.groups(view, golemancy.id()).stream().flatMap(List::stream).map(AdaptationView::id).toList())
        .contains(GOLEMS).doesNotContain(COPPER).doesNotHaveDuplicates();
    long learned = catalog.entries(view, golemancy).stream()
        .filter((AdaptationView entry) -> CatalogIndex.level(view, entry.id()) > 0).count();
    assertThat(CatalogIndex.powerUsed(view, golemancy)).isEqualTo((int) learned);
    assertThat(catalog.shows(view, catalog.adaptation(GOLEMS))).isTrue();
  }

  @Test
  void aPlayerWhoHasNotMasterworkedSeesEachMember() {
    CatalogIndex catalog = catalog();
    PlayerView view = PlayerViews.build(registry, runtime);
    SkillView golemancy = catalog.skill(SkillGolemancy.ID.toString());

    assertThat(view.adaptationLevels()).doesNotContainKey(GOLEMS).containsEntry(COPPER, 1);
    assertThat(catalog.grouped(view, golemancy.id())).isFalse();
    assertThat(catalog.entries(view, golemancy)).isEqualTo(golemancy.adaptations());
    assertThat(catalog.groups(view, golemancy.id()).stream().flatMap(List::stream).map(AdaptationView::id).toList())
        .contains(COPPER).doesNotContain(GOLEMS);
    assertThat(CatalogIndex.powerUsed(view, golemancy)).isEqualTo(2);
  }

  @Test
  void aGroupsRefundIsWhatItsMembersPaidAndTheServerPaysExactlyThat() {
    PlayerSkillLine line = runtime.getData().getSkillLine("golemancy");
    line.setAdaptation(adaptation(GolemFrostFrame.ID), 1);
    line.setAdaptation(adaptation(GolemIronFrame.ID), 1);
    assertThat(PlayerApi.directory().require(player).masterwork(SkillGolemancy.ID).succeeded()).isTrue();
    int paid = adaptation(GolemFrostFrame.ID).getCostFor(1) + adaptation(GolemCopperFrame.ID).getCostFor(1)
        + adaptation(GolemIronFrame.ID).getCostFor(1);
    CatalogIndex catalog = catalog();
    PlayerView view = PlayerViews.build(registry, runtime);
    AdaptationView golems = catalog.adaptation(GOLEMS);

    assertThat(view.groupRefunds()).containsEntry(GOLEMS, List.of(paid));
    assertThat(LearnRules.refund(golems, 0, 1)).isLessThan(paid);
    assertThat(LearnRules.unlearn(catalog, view, golems, 0).refund()).isEqualTo(paid);
    long before = line.getKnowledge();
    assertThat(AdaptationLearningTransaction.unlearn(adaptation(GolemCopperFrame.ID), player, 0, false))
        .isEqualTo(AdaptationLearningTransaction.Result.UNLEARNED);
    assertThat(line.getKnowledge() - before).isEqualTo(paid);
  }

  @Test
  void aGroupLearnedAfterTheMasterworkRefundsOnlyWhatItsPayerPaid() {
    assertThat(PlayerApi.directory().require(player).masterwork(SkillGolemancy.ID).succeeded()).isTrue();
    runtime.getData().getSkillLine("golemancy").giveKnowledge(1_000L);
    assertThat(AdaptationLearningTransaction.learn(adaptation(GolemCopperFrame.ID), player, 2, false))
        .isEqualTo(AdaptationLearningTransaction.Result.LEARNED);
    List<Adaptation<?>> members = MasterworkGroups.members(skill(), group(GOLEMS));

    assertThat(PlayerViews.build(registry, runtime).groupRefunds().get(GOLEMS))
        .containsExactly(adaptation(GolemCopperFrame.ID).getCostFor(1) + MasterworkGroups.costFor(members, 2),
            MasterworkGroups.costFor(members, 2));
  }

  @Test
  void aMemberOpensItsGroupsPageOnlyForAPlayerWhoLearnsTheGroupAsOne() {
    CatalogIndex catalog = catalog();

    assertThat(catalog.page(PlayerViews.build(registry, runtime), COPPER)).isEqualTo(COPPER);
    assertThat(PlayerApi.directory().require(player).masterwork(SkillGolemancy.ID).succeeded()).isTrue();
    PlayerView view = PlayerViews.build(registry, runtime);
    assertThat(catalog.page(view, COPPER)).isEqualTo(GOLEMS);
    assertThat(catalog.page(view, GOLEMS)).isEqualTo(GOLEMS);
    assertThat(catalog.page(view, GolemAnimusBinding.ID.toString())).isEqualTo("adapt:golemancy/binding");
  }

  private CatalogIndex catalog() {
    CatalogView view = CatalogViews.build(registry, player.uuid(), List.of(), false);
    return new CatalogIndex(view, Map.of());
  }

  private Skill<?> skill() {
    return registry.getSkill(SkillGolemancy.ID.toString());
  }

  private MasterworkGroup group(String id) {
    return MasterworkGroups.group(skill(), Id.tryParse(id));
  }

  private Adaptation<?> adaptation(Id id) {
    for (Adaptation<?> adaptation : skill().getAdaptations()) {
      if (adaptation.getId().equals(id)) {
        return adaptation;
      }
    }
    throw new AssertionError("No adaptation " + id);
  }
}
