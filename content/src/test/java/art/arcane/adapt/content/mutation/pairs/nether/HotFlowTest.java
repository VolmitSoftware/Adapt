package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class HotFlowTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillSwords.class, "swords");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void burningSwordHitsBuildAFlowThatFireDoesNotBreak() {
    HotFlow ability = nether.learn(AbilitySlot.THIRD, 1, HotFlow.class);
    build();
    assertThat(ability.stacks(nether.bench.player)).isEqualTo(2);

    hurt(DamageCause.FIRE_TICK, "on_fire");

    assertThat(ability.stacks(nether.bench.player)).isEqualTo(2);
  }

  @Test
  void otherDamageBreaksTheFlow() {
    HotFlow ability = nether.learn(AbilitySlot.THIRD, 3, HotFlow.class);
    build();

    hurt(DamageCause.FALL, "fall");

    assertThat(ability.stacks(nether.bench.player)).isZero();
  }

  @Test
  void coldHitsBuildNothing() {
    HotFlow ability = nether.learn(AbilitySlot.THIRD, 3, HotFlow.class);
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);

    nether.bench.kit.hit(nether.bench.player, zombie, 2D, false);

    assertThat(ability.stacks(nether.bench.player)).isZero();
  }

  private void build() {
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250));
    nether.bench.player.setFireTicks(200);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);
    nether.bench.kit.hit(nether.bench.player, zombie, 2D, false);
    nether.bench.kit.hit(nether.bench.player, zombie, 2D, false);
  }

  private void hurt(DamageCause cause, String type) {
    nether.bench.adapt.post(new EntityDamageEvent(nether.bench.player, cause, Id.minecraft(type), 1D, FinalDamage.IDENTITY));
  }
}
