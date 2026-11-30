package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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

/** Axes leading Swords, second ability: Axe Riposte lets an axe take the riposte and Sunder the target. */
class AxeRiposteTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillSwords.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    axes.bench.player.inventory().setOffHand(FakeItem.of("shield"));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void anAxeHitAfterABlockGetsTheRiposteAndSunder() {
    axes.bench.ability("axes", "swords", AbilitySlot.SECOND, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    block();

    double riposte = axes.bench.kit.hit(axes.bench.player, zombie, 10D, false).damage();

    assertThat(riposte).isGreaterThan(10D);
    assertThat(AxesKit.sunderStacks(axes.bench.player, zombie)).isEqualTo(2);
    assertThat(axes.bench.kit.hit(axes.bench.player, zombie, 10D, false).damage()).isEqualTo(10D);
  }

  @Test
  void theTopLevelFillsTheSunderCap() {
    axes.bench.ability("axes", "swords", AbilitySlot.SECOND, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    block();

    axes.bench.kit.hit(axes.bench.player, zombie, 10D, false);

    assertThat(AxesKit.sunderStacks(axes.bench.player, zombie)).isEqualTo(AxesKit.sunderCap(axes.bench.player));
  }

  @Test
  void withoutABlockTheAxeHitsPlain() {
    axes.bench.ability("axes", "swords", AbilitySlot.SECOND, 3);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    assertThat(axes.bench.kit.hit(axes.bench.player, zombie, 10D, false).damage()).isEqualTo(10D);
  }

  private void block() {
    axes.bench.player.setBlocking(true);
    axes.bench.adapt.post(new EntityDamageByEntityEvent(axes.bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
    axes.bench.player.setBlocking(false);
  }
}
