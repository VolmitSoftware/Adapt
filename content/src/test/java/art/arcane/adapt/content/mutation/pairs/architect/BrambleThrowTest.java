package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Herbalism, second ability: Bramble Throw roots a creature in a thrown web. */
class BrambleThrowTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "herbalism", SkillHerbalism.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aThrownCobwebPlantsAtTheTargetsFeetAndClearsAfter() {
    rig.learn(AbilitySlot.SECOND, 1, BrambleThrow.class);
    rig.adaptation("architect", ArchitectBrickbat.class, 1);
    FakeItem web = FakeItem.of("cobweb");
    web.setAmount(3);
    rig.bench.player.holding(web);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 5.5D);

    swing();
    rig.bench.adapt.post(new ProjectileHitEvent(rig.balls().getFirst(), zombie, null, null));

    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y, 5).type()).isEqualTo(Id.minecraft("cobweb"));
    rig.bench.advance(41);
    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y, 5).isAir()).isTrue();
  }

  @Test
  void aThrownBushCannotBeHarvestedWhileItHolds() {
    rig.learn(AbilitySlot.SECOND, 1, BrambleThrow.class);
    rig.adaptation("architect", ArchitectBrickbat.class, 1);
    FakeItem berries = FakeItem.of("sweet_berries");
    berries.setAmount(3);
    rig.bench.player.holding(berries);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 5.5D);

    swing();
    rig.bench.adapt.post(new ProjectileHitEvent(rig.balls().getFirst(), zombie, null, null));
    BlockRef bush = rig.bench.world.blockAt(0, SignatureBench.Y, 5);
    assertThat(bush.type()).isEqualTo(Id.minecraft("sweet_berry_bush"));
    PlayerInteractEvent pick = rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player,
        InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, rig.bench.player.inventory().mainHand(), bush, BlockFace.UP,
        bush.center().position(), UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(pick.useBlock()).isEqualTo(UseResult.DENY);
  }

  @Test
  void withoutTheAbilityNothingIsThrown() {
    rig.adaptation("architect", ArchitectBrickbat.class, 1);
    rig.bench.player.holding(FakeItem.of("cobweb"));

    swing();

    assertThat(rig.balls()).isEmpty();
  }

  private void swing() {
    rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        rig.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
