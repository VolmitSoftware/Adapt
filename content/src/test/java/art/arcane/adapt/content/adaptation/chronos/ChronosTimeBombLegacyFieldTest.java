package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.item.ChronoTimeBombItem;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ChronosTimeBombLegacyFieldTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Bomber", 0.5D, 100D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  /**
   * Without declared looks the field draws its sand dome from display entities that all stand on the centre. The
   * bomb lands one block north of the thrower, so the dome fills the chunk scanned before the cow's.
   */
  @Test
  void aCowInsideTheFieldFreezesBesideTheDisplayDome() {
    learn(1);
    FakeLiving cow = platform.world().add(new FakeLiving(Id.minecraft("cow"), new Loc(platform.world(), 2.5D, 100D, 2.5D)));
    Loc landing = new Loc(platform.world(), 0.5D, 100D, -0.5D);
    for (int part = 0; part < 90; part++) {
      platform.world().add(new FakeEntity(Id.minecraft("block_display"), landing.add(0D, 1.25D, 0D))
          .trait(EntityTrait.DISPLAY));
    }
    ItemRef bomb = ChronoTimeBombItem.withData();
    FakeProjectile potion = new FakeProjectile(Id.minecraft("lingering_potion"), landing);
    potion.setShooter(player);
    potion.setItem(bomb);

    adapt.post(new ProjectileLaunchEvent(potion));
    FakeEntity cloud = platform.world().add(new FakeEntity(Id.minecraft("area_effect_cloud"), landing));
    adapt.post(new LingeringPotionSplashEvent(potion, bomb, cloud));

    adapt.awaitTicks(() -> !cow.hasAi(), 3000L);
    assertThat(cow.hasAi()).isFalse();
  }

  private void learn(int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("chronos");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof ChronosTimeBomb) {
        profile.getData().getSkillLine("chronos").setAdaptation(adaptation, level);
        return;
      }
    }
    throw new AssertionError("No time bomb");
  }
}
