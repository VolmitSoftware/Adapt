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

import art.arcane.adapt.content.adaptation.architect.ArchitectReach;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.RecordingFx;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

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

  @Test
  void theSeamRimsTheNewBlockOnTheFaceItWasSetAgainst() {
    rig.learn(AbilitySlot.THIRD, 1, RiftPlacement.class);
    rig.block(0, SignatureBench.Y + 1, 10, "stone");
    FakeItem stone = FakeItem.of("stone");
    stone.setAmount(4);
    rig.bench.player.holding(stone);
    rig.bench.player.inventory().setOffHand(FakeItem.of("ender_pearl"));
    rig.bench.platform.fx().clear();

    rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        stone, null, null, null, UseResult.DENY, UseResult.DEFAULT));

    List<RecordingFx.Particle> seam = rig.bench.platform.fx().particles().stream()
        .filter((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("portal"))).toList();
    assertThat(seam).hasSize(8).allSatisfy((RecordingFx.Particle p) -> {
      assertThat(p.z()).isCloseTo(9.99D, within(1.0E-6D));
      assertThat(Math.max(Math.abs(p.x() - 0.5D), Math.abs(p.y() - (SignatureBench.Y + 1.5D)))).isGreaterThan(0.5D);
    });
  }

  @Test
  void theStruckFaceIsSentAndADominantLookAxisStandsInWhenTheTraceGivesNone() {
    BlockRef spot = rig.bench.world.blockAt(0, SignatureBench.Y, 0);

    assertThat(RiftPlacement.face(new BlockHit(Vec3.ZERO, spot, BlockFace.UP), new Vec3(0D, -1D, 0D))).isEqualTo(Vec3.UP);
    assertThat(RiftPlacement.face(new BlockHit(Vec3.ZERO, spot, BlockFace.EAST), new Vec3(0D, 0D, 1D)))
        .isEqualTo(new Vec3(1D, 0D, 0D));
    assertThat(RiftPlacement.face(new BlockHit(Vec3.ZERO, spot, null), new Vec3(0.2D, -0.1D, 0.9D)))
        .isEqualTo(new Vec3(0D, 0D, -1D));
  }

  @Test
  void aimedHitReturnsTheOpenSpotInFrontOfTheStruckBlock() {
    rig.block(0, SignatureBench.Y + 1, 10, "stone");

    BlockHit hit = ArchitectReach.aimedHit(rig.bench.player, 12D);

    assertThat(hit).isNotNull();
    assertThat(hit.block().z()).isEqualTo(9);
    assertThat(ArchitectReach.aimed(rig.bench.player, 12D)).isEqualTo(hit.block());
  }
}
