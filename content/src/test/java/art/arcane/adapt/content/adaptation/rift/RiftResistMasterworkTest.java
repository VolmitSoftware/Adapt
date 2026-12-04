package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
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

/** Masterworked Rift Resistance turns pearl landings harmless while its resistance is up, and only then. */
class RiftResistMasterworkTest {
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");

  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private RiftResist resist;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Jumper", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    profile = adapt.join(player);
    resist = (RiftResist) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(RiftResist.ID);
    profile.getData().getSkillLine("rift").setAdaptation(resist, 1);
    adapt.post(new ResourcesReloadedEvent(ResourcesReloadedEvent.Cause.UNKNOWN));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedLandingUnderResistanceIsCancelled() {
    profile.getData().addMasterwork(SkillRift.ID);
    RiftResist.riftResistStackAdd(resist, player, 80, 1);

    assertThat(land().isCancelled()).isTrue();
  }

  @Test
  void anUnmasterworkedLandingStillHurts() {
    RiftResist.riftResistStackAdd(resist, player, 80, 1);

    assertThat(land().isCancelled()).isFalse();
  }

  @Test
  void aMasterworkedLandingWithoutResistanceStillHurts() {
    profile.getData().addMasterwork(SkillRift.ID);

    assertThat(land().isCancelled()).isFalse();
  }

  private EntityDamageEvent land() {
    return adapt.post(new EntityDamageEvent(player, DamageCause.FALL, ENDER_PEARL, 5D, FinalDamage.IDENTITY));
  }
}
