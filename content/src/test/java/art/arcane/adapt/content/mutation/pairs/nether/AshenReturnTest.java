package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AshenReturnTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillRift.class, "rift");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aBlockedLandingKeepsThePearl() {
    nether.learn(AbilitySlot.FIRST, 3, AshenReturn.class);
    standOnStone();
    nether.bench.player.inventory().addItem(FakeItem.of("ender_pearl"));
    wade();
    nether.bench.player.setHealth(4D);
    nether.bench.world.set(0, SignatureBench.Y + 1, 0, "stone");
    assertThat(lava(2D).isCancelled()).isFalse();
    assertThat(nether.bench.count(AshenReturn.ENDER_PEARL)).isOne();
  }

  @Test
  void aBurningLandingKeepsThePearl() {
    nether.learn(AbilitySlot.FIRST, 3, AshenReturn.class);
    standOnStone();
    nether.bench.player.inventory().addItem(FakeItem.of("ender_pearl"));
    wade();
    nether.bench.player.setHealth(4D);
    nether.bench.world.set(0, SignatureBench.Y, 0, "fire");
    assertThat(lava(2D).isCancelled()).isFalse();
    assertThat(nether.bench.count(AshenReturn.ENDER_PEARL)).isOne();
  }

  @Test
  void aRemovedLandingKeepsThePearl() {
    nether.learn(AbilitySlot.FIRST, 3, AshenReturn.class);
    standOnStone();
    nether.bench.player.inventory().addItem(FakeItem.of("ender_pearl"));
    wade();
    nether.bench.player.setHealth(4D);
    nether.bench.world.set(0, SignatureBench.Y - 1, 0, "air");
    assertThat(lava(2D).isCancelled()).isFalse();
    assertThat(nether.bench.count(AshenReturn.ENDER_PEARL)).isOne();
  }

  @Test
  void burningLowInLavaBlinksYouBackForAPearl() {
    nether.learn(AbilitySlot.FIRST, 1, AshenReturn.class);
    standOnStone();
    nether.bench.player.inventory().addItem(FakeItem.of("ender_pearl"));
    wade();
    nether.bench.player.setHealth(4D);

    assertThat(lava(2D).isCancelled()).isTrue();
    assertThat(nether.bench.player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(nether.bench.count(AshenReturn.ENDER_PEARL)).isZero();
  }

  @Test
  void healthyPlayersBurnOn() {
    nether.learn(AbilitySlot.FIRST, 3, AshenReturn.class);
    standOnStone();
    nether.bench.player.inventory().addItem(FakeItem.of("ender_pearl"));
    wade();
    nether.bench.player.setHealth(18D);

    assertThat(lava(2D).isCancelled()).isFalse();
  }

  @Test
  void withoutAPearlThereIsNoBlink() {
    nether.learn(AbilitySlot.FIRST, 3, AshenReturn.class);
    standOnStone();
    wade();
    nether.bench.player.setHealth(4D);

    assertThat(lava(2D).isCancelled()).isFalse();
  }

  private void standOnStone() {
    nether.bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("stone"));
    nether.bench.player.setOnGround(true);
    nether.step(nether.bench.player);
  }

  private void wade() {
    nether.bench.player.setOnGround(false);
    nether.bench.player.moveTo(new Loc(nether.bench.world, 6.5D, SignatureBench.Y, 0.5D));
  }

  private EntityDamageEvent lava(double damage) {
    return nether.bench.adapt.post(new EntityDamageEvent(nether.bench.player, DamageCause.LAVA, Id.minecraft("lava"), damage,
        FinalDamage.IDENTITY));
  }
}
