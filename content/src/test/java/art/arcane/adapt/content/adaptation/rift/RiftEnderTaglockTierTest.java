package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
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

/** A sneak-hit with a pearl on a target above the taglock's tier says which level it needs. */
class RiftEnderTaglockTierTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Tagger", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    AdaptPlayer profile = adapt.join(player);
    RiftEnderTaglock taglock = (RiftEnderTaglock) adapt.core().getAdaptServer().getSkillRegistry()
        .getAdaptation(RiftEnderTaglock.ID);
    profile.getData().getSkillLine("rift").setAdaptation(taglock, 1);
    adapt.post(new ResourcesReloadedEvent(ResourcesReloadedEvent.Cause.UNKNOWN));
    player.setSneaking(true);
    player.inventory().setMainHand(new FakeItem(Id.minecraft("ender_pearl"), 1));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aVillagerAtTheFirstLevelNamesTheLevelItNeeds() {
    FakeLiving villager = new FakeLiving(Id.minecraft("villager"), new Loc(platform.world(), 1.5D, 64D, 0.5D));

    adapt.post(new EntityDamageByEntityEvent(villager, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));

    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Ender Taglock 2"));
  }
}
