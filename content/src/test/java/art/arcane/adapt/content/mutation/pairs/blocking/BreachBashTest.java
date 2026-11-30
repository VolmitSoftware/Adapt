package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Pickaxe, second ability: Breach Bash breaks a face of stone with a shield crit. */
class BreachBashTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "pickaxe", SkillPickaxes.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  private static final Id STONE = Id.minecraft("stone");

  @Test
  void aShieldCritIntoStoneBreaksOneByTwoIntoTheInventory() {
    shield.ability(AbilitySlot.SECOND, 1, BreachBash.class);
    wall();
    charge();

    strike();

    assertThat(stoneLeft()).isEqualTo(7);
    assertThat(shield.bench.count(STONE)).isEqualTo(2);
    assertThat(shield.bench.player.hasCooldown(BlockingShields.SHIELD)).isTrue();
  }

  @Test
  void theTopLevelBreaksThreeByThree() {
    shield.ability(AbilitySlot.SECOND, 3, BreachBash.class);
    wall();
    charge();

    strike();

    assertThat(stoneLeft()).isZero();
  }

  @Test
  void crouchingOutOfTheSprintBeforeTheJumpStillBreaches() {
    shield.ability(AbilitySlot.SECOND, 1, BreachBash.class);
    wall();
    shield.shield();
    shield.bench.player.setSprinting(true);
    shield.bench.adapt.post(new PlayerToggleSprintEvent(shield.bench.player, true));
    shield.bench.player.setSprinting(false);
    shield.bench.player.setSneaking(true);
    shield.bench.player.setOnGround(false);
    shield.bench.player.setFallDistance(1F);

    strike();

    assertThat(stoneLeft()).isEqualTo(7);
  }

  @Test
  void aPlainLeftClickBreaksNothing() {
    shield.ability(AbilitySlot.SECOND, 3, BreachBash.class);
    wall();
    shield.shield();

    strike();

    assertThat(stoneLeft()).isEqualTo(9);
  }

  private void wall() {
    for (int x = -1; x <= 1; x++) {
      for (int y = 0; y <= 2; y++) {
        shield.bench.world.set(new BlockPos(x, SignatureBench.Y + y, 2), FakeBlockState.of("stone"));
      }
    }
  }

  private void charge() {
    shield.shield();
    shield.bench.player.setSneaking(true);
    shield.bench.player.setSprinting(true);
    shield.bench.player.setOnGround(false);
    shield.bench.player.setFallDistance(1F);
  }

  private void strike() {
    shield.bench.adapt.post(new PlayerInteractEvent(shield.bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND, FakeItem.empty(),
        shield.bench.world.blockAt(0, SignatureBench.Y + 1, 2), BlockFace.NORTH, new Vec3(0.5D, SignatureBench.Y + 1.5D, 2D),
        UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private int stoneLeft() {
    int count = 0;
    for (int x = -1; x <= 1; x++) {
      for (int y = 0; y <= 2; y++) {
        count += shield.bench.world.blockAt(x, SignatureBench.Y + y, 2).type().equals(STONE) ? 1 : 0;
      }
    }
    return count;
  }
}
