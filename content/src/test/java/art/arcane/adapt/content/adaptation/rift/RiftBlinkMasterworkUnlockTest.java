package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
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

/** Reactive Blink unlocks at level 2; a masterwork's bonus level unlocks the setting and the reaction together. */
class RiftBlinkMasterworkUnlockTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;
  private RiftBlink blink;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Blinker", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    profile = adapt.join(player);
    blink = adapt.core().getAdaptServer().getSkillRegistry().getSkill("rift").getAdaptations().stream()
        .filter(RiftBlink.class::isInstance).map(RiftBlink.class::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("rift").setAdaptation(blink, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedLevelOneBlinkOffersAndRunsReactiveMode() {
    profile.getData().addMasterwork(SkillRift.ID);

    assertThat(blink.getActiveLevel(player)).isEqualTo(2);
    assertThat(PlayerPreferences.set(blink, profile, RiftBlink.ACTIVATION, RiftBlink.Activation.REACTIVE)).isTrue();
    assertThat(blink.preference(player, RiftBlink.ACTIVATION)).isEqualTo(RiftBlink.Activation.REACTIVE);
    assertThat(blink.isPlayerPreferenceVisible(owner(), RiftBlink.REACTIVE_DIRECTION)).isTrue();
    assertThat(attacked().isCancelled()).isTrue();
  }

  @Test
  void aPlainLevelOneBlinkHasNeitherTheSettingNorTheReaction() {
    assertThat(PlayerPreferences.set(blink, profile, RiftBlink.ACTIVATION, RiftBlink.Activation.REACTIVE)).isFalse();
    profile.getData().getPreferences().set(blink.getId().toString(), RiftBlink.ACTIVATION.id(),
        RiftBlink.Activation.REACTIVE.name());

    assertThat(blink.preference(player, RiftBlink.ACTIVATION)).isEqualTo(RiftBlink.Activation.MANUAL);
    assertThat(blink.isPlayerPreferenceVisible(owner(), RiftBlink.REACTIVE_DIRECTION)).isFalse();
    assertThat(attacked().isCancelled()).isFalse();
  }

  private PlayerProfile owner() {
    return AdaptApi.players().require(player);
  }

  private EntityDamageByEntityEvent attacked() {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2.5D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    platform.world().add(zombie);
    platform.host().track(zombie);
    return adapt.post(new EntityDamageByEntityEvent(player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
