package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.Clicks;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Rift, third ability: Rift Placement places blocks beyond reach with a pearl. */
class RiftPlacementTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "rift", SkillRift.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aFarFaceGetsTheHeldBlock() {
    rig.learn(AbilitySlot.THIRD, 1, RiftPlacement.class);
    rig.block(0, SignatureBench.Y + 1, 10, "stone");
    FakeItem stone = FakeItem.of("stone");
    stone.setAmount(4);
    rig.bench.player.holding(stone);
    rig.bench.player.inventory().setOffHand(FakeItem.of("ender_pearl"));

    rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        stone, null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y + 1, 9).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void aClickPaperPostsOnADeniedBlockStillPlaces() {
    rig.learn(AbilitySlot.THIRD, 1, RiftPlacement.class);
    rig.block(0, SignatureBench.Y + 1, 10, "stone");
    FakeItem stone = FakeItem.of("stone");
    stone.setAmount(4);
    rig.bench.player.holding(stone);
    rig.bench.player.inventory().setOffHand(FakeItem.of("ender_pearl"));

    rig.bench.adapt.post(Clicks.onDeniedBlock(rig.bench.player, Hand.MAIN_HAND, UseResult.DEFAULT));

    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y + 1, 9).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void aDeniedItemUseOnADeniedBlockPlacesNothing() {
    rig.learn(AbilitySlot.THIRD, 1, RiftPlacement.class);
    rig.block(0, SignatureBench.Y + 1, 10, "stone");
    FakeItem stone = FakeItem.of("stone");
    stone.setAmount(4);
    rig.bench.player.holding(stone);
    rig.bench.player.inventory().setOffHand(FakeItem.of("ender_pearl"));

    rig.bench.adapt.post(Clicks.onDeniedBlock(rig.bench.player, Hand.MAIN_HAND, UseResult.DENY));

    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y + 1, 9).isAir()).isTrue();
  }

  @Test
  void withoutAPearlNothingIsPlaced() {
    rig.learn(AbilitySlot.THIRD, 3, RiftPlacement.class);
    rig.block(0, SignatureBench.Y + 1, 10, "stone");
    rig.bench.player.holding(FakeItem.of("stone"));

    rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        rig.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y + 1, 9).isAir()).isTrue();
  }
}
