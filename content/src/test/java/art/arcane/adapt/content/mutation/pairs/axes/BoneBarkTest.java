package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Axes leading Trag'Oul, third ability: Bone Bark spends bark in place of bones on a heavy hit. */
class BoneBarkTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillTragOul.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aHeavyHitSpendsBarkAndIsCut() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.THIRD, 1);
    bark();
    int stacks = AxesKit.barkStacks(axes.bench.player);

    double hurt = hit(10D).damage();

    assertThat(hurt).isCloseTo(7D, within(1.0E-9D));
    assertThat(AxesKit.barkStacks(axes.bench.player)).isEqualTo(stacks - 1);
  }

  @Test
  void theTopLevelTakesHalfAndALightHitTakesNothing() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.THIRD, 3);
    bark();

    assertThat(hit(2D).damage()).isEqualTo(2D);
    assertThat(hit(10D).damage()).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void bonesInTheInventoryLeaveTheBarkAlone() {
    axes.bench.ability("axes", "tragoul", AbilitySlot.THIRD, 3);
    bark();
    axes.bench.player.inventory().setItem(10, new FakeItem(Id.minecraft("bone"), 4));

    assertThat(hit(10D).damage()).isEqualTo(10D);
  }

  private void bark() {
    for (int i = 0; i < 3; i++) {
      axes.chop(2, 61, 0, "oak_log");
    }
  }

  private EntityDamageEvent hit(double damage) {
    return axes.bench.adapt.post(new EntityDamageEvent(axes.bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, FinalDamage.IDENTITY));
  }
}
