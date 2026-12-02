package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.input.FakeBindings;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class GhastSplitterTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillAxes.class, "axes");
  }

  @AfterEach
  void stop() {
    FakeBindings.uninstall();
    nether.close();
  }

  @Test
  void aReboundSplitKeySplitsANearbyFireball() {
    FakeBindings keys = keyed();
    keys.rebind(NetherDeclarations.Bindings.FIREBALL_SPLIT);
    nether.learn(AbilitySlot.THIRD, 1, GhastSplitter.class);
    nether.bench.player.holding(FakeItem.tool("iron_axe", 250));
    FakeProjectile fireball = nether.fireball(new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1D, 2D));

    keys.press(nether.bench.player, NetherDeclarations.Bindings.FIREBALL_SPLIT);
    nether.bench.advance(1);

    assertThat(fireball.isValid()).isFalse();
  }

  @Test
  void aVanillaSwingLeavesTheSplitToAReboundKey() {
    FakeBindings.install().rebind(NetherDeclarations.Bindings.FIREBALL_SPLIT);
    nether.learn(AbilitySlot.THIRD, 1, GhastSplitter.class);
    nether.bench.player.holding(FakeItem.tool("iron_axe", 250));
    FakeProjectile fireball = nether.fireball(new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1D, 2D));

    swing();

    assertThat(fireball.isValid()).isTrue();
  }

  @Test
  void theReboundSplitKeyStillNeedsAnAxe() {
    FakeBindings keys = keyed();
    keys.rebind(NetherDeclarations.Bindings.FIREBALL_SPLIT);
    nether.learn(AbilitySlot.THIRD, 3, GhastSplitter.class);
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakeProjectile fireball = nether.fireball(new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1D, 2D));

    keys.press(nether.bench.player, NetherDeclarations.Bindings.FIREBALL_SPLIT);
    nether.bench.advance(1);

    assertThat(fireball.isValid()).isTrue();
  }

  @Test
  void aSwingSplitsANearbyFireball() {
    nether.learn(AbilitySlot.THIRD, 1, GhastSplitter.class);
    nether.bench.player.holding(FakeItem.tool("iron_axe", 250));
    FakeProjectile fireball = nether.fireball(new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1D, 2D));

    swing();

    assertThat(fireball.isValid()).isFalse();
  }

  @Test
  void onTheDefaultKeyTheVanillaSwingStillSplits() {
    FakeBindings keys = keyed();
    nether.learn(AbilitySlot.THIRD, 1, GhastSplitter.class);
    nether.bench.player.holding(FakeItem.tool("iron_axe", 250));
    FakeProjectile fireball = nether.fireball(new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1D, 2D));

    keys.press(nether.bench.player, NetherDeclarations.Bindings.FIREBALL_SPLIT);
    nether.bench.advance(1);
    assertThat(fireball.isValid()).isTrue();
    swing();

    assertThat(fireball.isValid()).isFalse();
  }

  @Test
  void theSplitKeyBelongsToGhastSplitter() {
    GhastSplitter splitter = nether.learn(AbilitySlot.THIRD, 1, GhastSplitter.class);

    assertThat(NetherDeclarations.Bindings.FIREBALL_SPLIT.ownedBy(splitter.getId())).isTrue();
  }

  @Test
  void theFirstLevelOnlyReachesTwoBlocks() {
    nether.learn(AbilitySlot.THIRD, 1, GhastSplitter.class);
    nether.bench.player.holding(FakeItem.tool("iron_axe", 250));
    FakeProjectile fireball = nether.fireball(new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1D, 4D));

    swing();

    assertThat(fireball.isValid()).isTrue();
  }

  @Test
  void aSwordSwingDoesNothing() {
    nether.learn(AbilitySlot.THIRD, 3, GhastSplitter.class);
    nether.bench.player.holding(FakeItem.tool("iron_sword", 250));
    FakeProjectile fireball = nether.fireball(new Loc(nether.bench.world, 0.5D, SignatureBench.Y + 1D, 2D));

    swing();

    assertThat(fireball.isValid()).isTrue();
  }

  private FakeBindings keyed() {
    nether.close();
    FakeBindings keys = FakeBindings.install();
    nether = new NetherBench(data, SkillAxes.class, "axes");
    return keys;
  }

  private void swing() {
    nether.bench.adapt.post(new PlayerAnimationEvent(nether.bench.player, PlayerAnimationEvent.Animation.ARM_SWING));
  }
}
