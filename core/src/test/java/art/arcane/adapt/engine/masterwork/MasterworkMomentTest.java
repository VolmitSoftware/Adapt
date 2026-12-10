package art.arcane.adapt.engine.masterwork;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.MasterworkCeremony;
import art.arcane.adapt.api.service.ServiceRegistration;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.mutation.sound.MutationSoundPlayer;
import art.arcane.adapt.engine.mutation.sound.SoundStage;
import art.arcane.adapt.engine.player.EnginePlayerProfile;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.ThrowingPresentation;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The masterwork moment: the ceremony service plays once, the nearby players are told, and a preview changes nothing. */
class MasterworkMomentTest {
  private static final Id SWORDS = Id.adapt("swords");

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private FakePlayer near;
  private FakePlayer far;
  private EnginePlayerProfile profile;
  private ServiceRegistration registration;
  private final List<String> played = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Smith", 0.5D, 61D, 0.5D);
    near = platform.player("Near", 10.5D, 61D, 0.5D);
    far = platform.player("Far", 500.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    adapt.join(player);
    adapt.join(near);
    adapt.join(far);
    profile = PlayerApi.directory().require(player);
    registration = AdaptApi.services().provide("test", MasterworkCeremony.class,
        (Skill<?> skill, PlayerRef viewer) -> played.add(skill.getId() + " " + viewer.name()));
  }

  @AfterEach
  void stop() {
    registration.withdraw();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkPlaysTheCeremonyOnceAndWritesNothingToChat() {
    profile.skill(SWORDS).setLevel(AdaptConfig.get().getMutations().getRequiredSkillLevel());

    assertThat(profile.masterwork(SWORDS).succeeded()).isTrue();

    assertThat(played).containsExactly("adapt:swords Smith");
    assertThat(near.messages()).isEmpty();
    assertThat(far.messages()).isEmpty();
    assertThat(player.messages()).isEmpty();
  }

  @Test
  void aFanfareThatFailsStillMasterworksPlaysTheCeremonyAndIsLogged() {
    profile.skill(SWORDS).setLevel(AdaptConfig.get().getMutations().getRequiredSkillLevel());
    RuntimeException failure = ThrowingPresentation.on(player);

    assertThat(profile.masterwork(SWORDS).succeeded()).isTrue();
    platform.scheduler().advance((int) (MutationSoundPlayer.MASTERWORK_CROWN_MILLIS / SoundStage.MILLIS_PER_TICK) + 1);

    assertThat(profile.isMasterworked(SWORDS)).isTrue();
    assertThat(played).containsExactly("adapt:swords Smith");
    assertThat(platform.log().errors()).contains(failure);
  }

  @Test
  void aPreviewPlaysTheCeremonyAndSoundButMasterworksNothingAndTellsNoOne() {
    Skill<?> swords = adapt.core().getAdaptServer().getSkillRegistry().getSkill("swords");

    MasterworkMoment.celebrate(player, swords, true);

    assertThat(played).containsExactly("adapt:swords Smith");
    assertThat(profile.isMasterworked(SWORDS)).isFalse();
    assertThat(near.messages()).noneMatch((String line) -> line.contains("masterworked"));
    assertThat(player.messages()).noneMatch((String line) -> line.contains("Masterworked"));
  }

  @Test
  void theAnnouncementReachesNobodyThoseNearOrEveryoneAsConfigured() throws Exception {
    List<PlayerRef> online = List.of(player, near, far);

    assertThat(MasterworkMoment.recipients(player, masterwork("OFF"), online)).isEmpty();
    assertThat(MasterworkMoment.recipients(player, masterwork("NEARBY"), online)).containsExactly(near);
    assertThat(MasterworkMoment.recipients(player, masterwork("SERVER"), online)).containsExactly(near, far);
  }

  private static AdaptConfig.Masterwork masterwork(String announce) throws Exception {
    return TomlCodec.fromToml("[masterwork]\nannounce = \"" + announce + "\"\n", AdaptConfig.class).getMasterwork();
  }
}
