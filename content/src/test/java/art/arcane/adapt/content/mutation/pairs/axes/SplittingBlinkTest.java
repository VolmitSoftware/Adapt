package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.ClosedLanding;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Axes leading Rift, third ability: Splitting Blink throws a blocker, or a mob you sneak-hit, back through the void. */
class SplittingBlinkTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving blocker;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillRift.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    for (int z = 0; z <= 10; z++) {
      axes.bench.world.set(0, 60, z, "stone");
    }
    blocker = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void theBlinkPullsUpShortOfTheLava() {
    axes.bench.ability("axes", "rift", AbilitySlot.THIRD, 3);
    axes.bench.world.set(0, 61, 5, "lava");
    raise();
    axes.bench.kit.hit(axes.bench.player, blocker, 4D, false);
    assertThat(blocker.location().z()).isEqualTo(4.5D);
  }

  @Test
  void theAxeCannotSendItsTargetIntoAClosedClaim() {
    axes.bench.ability("axes", "rift", AbilitySlot.THIRD, 3);
    raise();
    ClosedLanding.past(3D, () -> axes.bench.kit.hit(axes.bench.player, blocker, 4D, false));
    assertThat(blocker.location().z()).isEqualTo(2.5D);
  }

  @Test
  void aHitOnARaisedShieldBlinksTheBlockerBack() {
    axes.bench.ability("axes", "rift", AbilitySlot.THIRD, 1);
    raise();

    axes.bench.kit.hit(axes.bench.player, blocker, 4D, false);

    assertThat(blocker.location().z()).isCloseTo(4.5D, within(1.0E-9D));
  }

  @Test
  void theTopLevelBlinksFourBlocks() {
    axes.bench.ability("axes", "rift", AbilitySlot.THIRD, 3);
    raise();

    axes.bench.kit.hit(axes.bench.player, blocker, 4D, false);

    assertThat(blocker.location().z()).isCloseTo(6.5D, within(1.0E-9D));
  }

  @Test
  void anOpenGuardIsNotBlinked() {
    axes.bench.ability("axes", "rift", AbilitySlot.THIRD, 3);

    axes.bench.kit.hit(axes.bench.player, blocker, 4D, false);

    assertThat(blocker.location().z()).isEqualTo(2.5D);
  }

  @Test
  void aSneakingHitOnAZombieHuntingTheAttackerBlinksItBack() {
    axes.bench.ability("axes", "rift", AbilitySlot.THIRD, 1);
    AxesMob hunter = hunter();
    hunter.setTarget(axes.bench.player);
    axes.bench.player.setSneaking(true);

    axes.bench.kit.hit(axes.bench.player, hunter, 4D, false);

    assertThat(hunter.location().z()).isCloseTo(4.5D, within(1.0E-9D));
  }

  @Test
  void anUnsneakedHitOnAZombieHuntingTheAttackerLeavesItInReach() {
    axes.bench.ability("axes", "rift", AbilitySlot.THIRD, 3);
    AxesMob hunter = hunter();
    hunter.setTarget(axes.bench.player);

    axes.bench.kit.hit(axes.bench.player, hunter, 4D, false);

    assertThat(hunter.location().z()).isEqualTo(2.5D);
  }

  @Test
  void aSneakingHitOnAMobHuntingSomeoneElseIsNotBlinked() {
    axes.bench.ability("axes", "rift", AbilitySlot.THIRD, 3);
    AxesMob hunter = hunter();
    hunter.setTarget(MutationKit.zombie(axes.bench.world, 5.5D, 61D, 5.5D));
    axes.bench.player.setSneaking(true);

    axes.bench.kit.hit(axes.bench.player, hunter, 4D, false);

    assertThat(hunter.location().z()).isEqualTo(2.5D);
  }

  @Test
  void aSneakingHitOnAPlayerWithoutARaisedShieldIsNotBlinked() {
    axes.bench.ability("axes", "rift", AbilitySlot.THIRD, 3);
    FakePlayer rival = axes.bench.platform.player("Rival", 0.5D, 61D, 2.5D);
    axes.bench.player.setSneaking(true);

    axes.bench.kit.hit(axes.bench.player, rival, 4D, false);

    assertThat(rival.location().z()).isEqualTo(2.5D);
  }

  @Test
  void aWallStopsTheBlinkAtTheWall() {
    axes.bench.ability("axes", "rift", AbilitySlot.THIRD, 3);
    axes.bench.world.set(0, 61, 5, "stone");
    axes.bench.world.set(0, 62, 5, "stone");
    raise();

    axes.bench.kit.hit(axes.bench.player, blocker, 4D, false);

    assertThat(blocker.location().z()).isCloseTo(4.5D, within(1.0E-9D));
  }

  @Test
  void aSecondSneakingHitInsideTheCooldownDoesNothing() {
    axes.bench.ability("axes", "rift", AbilitySlot.THIRD, 1);
    AxesMob hunter = hunter();
    hunter.setTarget(axes.bench.player);
    axes.bench.player.setSneaking(true);

    axes.bench.kit.hit(axes.bench.player, hunter, 4D, false);
    hunter.teleport(new Loc(axes.bench.world, 0.5D, 61D, 2.5D), null);
    axes.bench.kit.hit(axes.bench.player, hunter, 4D, false);

    assertThat(hunter.location().z()).isEqualTo(2.5D);
  }

  private AxesMob hunter() {
    blocker.remove();
    AxesMob hunter = axes.bench.world.add(new AxesMob(Id.minecraft("zombie"), new Loc(axes.bench.world, 0.5D, 61D, 2.5D)));
    hunter.trait(EntityTrait.MONSTER);
    hunter.trait(EntityTrait.ENEMY);
    return hunter;
  }

  private void raise() {
    blocker.setHandRaised(true);
    blocker.setActiveItem(FakeItem.of("shield"));
  }
}
