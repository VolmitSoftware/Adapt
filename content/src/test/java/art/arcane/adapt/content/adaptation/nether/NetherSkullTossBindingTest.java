package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.content.input.FakeBindings;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.adaptation.nether.upgraded.WitherKing;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NetherSkullTossBindingTest {
  private static final Id WITHER_SKULL = Id.minecraft("wither_skull");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private FakeBindings keys;

  @BeforeEach
  void start() {
    keys = FakeBindings.install();
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    world.environment(Environment.NETHER, 1L);
    player = platform.player("Strider", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillNether.class));
    profile = adapt.join(player);
    player.setGameMode(GameMode.SURVIVAL);
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("nether");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof NetherSkullYeet) {
        profile.getData().getSkillLine("nether").setAdaptation(adaptation, 1);
      }
    }
  }

  @AfterEach
  void stop() {
    adapt.close();
    FakeBindings.uninstall();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void onTheDefaultKeyTheVanillaRightClickThrowsOnce() {
    FakeItem skulls = FakeItem.of("wither_skeleton_skull");
    skulls.setAmount(3);
    player.holding(skulls);

    keys.press(player, NetherDeclarations.Bindings.SKULL_TOSS);
    platform.scheduler().advance(1);
    rightClick(skulls);

    assertThat(skullsInFlight()).isEqualTo(1L);
    assertThat(player.inventory().mainHand().amount()).isEqualTo(2);
  }

  @Test
  void theTossKeyBelongsToSkullTossAndWitherKing() {
    assertThat(NetherDeclarations.Bindings.SKULL_TOSS.ownedBy(NetherSkullYeet.ID)).isTrue();
    assertThat(NetherDeclarations.Bindings.SKULL_TOSS.ownedBy(WitherKing.ID)).isTrue();
    assertThat(NetherDeclarations.Bindings.LAVA_DROP.ownedBy(NetherLavaWalker.ID)).isTrue();
    assertThat(NetherDeclarations.Bindings.CRIMSON_FEAST.ownedBy(NetherCrimsonFeast.ID)).isTrue();
  }

  @Test
  void aReboundKeyThrowsASkullFromTheInventory() {
    keys.rebind(NetherDeclarations.Bindings.SKULL_TOSS);
    player.inventory().addItem(FakeItem.of("wither_skeleton_skull"));

    keys.press(player, NetherDeclarations.Bindings.SKULL_TOSS);
    platform.scheduler().advance(1);

    assertThat(skullsInFlight()).isEqualTo(1L);
    assertThat(player.inventory().contains(NetherSkullToss.WITHER_SKELETON_SKULL, 1)).isFalse();
  }

  @Test
  void aReboundKeyLeavesTheVanillaRightClickAlone() {
    keys.rebind(NetherDeclarations.Bindings.SKULL_TOSS);
    FakeItem skulls = FakeItem.of("wither_skeleton_skull");
    player.holding(skulls);

    rightClick(skulls);

    assertThat(skullsInFlight()).isZero();
    assertThat(player.inventory().mainHand().amount()).isEqualTo(1);
  }

  private PlayerInteractEvent rightClick(FakeItem skulls) {
    return adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, skulls, null, null,
        null, UseResult.DENY, UseResult.DEFAULT));
  }

  private long skullsInFlight() {
    return world.entities().stream().filter(entity -> entity.type().equals(WITHER_SKULL)).count();
  }
}
