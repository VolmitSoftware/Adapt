package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Unarmed, second ability: Empty Handed lets bare hand hits Sunder right after a throw. */
class EmptyHandedTest {
  private static final Id IRON_AXE = Id.minecraft("iron_axe");
  private static final Id STONE_AXE = Id.minecraft("stone_axe");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillUnarmed.class));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aPunchAfterAThrowSunders() {
    axes.bench.ability("axes", "unarmed", AbilitySlot.SECOND, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    throwAxe();
    axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);

    assertThat(AxesKit.sunderStacks(axes.bench.player, zombie)).isEqualTo(1);
  }

  @Test
  void twoPunchesStackTwice() {
    axes.bench.ability("axes", "unarmed", AbilitySlot.SECOND, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    throwAxe();
    axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);
    axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);

    assertThat(AxesKit.sunderStacks(axes.bench.player, zombie)).isEqualTo(2);
  }

  @Test
  void aPunchWithoutAThrowDoesNot() {
    axes.bench.ability("axes", "unarmed", AbilitySlot.SECOND, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);

    assertThat(AxesKit.sunderStacks(axes.bench.player, zombie)).isZero();
  }

  @Test
  void aWorldsplitterAxeThatComesBackLeavesTheHandFreeToPunch() {
    axes.bench.ability("axes", "unarmed", AbilitySlot.SECOND, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    axes.bench.upgrade("axes", Worldsplitter.class, 1);
    axes.bench.player.holding(FakeItem.tool(IRON_AXE, 250));
    ProjectileRef ball = axes.worldsplitterThrow();
    ((FakeEntity) ball).moveTo(new Loc(axes.bench.world, 10.5D, 61D, -6.5D));

    axes.land(ball, axes.bench.world.blockAt(10, 60, -7));
    axes.bench.advance(2);
    axes.bench.kit.hit(axes.bench.player, zombie, 1D, false);

    assertThat(axes.bench.player.inventory().mainHand().isEmpty()).isTrue();
    assertThat(axes.bench.count(IRON_AXE)).isEqualTo(1);
    assertThat(AxesKit.sunderStacks(axes.bench.player, zombie)).isEqualTo(1);
  }

  @Test
  void anotherAxeTakenUpBeforeTheThrownOneLandsStaysInHand() {
    axes.bench.ability("axes", "unarmed", AbilitySlot.SECOND, 1);
    axes.bench.upgrade("axes", Worldsplitter.class, 1);
    axes.bench.player.holding(FakeItem.tool(IRON_AXE, 250));
    ProjectileRef ball = axes.worldsplitterThrow();
    PlayerInventoryRef inventory = axes.bench.player.inventory();
    int other = (inventory.heldSlot() + 1) % 9;
    inventory.setItem(other, FakeItem.tool(STONE_AXE, 131));
    inventory.setHeldSlot(other);
    ((FakeEntity) ball).moveTo(new Loc(axes.bench.world, 10.5D, 61D, -6.5D));

    axes.land(ball, axes.bench.world.blockAt(10, 60, -7));
    axes.bench.advance(2);

    assertThat(inventory.mainHand().type()).isEqualTo(STONE_AXE);
  }

  private void throwAxe() {
    axes.thrown("iron_axe");
    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
