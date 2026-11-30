package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillChronos;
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

/** Axes leading Chronos, third ability: Growth Rings defers the hit that breaks your last bark. */
class GrowthRingsTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillChronos.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void theHitThatBreaksTheLastStackIsPartlyDeferred() {
    axes.bench.ability("axes", "chronos", AbilitySlot.THIRD, 1);
    chop(2);
    double withTwoStacks = hit(10D).damage();
    AxesKit.spendBark(axes.bench.player, AxesKit.barkStacks(axes.bench.player) - 1);

    double breaking = hit(10D).damage();

    assertThat(breaking).isLessThanOrEqualTo(withTwoStacks * (1D - 0.3D * 0.6D) + 1.0E-6D);
  }

  @Test
  void aHitTheBarkHoldsDefersNothingExtra() {
    axes.bench.ability("axes", "chronos", AbilitySlot.THIRD, 3);
    chop(1);
    double small = hit(2D).damage();

    assertThat(small).isGreaterThan(1.5D);
  }

  private void chop(int logs) {
    for (int i = 0; i < logs; i++) {
      axes.chop(2, 61, 0, "oak_log");
    }
  }

  private EntityDamageEvent hit(double damage) {
    return axes.bench.adapt.post(new EntityDamageEvent(axes.bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, FinalDamage.IDENTITY));
  }
}
