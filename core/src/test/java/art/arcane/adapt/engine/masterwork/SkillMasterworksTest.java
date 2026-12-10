package art.arcane.adapt.engine.masterwork;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.event.SkillMasterworkEvent;
import art.arcane.adapt.api.event.SkillUnmasterworkEvent;
import art.arcane.adapt.api.player.MasterworkResult;
import art.arcane.adapt.api.player.MutationResult;
import art.arcane.adapt.client.view.MutationCandidate;
import art.arcane.adapt.client.view.MutationSpreadView;
import art.arcane.adapt.client.view.MutationSpreadViews;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.gui.MasterworkGui;
import art.arcane.adapt.engine.mutation.MutationOffers;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.player.EngineMasterworkResult;
import art.arcane.adapt.engine.player.EnginePlayerProfile;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.engine.world.AdaptDebugMode;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.mutation.sound.MutationSoundPlayer;
import art.arcane.adapt.engine.mutation.sound.SoundStage;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.format.C;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

class SkillMasterworksTest {
  private static final Id SWORDS = Id.adapt("swords");
  private static final Id STEALTH = Id.adapt("stealth");
  private static final Id AXES = Id.adapt("axes");

  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer runtime;
  private EnginePlayerProfile profile;
  private SkillRegistry registry;
  private final List<AdaptEvent> events = new ArrayList<>();

  private TestPlatform platform;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Smith", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class, SkillStealth.class, SkillAxes.class));
    runtime = adapt.join(player);
    profile = PlayerApi.directory().require(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    AdaptDebugMode.setActive(player.uuid(), false);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aSkillAtTheMutationLevelCanBeMasterworkedOnceAndKeepsItsAdaptations() {
    int required = AdaptConfig.get().getMutations().getRequiredSkillLevel();
    profile.skill(SWORDS).setLevel(required - 1);

    assertThat(profile.masterwork(SWORDS).status()).isEqualTo(MasterworkResult.Status.LEVEL_TOO_LOW);

    profile.skill(SWORDS).setLevel(required);
    runtime.getData().getSkillLine("swords").setAdaptation(registry.getSkill("swords").getAdaptations().getFirst(), 1);

    assertThat(profile.masterwork(SWORDS))
        .isEqualTo(new EngineMasterworkResult(MasterworkResult.Status.MASTERWORKED, Optional.of(SWORDS)));
    assertThat(profile.isMasterworked(SWORDS)).isTrue();
    assertThat(profile.masterworks()).containsExactly(SWORDS);
    assertThat(registry.getSkill("swords").masterworked(player)).isTrue();
    assertThat(registry.getSkill("swords").getAdaptations().getFirst().masterworked(player)).isTrue();
    assertThat(registry.getSkill("stealth").masterworked(player)).isFalse();
    assertThat(runtime.getData().getSkillLine("swords").getAdaptationLevel(
        registry.getSkill("swords").getAdaptations().getFirst().getId().toString())).isEqualTo(1);
    assertThat(profile.masterwork(SWORDS).status()).isEqualTo(MasterworkResult.Status.ALREADY_MASTERWORKED);
    assertThat(profile.masterwork(Id.adapt("nope")).status()).isEqualTo(MasterworkResult.Status.UNKNOWN_SKILL);
  }

  @Test
  void masterworksHaveNoCapAndDoNotCountAsMutations() {
    level(SWORDS, STEALTH, AXES);

    assertThat(profile.masterwork(SWORDS).succeeded()).isTrue();
    assertThat(profile.masterwork(STEALTH).succeeded()).isTrue();
    assertThat(profile.masterwork(AXES).succeeded()).isTrue();

    assertThat(profile.masterworks()).containsExactly(AXES, STEALTH, SWORDS);
    assertThat(profile.mutations()).isEmpty();
  }

  @Test
  void aMasterworkPlaysTheChallengeSoundOnceWhenTheCrownStandsAndARefusalPlaysNone() {
    Id sound = Sounds.UI_TOAST_CHALLENGE_COMPLETE;
    assertThat(profile.masterwork(SWORDS).succeeded()).isFalse();
    assertThat(player.heardSounds()).doesNotContain(sound);

    level(SWORDS);
    assertThat(profile.masterwork(SWORDS).succeeded()).isTrue();
    assertThat(player.heardSounds()).doesNotContain(sound);
    platform.scheduler().advance((int) (MutationSoundPlayer.MASTERWORK_CROWN_MILLIS / SoundStage.MILLIS_PER_TICK));

    assertThat(player.heardSounds()).filteredOn(sound::equals).hasSize(1);
  }

  @Test
  void debugModeLiftsTheLevelGate() {
    AdaptDebugMode.setActive(player.uuid(), true);

    assertThat(profile.masterwork(SWORDS).status()).isEqualTo(MasterworkResult.Status.MASTERWORKED);
  }

  @Test
  void aSkillInAMutationCannotBeMasterworked() {
    level(SWORDS, STEALTH);
    assertThat(profile.mutate(SWORDS, STEALTH).status()).isEqualTo(MutationResult.Status.MUTATED);

    assertThat(profile.masterwork(SWORDS).status()).isEqualTo(MasterworkResult.Status.MUTATED);
    assertThat(profile.masterwork(STEALTH).status()).isEqualTo(MasterworkResult.Status.MUTATED);
    assertThat(SkillMasterworks.check(runtime.getData(), registry.getSkill("adapt:swords+adapt:stealth"),
        AdaptConfig.get().getMutations())).isEqualTo(SkillMasterworks.Result.MUTATED);
    assertThat(profile.masterworks()).isEmpty();
  }

  @Test
  void aMasterworkedSkillCannotJoinAMutationEitherWay() {
    level(SWORDS, STEALTH, AXES);
    assertThat(profile.masterwork(SWORDS).succeeded()).isTrue();

    assertThat(profile.mutate(SWORDS, STEALTH).status()).isEqualTo(MutationResult.Status.MASTERWORKED);
    assertThat(profile.mutate(STEALTH, SWORDS).status()).isEqualTo(MutationResult.Status.MASTERWORKED);
    assertThat(EnginePlayerProfile.status(SkillMutations.Result.MASTERWORKED)).isEqualTo(MutationResult.Status.MASTERWORKED);
    assertThat(profile.mutations()).isEmpty();

    PlayerData playerData = runtime.getData();
    assertThat(MutationOffers.offered(playerData, registry.getSkill("swords"), registry.getSkills(),
        AdaptConfig.get().getMutations())).isFalse();
    MutationSpreadView spread = MutationSpreadViews.build(registry, playerData, registry.getSkill("stealth"), null,
        AdaptConfig.get().getMutations(), "");
    assertThat(spread.candidates()).filteredOn((MutationCandidate candidate) -> candidate.skillId().equals("adapt:swords"))
        .singleElement()
        .satisfies((MutationCandidate candidate) -> {
          assertThat(candidate.state()).isEqualTo(MutationCandidate.State.MASTERWORKED);
          assertThat(candidate.reason()).isNotBlank();
        });
    assertThat(profile.mutate(STEALTH, AXES).status()).isEqualTo(MutationResult.Status.MUTATED);
  }

  @Test
  void eventsComeFirstAndACancelChangesNothing() {
    level(SWORDS);
    listen(SkillMasterworkEvent.class, (SkillMasterworkEvent event) -> event.setCancelled(true));

    assertThat(profile.masterwork(SWORDS).status()).isEqualTo(MasterworkResult.Status.CANCELLED);
    assertThat(profile.isMasterworked(SWORDS)).isFalse();
    assertThat(only(SkillMasterworkEvent.class).skill()).isEqualTo(SWORDS);
  }

  @Test
  void unmasterworkFiresItsEventAndFreesTheSkillForMutation() {
    level(SWORDS, STEALTH);
    listen(SkillMasterworkEvent.class, (SkillMasterworkEvent event) -> assertThat(profile.isMasterworked(SWORDS)).isFalse());
    assertThat(profile.masterwork(SWORDS).succeeded()).isTrue();
    assertThat(only(SkillMasterworkEvent.class).player()).isEqualTo(player);

    listen(SkillUnmasterworkEvent.class, (SkillUnmasterworkEvent event) -> assertThat(profile.isMasterworked(SWORDS)).isTrue());
    assertThat(profile.unmasterwork(SWORDS))
        .isEqualTo(new EngineMasterworkResult(MasterworkResult.Status.UNMASTERWORKED, Optional.of(SWORDS)));
    assertThat(only(SkillUnmasterworkEvent.class).skill()).isEqualTo(SWORDS);
    assertThat(profile.isMasterworked(SWORDS)).isFalse();
    assertThat(profile.unmasterwork(SWORDS).status()).isEqualTo(MasterworkResult.Status.NOT_MASTERWORKED);
    assertThat(profile.mutate(SWORDS, STEALTH).status()).isEqualTo(MutationResult.Status.MUTATED);
  }

  @Test
  void unmasterworkAllRemovesEveryMasterwork() {
    level(SWORDS, STEALTH);
    profile.masterwork(SWORDS);
    profile.masterwork(STEALTH);

    assertThat(SkillMasterworks.unmasterworkAll(runtime.getData())).containsExactly(STEALTH, SWORDS);
    assertThat(profile.masterworks()).isEmpty();
  }

  @Test
  void masterworksSurviveASaveAndLoad() {
    level(SWORDS, STEALTH);
    profile.masterwork(SWORDS);
    profile.masterwork(STEALTH);

    String json = runtime.getData().toJson(true);
    JsonObject saved = JsonParser.parseString(json).getAsJsonObject();
    PlayerData loaded = PlayerData.fromJson(json);

    assertThat(saved.getAsJsonArray("masterworks")).hasSize(2);
    assertThat(loaded.isMasterworked(SWORDS)).isTrue();
    assertThat(loaded.isMasterworked(STEALTH)).isTrue();
    assertThat(loaded.isMasterworked(AXES)).isFalse();
    assertThat(loaded.getMasterworks()).containsExactly(STEALTH, SWORDS);

    loaded.removeMasterwork(SWORDS);
    loaded.removeMasterwork(STEALTH);
    assertThat(loaded.toJson(true)).doesNotContain("masterworks");
  }

  @Test
  void aMasterworkedSkillsLearnedAdaptationsActOneLevelHigherEvenPastTheirMax() {
    level(SWORDS);
    Adaptation<?> adaptation = registry.getSkill("swords").getAdaptations().stream()
        .filter((Adaptation<?> candidate) -> candidate.getMaxLevel() >= 2 && candidate.scalesPastMaxLevel())
        .findFirst().orElseThrow();
    Adaptation<?> unlearned = registry.getSkill("swords").getAdaptations().stream()
        .filter((Adaptation<?> candidate) -> candidate != adaptation)
        .findFirst().orElseThrow();
    runtime.getData().getSkillLine("swords").setAdaptation(adaptation, 1);
    assertThat(adaptation.getActiveLevel(player)).isEqualTo(1);

    profile.masterwork(SWORDS);

    assertThat(adaptation.getActiveLevel(player)).isEqualTo(2);
    assertThat(adaptation.getLevel(player)).isEqualTo(1);
    assertThat(unlearned.getActiveLevel(player)).isZero();

    runtime.getData().getSkillLine("swords").setAdaptation(adaptation, adaptation.getMaxLevel());
    assertThat(adaptation.getActiveLevel(player)).isEqualTo(adaptation.getMaxLevel() + 1);
    assertThat(adaptation.getLevel(player)).isEqualTo(adaptation.getMaxLevel());
    assertThat(adaptation.getLevelPercent(adaptation.getActiveLevel(player))).isGreaterThan(1D);

    profile.unmasterwork(SWORDS);
    runtime.getData().getSkillLine("swords").setAdaptation(adaptation, 1);
    assertThat(adaptation.getActiveLevel(player)).isEqualTo(1);
  }

  @Test
  void aSkillWithMasteriesRaisesItsAdaptationsAndTheChestLevelLineShowsIt() {
    level(SWORDS);
    assertThat(registry.getSkill("swords").getMasteries()).isNotEmpty();
    Adaptation<?> adaptation = registry.getSkill("swords").getAdaptations().stream()
        .filter((Adaptation<?> candidate) -> candidate.getMaxLevel() >= 2)
        .findFirst().orElseThrow();
    runtime.getData().getSkillLine("swords").setAdaptation(adaptation, 1);
    profile.masterwork(SWORDS);

    assertThat(SkillMasterworks.bonusLevels(runtime.getData(), adaptation)).isEqualTo(1);
    assertThat(adaptation.getActiveLevel(player)).isEqualTo(2);
    assertThat(C.stripColor(MasterworkGui.levelLine(adaptation, runtime.getData(), 1))).endsWith(" +I");
  }

  @Test
  void anAdaptationThatDoesNotScalePastItsMaxGetsTheBonusOnlyUpToItsMax() {
    level(AXES);
    Adaptation<?> chop = registry.getSkill("axes").getAdaptations().stream()
        .filter((Adaptation<?> candidate) -> candidate.getId().equals(Id.adapt("axe/chop")))
        .findFirst().orElseThrow();
    assertThat(chop.scalesPastMaxLevel()).isFalse();
    profile.masterwork(AXES);

    runtime.getData().getSkillLine("axes").setAdaptation(chop, chop.getMaxLevel() - 1);
    assertThat(chop.getActiveLevel(player)).isEqualTo(chop.getMaxLevel());

    assertThat(C.stripColor(MasterworkGui.levelLine(chop,
        runtime.getData(), chop.getMaxLevel() - 1))).endsWith(" +I");

    runtime.getData().getSkillLine("axes").setAdaptation(chop, chop.getMaxLevel());
    assertThat(chop.getActiveLevel(player)).isEqualTo(chop.getMaxLevel());
    assertThat(C.stripColor(MasterworkGui.levelLine(chop,
        runtime.getData(), chop.getMaxLevel()))).doesNotContain("+");
  }

  private void level(Id... skills) {
    for (Id skill : skills) {
      profile.skill(skill).setLevel(AdaptConfig.get().getMutations().getRequiredSkillLevel());
    }
  }

  private <E extends AdaptEvent> void listen(Class<E> type, Consumer<E> handler) {
    adapt.bus().register(this, type, EventPriority.NORMAL, false, (E event) -> handler.accept(event));
    adapt.bus().register(this, type, EventPriority.MONITOR, false, events::add);
  }

  private <E extends AdaptEvent> E only(Class<E> type) {
    List<E> matching = new ArrayList<>();
    for (AdaptEvent event : events) {
      if (type.isInstance(event)) {
        matching.add(type.cast(event));
      }
    }
    assertThat(matching).hasSize(1);
    return matching.getFirst();
  }
}
