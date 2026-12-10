package art.arcane.adapt.client.view;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.player.MutationResult;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.gui.MasterworkGui;
import art.arcane.adapt.engine.player.EnginePlayerProfile;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MasterworkViewsTest {
  private static final Id SWORDS = Id.adapt("swords");
  private static final Id STEALTH = Id.adapt("stealth");

  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer runtime;
  private EnginePlayerProfile profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Smith", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class, SkillStealth.class));
    runtime = adapt.join(player);
    profile = PlayerApi.directory().require(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aSkillBelowTheMutationLevelShowsWhatBlocksItAndAtTheLevelItIsOffered() {
    player.grant(MasterworkGui.PERMISSION);

    assertThat(line("adapt:swords").masterwork()).isEqualTo(MasterworkState.LEVEL_TOO_LOW);

    profile.skill(SWORDS).setLevel(AdaptConfig.get().getMutations().getRequiredSkillLevel());

    assertThat(line("adapt:swords").masterwork()).isEqualTo(MasterworkState.AVAILABLE);
  }

  @Test
  void aMasterworkedSkillShowsAsMasterworkedEvenWithoutThePermission() {
    profile.skill(SWORDS).setLevel(AdaptConfig.get().getMutations().getRequiredSkillLevel());
    player.grant(MasterworkGui.PERMISSION);
    assertThat(profile.masterwork(SWORDS).succeeded()).isTrue();
    player.deny(MasterworkGui.PERMISSION);

    assertThat(line("adapt:swords").masterwork()).isEqualTo(MasterworkState.MASTERWORKED);
    assertThat(line("adapt:stealth").masterwork()).isEqualTo(MasterworkState.HIDDEN);
  }

  @Test
  void aMutatedSkillShowsMutated() {
    player.grant(MasterworkGui.PERMISSION);
    profile.skill(SWORDS).setLevel(AdaptConfig.get().getMutations().getRequiredSkillLevel());
    profile.skill(STEALTH).setLevel(AdaptConfig.get().getMutations().getRequiredSkillLevel());
    assertThat(profile.mutate(SWORDS, STEALTH).status()).isEqualTo(MutationResult.Status.MUTATED);

    assertThat(line("adapt:swords+adapt:stealth").masterwork()).isEqualTo(MasterworkState.MUTATED);
  }

  @Test
  void aMasterworkChangesTheFingerprintAndShowsInTheDelta() {
    player.grant(MasterworkGui.PERMISSION);
    profile.skill(SWORDS).setLevel(AdaptConfig.get().getMutations().getRequiredSkillLevel());
    PlayerView before = PlayerViews.build(registry, runtime);
    long stamp = PlayerViews.fingerprint(runtime.getData());

    assertThat(profile.masterwork(SWORDS).succeeded()).isTrue();

    assertThat(PlayerViews.fingerprint(runtime.getData())).isNotEqualTo(stamp);
    PlayerDelta delta = PlayerViewDiff.diff(before, PlayerViews.build(registry, runtime));
    assertThat(delta.skills()).singleElement().satisfies((SkillLineView line) -> {
      assertThat(line.skillId()).isEqualTo("adapt:swords");
      assertThat(line.masterwork()).isEqualTo(MasterworkState.MASTERWORKED);
    });
  }

  @Test
  void theCatalogCarriesTheRulesAndEachSkillsTitleAndPerk() {
    MasterworkView masterwork = CatalogViews.build(registry, player.uuid(), List.of(), false).masterwork();

    assertThat(masterwork.requiredLevel()).isEqualTo(AdaptConfig.get().getMutations().getRequiredSkillLevel());
    assertThat(masterwork.bonusLevels()).isEqualTo(AdaptConfig.get().getMasterwork().getBonusLevels());
    assertThat(masterwork.skills()).extracting(MasterworkView.Entry::skillId).containsExactly("adapt:stealth", "adapt:swords");
    MasterworkView.Entry swords = masterwork.entry("adapt:swords");
    assertThat(swords.title()).isNotBlank().doesNotContain("§");
    assertThat(swords.perk()).isNotBlank().doesNotContain("§");
  }

  @Test
  void theBonusRaisesALearnedLevelUpToTheMaxAndLeavesAnUnlearnedOne() {
    MasterworkView masterwork = new MasterworkView(25, 2, 20, 30, List.of());

    assertThat(masterwork.boostedLevel(1, 5)).isEqualTo(3);
    assertThat(masterwork.boostedLevel(4, 5)).isEqualTo(5);
    assertThat(masterwork.boostedLevel(5, 5)).isEqualTo(5);
    assertThat(masterwork.boostedLevel(0, 5)).isZero();
  }

  private SkillLineView line(String skillId) {
    return PlayerViews.build(registry, runtime).skills().stream()
        .filter((SkillLineView line) -> line.skillId().equals(skillId)).findFirst().orElseThrow();
  }
}
