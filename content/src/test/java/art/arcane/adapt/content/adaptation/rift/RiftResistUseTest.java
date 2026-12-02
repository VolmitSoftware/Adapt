package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.XpPaid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift Resistance answers an ender item actually spent, not a click that used nothing. */
class RiftResistUseTest {
  private static final Id ENDER_EYE = Id.minecraft("ender_eye");
  private static final Id RESISTANCE = Id.minecraft("resistance");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private RiftResist resist;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Thrower", 0.5D, 64D, 0.5D);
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
  void anEyeThatIsNotSpentGrantsNothing() {
    player.inventory().setMainHand(new FakeItem(ENDER_EYE, 1));

    click();
    platform.scheduler().advance(2);

    assertThat(player.hasEffect(RESISTANCE)).isFalse();
    assertThat(XpPaid.by(profile, resist)).isZero();
  }

  @Test
  void anEyeThatIsSpentGrantsResistance() {
    player.inventory().setMainHand(new FakeItem(ENDER_EYE, 2));

    click();
    ItemRef hand = player.inventory().mainHand();
    hand.setAmount(1);
    player.inventory().setMainHand(hand);
    platform.scheduler().advance(2);

    assertThat(player.hasEffect(RESISTANCE)).isTrue();
    assertThat(XpPaid.by(profile, resist)).isPositive();
  }

  private void click() {
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
