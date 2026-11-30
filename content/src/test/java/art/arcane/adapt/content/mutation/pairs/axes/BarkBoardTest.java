package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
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

/** Axes leading Blocking, second ability: Bark Board spends bark in place of shield durability. */
class BarkBoardTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillBlocking.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    ItemRef shield = FakeItem.tool("shield", 336);
    shield.setDamage(20);
    axes.bench.player.inventory().setOffHand(shield);
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aBlockAtTheTopLevelSpendsBarkAndMendsTheShield() {
    axes.bench.ability("axes", "blocking", AbilitySlot.SECOND, 3);
    bark();
    int stacks = AxesKit.barkStacks(axes.bench.player);

    block(3D);

    assertThat(AxesKit.barkStacks(axes.bench.player)).isEqualTo(stacks - 1);
    assertThat(axes.bench.player.inventory().offHand().damage()).isEqualTo(16);
  }

  @Test
  void theFirstLevelSpendsOneStackPerThreeBlocks() {
    axes.bench.ability("axes", "blocking", AbilitySlot.SECOND, 1);
    bark();
    int stacks = AxesKit.barkStacks(axes.bench.player);

    block(1D);
    block(1D);
    assertThat(AxesKit.barkStacks(axes.bench.player)).isEqualTo(stacks);
    block(1D);

    assertThat(AxesKit.barkStacks(axes.bench.player)).isEqualTo(stacks - 1);
  }

  @Test
  void withoutBarkTheShieldIsLeftAlone() {
    axes.bench.ability("axes", "blocking", AbilitySlot.SECOND, 3);

    block(3D);

    assertThat(axes.bench.player.inventory().offHand().damage()).isEqualTo(20);
  }

  private void bark() {
    for (int i = 0; i < 3; i++) {
      axes.chop(2, 61, 0, "oak_log");
    }
  }

  private void block(double damage) {
    axes.bench.player.setBlocking(true);
    axes.bench.adapt.post(new EntityDamageByEntityEvent(axes.bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
    axes.bench.advance(1);
    axes.bench.player.setBlocking(false);
  }
}
