package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.player.PlayerProfile;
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

/** A masterworked Beast Recall costs the max-level hunger and keeps its halved cooldown. */
class TamingBeastRecallMasterworkTest {
  private static final Id LEAD = Id.minecraft("lead");

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer plain;
  private FakePlayer master;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    for (int x = -4; x <= 20; x++) {
      for (int z = -4; z <= 34; z++) {
        platform.world().set(x, 60, z, "stone");
      }
    }
    plain = platform.player("Plain", 0.5D, 61D, 0.5D);
    master = platform.player("Master", 0.5D, 61D, 30.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTaming.class));
    learnMax(adapt.join(plain));
    learnMax(adapt.join(master));
    PlayerProfile owner = AdaptApi.players().require(master);
    owner.skill(SkillTaming.ID).setLevel(100);
    assertThat(owner.masterwork(SkillTaming.ID).succeeded()).isTrue();
    for (FakePlayer player : List.of(plain, master)) {
      player.setFoodLevel(20);
      pet(player);
    }
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedRecallCostsTheSameHungerAsAMaxLevelRecall() {
    recall(plain);
    recall(master);

    assertThat(plain.foodLevel()).isLessThan(20);
    assertThat(master.foodLevel()).isEqualTo(plain.foodLevel());
  }

  @Test
  void aMasterworkedRecallHalvesTheCooldown() {
    recall(plain);
    recall(master);

    assertThat(plain.cooldownTicks(LEAD)).isPositive();
    assertThat(master.cooldownTicks(LEAD)).isLessThanOrEqualTo(Math.round(plain.cooldownTicks(LEAD) * 0.5F));
  }

  private void recall(FakePlayer player) {
    ItemRef lead = platform.items().create(LEAD, 1);
    player.holding(lead);
    player.setSneaking(true);
    PlayerInteractEvent click = adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        lead, null, null, null, UseResult.DENY, UseResult.DEFAULT));
    platform.scheduler().advance(5);
    assertThat(click.useItem()).isEqualTo(UseResult.DENY);
  }

  private void pet(FakePlayer owner) {
    Loc at = owner.location();
    FakeLiving wolf = platform.world().add(new FakeLiving(Id.minecraft("wolf"), new Loc(platform.world(), 12.5D, 61D, at.z())));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(owner.uuid());
    wolf.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    wolf.setHealth(20D);
    platform.host().track(wolf);
  }

  private static void learnMax(AdaptPlayer profile) {
    Adaptation<?> recall = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("taming").getAdaptations().stream()
        .filter(TamingBeastRecall.class::isInstance).findFirst().orElseThrow();
    profile.getData().getSkillLine("taming").setAdaptation(recall, recall.getMaxLevel());
  }
}
