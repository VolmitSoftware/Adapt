package art.arcane.adapt.engine.masterwork;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.MasterworkCeremony;
import art.arcane.adapt.api.service.ServiceRegistration;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.protocol.ToastKind;
import art.arcane.adapt.client.server.hud.ClientHud;
import art.arcane.adapt.client.server.hud.RecordingHudLink;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.mutation.sound.MutationSoundPlayer;
import art.arcane.adapt.engine.mutation.sound.SoundStage;
import art.arcane.adapt.engine.player.EnginePlayerProfile;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.pack.link.PackDelivery;
import art.arcane.adapt.pack.manifest.PackManifest;
import art.arcane.adapt.pack.manifest.PackManifests;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementHost;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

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
  private AdvancementHost advancements;
  private ServiceRegistration registration;
  private final List<String> played = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = spy(TestPlatform.builder(data).build());
    var services = spy(platform.platform());
    advancements = mock(AdvancementHost.class);
    doReturn(advancements).when(services).advancements();
    doReturn(services).when(platform).platform();
    player = platform.player("Smith", 0.5D, 61D, 0.5D);
    near = platform.player("Near", 10.5D, 61D, 0.5D);
    far = platform.player("Far", 500.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    adapt.join(player);
    adapt.join(near);
    adapt.join(far);
    clearInvocations(advancements);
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

  @Test
  void unsupportedPackIconFallsBackForTheOwnerAndPermittedRecipients() {
    Skill<?> swords = adapt.core().getAdaptServer().getSkillRegistry().getSkill("swords");
    PackManifests manifests = mock(PackManifests.class);
    when(manifests.current()).thenReturn(Optional.of(mock(PackManifest.class)));
    AdaptPorts.install(PackManifests.class, manifests);
    try (var delivery = mockStatic(PackDelivery.class)) {
      delivery.when(() -> PackDelivery.loaded(player)).thenReturn(true);
      delivery.when(() -> PackDelivery.loaded(near)).thenReturn(true);
      delivery.when(() -> PackDelivery.loaded(far)).thenReturn(true);

      MasterworkMoment.celebrate(player, swords, false);
      playQueued(player);
      playQueued(near);
      playQueued(far);

      verify(advancements).toast(eq(player), argThat(item -> item.type().equals(Id.parse(MasterworkMoment.ICON))),
          eq(MasterworkNotice.toast(swords).getTitle()), eq(AdvancementFrame.GOAL));
      verifyNoMoreInteractions(advancements);
      assertThat(near.actionBars()).singleElement().asString().contains("Smith", "Swords");
      assertThat(far.actionBars()).isEmpty();
    } finally {
      AdaptPorts.uninstall(PackManifests.class);
    }
  }

  @Test
  void nativeToastSuccessDoesNotAlsoDeliverTheFallbacks() {
    Skill<?> swords = adapt.core().getAdaptServer().getSkillRegistry().getSkill("swords");
    RecordingHudLink link = new RecordingHudLink();
    link.grant(player.uuid(), ClientProtocol.TOASTS | ClientProtocol.SKILL_TOASTS);
    link.grant(near.uuid(), ClientProtocol.TOASTS | ClientProtocol.SKILL_TOASTS);
    ClientHud.install(link);
    try {
      MasterworkMoment.celebrate(player, swords, false);
      playQueued(player);
      playQueued(near);
      playQueued(far);

      assertThat(link.frames()).hasSize(2).allSatisfy(frame ->
          assertThat(frame).isInstanceOfSatisfying(ServerFrame.Toast.class,
              toast -> assertThat(toast.kind()).isEqualTo(ToastKind.MASTERWORK)));
      verifyNoInteractions(advancements);
      assertThat(near.actionBars()).isEmpty();
      assertThat(far.actionBars()).isEmpty();
    } finally {
      ClientHud.uninstall();
    }
  }

  @Test
  void plainClientsKeepTheirAdvancementAndAnnouncement() {
    Skill<?> swords = adapt.core().getAdaptServer().getSkillRegistry().getSkill("swords");

    MasterworkMoment.celebrate(player, swords, false);
    playQueued(player);
    playQueued(near);
    playQueued(far);

    verify(advancements).toast(eq(player), argThat(item -> item.type().equals(Id.parse(MasterworkMoment.ICON))),
        eq(MasterworkNotice.toast(swords).getTitle()), eq(AdvancementFrame.GOAL));
    verifyNoMoreInteractions(advancements);
    assertThat(near.actionBars()).singleElement().asString().contains("Smith", "Swords");
    assertThat(far.actionBars()).isEmpty();
  }

  private void playQueued(PlayerRef recipient) {
    var notifier = adapt.core().getAdaptServer().getOnlineAdaptPlayer(recipient.uuid()).getNot();
    for (int tick = 0; tick < 80; tick++) {
      notifier.onTick();
    }
  }

  private static AdaptConfig.Masterwork masterwork(String announce) throws Exception {
    return TomlCodec.fromToml("[masterwork]\nannounce = \"" + announce + "\"\n", AdaptConfig.class).getMasterwork();
  }
}
