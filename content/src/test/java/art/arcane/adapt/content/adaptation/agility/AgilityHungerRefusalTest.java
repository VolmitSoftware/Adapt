package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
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

class AgilityHungerRefusalTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Starved", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void anAirDashAtZeroFoodSaysTooHungry() {
    learn(AgilityAirDash.class, 1);
    player.setFoodLevel(0);
    player.setSprinting(true);
    player.setOnGround(true);
    move();
    player.setOnGround(false);
    move();
    player.setVelocity(Vec3.ZERO);

    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, FakeItem.empty(), null,
        null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Too hungry"));
  }

  @Test
  void aSlideAtZeroFoodSaysTooHungry() {
    learn(AgilitySlipstreamSlide.class, 1);
    player.setFoodLevel(0);
    player.setSprinting(true);
    player.setOnGround(true);
    move();

    adapt.post(new PlayerToggleSneakEvent(player, true));

    assertThat(player.pose()).isNotEqualTo(Pose.SWIMMING);
    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Too hungry"));
  }

  private void move() {
    Loc at = player.location();
    adapt.post(new PlayerMoveEvent(player, at, at));
  }

  private <A extends Adaptation<?>> void learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("agility");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("agility").setAdaptation(adaptation, level);
        return;
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }
}
