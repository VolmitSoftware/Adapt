package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class EmberBleedTest {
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
  void aBleedPulseFromABurningWielderSetsTheTargetAlight() {
    nether.learn(AbilitySlot.FIRST, 1, EmberBleed.class);
    FakeLiving zombie = opened();

    magic(zombie);

    assertThat(zombie.fireTicks()).isBetween(1, 20);
  }

  @Test
  void theTopLevelBurnsLonger() {
    nether.learn(AbilitySlot.FIRST, 3, EmberBleed.class);
    FakeLiving zombie = opened();

    magic(zombie);

    assertThat(zombie.fireTicks()).isGreaterThanOrEqualTo(60);
  }

  @Test
  void aTargetThatIsNotBleedingDoesNotIgnite() {
    nether.learn(AbilitySlot.FIRST, 3, EmberBleed.class);
    nether.bench.player.setFireTicks(100);
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);

    magic(zombie);

    assertThat(zombie.fireTicks()).isZero();
  }

  private FakeLiving opened() {
    NetherBench.disable(Id.adapt("nether/magma_skin"));
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250));
    nether.bench.player.setFireTicks(100);
    FakeLiving zombie = nether.zombie(1.5D, 1.5D);
    nether.bench.kit.hit(nether.bench.player, zombie, 2D, false);
    zombie.setFireTicks(0);
    return zombie;
  }

  private void magic(FakeLiving zombie) {
    nether.bench.adapt.post(new EntityDamageByEntityEvent(zombie, nether.bench.player, nether.bench.player, DamageCause.MAGIC,
        Id.minecraft("magic"), 1D, false, FinalDamage.IDENTITY));
    nether.bench.advance(1);
  }

  @Test
  void openingCutIsACriticalButDoesNotMultiplyEverySwing() {
    nether.learn(AbilitySlot.FIRST, 3, EmberBleed.class);
    NetherBench.disable(Id.adapt("nether/magma_skin"));
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250));
    nether.bench.player.setFireTicks(100);
    FakeLiving foe = nether.zombie(1.5D, 1.5D);

    EntityDamageByEntityEvent first = nether.bench.kit.hit(nether.bench.player, foe, 4D, false);
    EntityDamageByEntityEvent second = nether.bench.kit.hit(nether.bench.player, foe, 4D, false);

    assertThat(first.damage()).isEqualTo(6D);
    assertThat(CritMarks.isCritical(first)).isTrue();
    assertThat(second.damage()).isEqualTo(4D);
    assertThat(CritMarks.isCritical(second)).isFalse();
  }

  @Test
  void anOrdinaryCriticalDoesNotGetMultipliedTwice() {
    nether.learn(AbilitySlot.FIRST, 3, EmberBleed.class);
    NetherBench.disable(Id.adapt("nether/magma_skin"));
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250));
    nether.bench.player.setFireTicks(100);

    EntityDamageByEntityEvent hit = nether.bench.kit.hit(nether.bench.player, nether.zombie(1.5D, 1.5D), 6D, true);

    assertThat(hit.damage()).isEqualTo(6D);
  }
}
