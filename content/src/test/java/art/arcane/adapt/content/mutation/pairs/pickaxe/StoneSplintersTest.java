package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Ranged, first ability: Stone Splinters fires shards from bored stone at hostiles. */
class StoneSplintersTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillRanged.class));
    bench.kit.mutate("pickaxe", "ranged");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Earthshaker.class, 1);
    bench.player.setSneaking(true);
    bench.world.set(0, 60, 1, "stone").set(0, 61, 1, "stone");
    zombie = MutationKit.zombie(bench.world, 0.5D, 61D, 6.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBoredFaceShootsTheNearestHostile() {
    bench.kit.learn("pickaxe", "ranged", AbilitySlot.FIRST, 1);
    bench.handler("pickaxe", "ranged", AbilitySlot.FIRST, StoneSplinters.class).getConfig().oneInByLevel = new int[]{1, 1, 1};

    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 1));

    assertThat(zombie.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void withoutTheAbilityTheBoreShootsNothing() {

    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 1));

    assertThat(zombie.damageTaken()).isZero();
  }
}
