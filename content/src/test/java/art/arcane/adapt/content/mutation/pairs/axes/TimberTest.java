package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Kinetics, second ability: Timber flings an axe kill along the swing into the creatures behind it. */
class TimberTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillKinetics.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void anAxeKillFlingsTheBodyIntoTheCreatureBehindIt() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.SECOND, 1);
    FakeLiving body = zombie(2.5D);
    FakeLiving behind = zombie(4.5D);

    axes.kill(body);
    axes.bench.advance(20);

    assertThat(behind.damageTaken()).isEqualTo(4D);
    assertThat(behind.hasEffect(SLOWNESS)).isTrue();
    assertThat(behind.effect(SLOWNESS).amplifier()).isEqualTo(1);
  }

  @Test
  void theKillingBlowsOverkillRidesOnTheBodyAndLevelsAddMore() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.SECOND, 3);
    FakeLiving body = zombie(2.5D);
    body.setHealth(5D);
    FakeLiving behind = zombie(4.5D);

    axes.bench.kit.hit(axes.bench.player, body, 12D, false);
    axes.kill(body);
    axes.bench.advance(20);

    assertThat(behind.damageTaken()).isEqualTo(7D + 8D);
  }

  @Test
  void onlyAMeleeAxeKillFlings() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.SECOND, 1);
    FakeLiving behind = zombie(4.5D);

    axes.bench.player.holding(FakeItem.tool("iron_sword", 250));
    axes.kill(zombie(2.5D));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    FakeLiving shot = zombie(2.5D);
    axes.bench.adapt.post(new EntityDeathEvent(shot, axes.bench.player, axes.thrown("iron_axe"), axes.bench.player,
        DamageCause.PROJECTILE, List.of(), 0));
    axes.bench.advance(20);

    assertThat(behind.damageTaken()).isZero();
  }

  @Test
  void theStruckCapHolds() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.SECOND, 1);
    FakeLiving body = zombie(2.5D);
    List<FakeLiving> line = new ArrayList<>();
    for (int i = 0; i < 6; i++) {
      line.add(zombie(3.5D + i * 0.6D));
    }

    axes.kill(body);
    axes.bench.advance(20);

    assertThat(line.stream().filter((FakeLiving zombie) -> zombie.damageTaken() > 0D).count()).isEqualTo(4L);
  }

  @Test
  void aCreatureTheBodyKillsIsNotFlung() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.SECOND, 1);
    FakeLiving body = zombie(2.5D);
    FakeLiving second = zombie(4.5D);
    List<AdaptEffectEvent> flings = axes.cues(AxesDeclarations.CUE_TIMBER_FLING);
    axes.bench.adapt.bus().register(new Object(), EntityDamageByEntityEvent.class, (EntityDamageByEntityEvent e) -> {
      if (e.entity().equals(second)) {
        axes.kill(second);
      }
    });

    axes.kill(body);
    axes.bench.advance(20);

    assertThat(second.damageTaken()).isPositive();
    assertThat(flings).hasSize(1);
  }

  @Test
  void theLootStaysAtTheDeathSpotOnce() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.SECOND, 1);
    FakeLiving body = zombie(2.5D);
    zombie(4.5D);

    EntityDeathEvent death = axes.bench.adapt.post(new EntityDeathEvent(body, axes.bench.player, axes.bench.player,
        axes.bench.player, DamageCause.ENTITY_ATTACK, List.of(FakeItem.of("rotten_flesh")), 5));
    axes.bench.advance(20);

    assertThat(death.drops()).hasSize(1);
    assertThat(death.droppedExp()).isEqualTo(5);
    assertThat(axes.bench.count(Id.minecraft("item"))).isZero();
  }

  @Test
  void withoutTheAbilityNothingIsFlung() {
    axes.bench.kit.mutate("axes", "kinetics");
    FakeLiving behind = zombie(4.5D);

    axes.kill(zombie(2.5D));
    axes.bench.advance(20);

    assertThat(behind.damageTaken()).isZero();
  }

  private FakeLiving zombie(double z) {
    return MutationKit.zombie(axes.bench.world, 0.5D, 61D, z);
  }
}
