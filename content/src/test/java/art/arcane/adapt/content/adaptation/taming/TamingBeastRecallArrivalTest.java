package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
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

/** A pet recalled from beyond the player's view still arrives with its sound and particles beside the player. */
class TamingBeastRecallArrivalTest {
  private static final Id LEAD = Id.minecraft("lead");

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer owner;
  private FakeLiving wolf;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    for (int x = -4; x <= 4; x++) {
      for (int z = -4; z <= 56; z++) {
        platform.world().set(x, 60, z, "stone");
      }
    }
    owner = platform.player("Owner", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTaming.class));
    learnMax(adapt.join(owner));
    owner.setFoodLevel(20);
    wolf = platform.world().add(new FakeLiving(Id.minecraft("wolf"), new Loc(platform.world(), 0.5D, 61D, 52.5D)));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(owner.uuid());
    wolf.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    wolf.setHealth(20D);
    platform.host().track(wolf);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aPetRecalledFromFarAwayArrivesWithItsSoundBesideThePlayer() {
    ItemRef lead = platform.items().create(LEAD, 1);
    owner.holding(lead);
    owner.setSneaking(true);

    adapt.post(new PlayerInteractEvent(owner, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, lead, null, null, null,
        UseResult.DENY, UseResult.DEFAULT));
    platform.scheduler().advance(5);

    assertThat(wolf.location().distance(owner.location())).isLessThan(8D);
    assertThat(owner.heardSounds()).contains(Id.minecraft("item.lead.break"));
  }

  private static void learnMax(AdaptPlayer profile) {
    Adaptation<?> recall = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("taming").getAdaptations().stream()
        .filter(TamingBeastRecall.class::isInstance).findFirst().orElseThrow();
    profile.getData().getSkillLine("taming").setAdaptation(recall, recall.getMaxLevel());
  }
}
