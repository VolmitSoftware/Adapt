package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Enchanting, second ability: Mending Pact pulls orbs in when the pact catches. */
class MendingPactTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeEntity orb;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillEnchanting.class));
    bench.kit.mutate("pickaxe", "enchanting");
    orb = bench.world.add(new FakeEntity(Id.minecraft("experience_orb"), new Loc(bench.world, 5.5D, 61D, 0.5D))
        .trait(EntityTrait.EXPERIENCE_ORB));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aCaughtMendingPickaxePullsNearbyOrbsIn() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.SECOND, 1);
    bench.player.holding(FakeItem.tool("diamond_pickaxe", 100).enchant("mending", 1));

    PickaxeKit.pactCatch(bench);

    assertThat(orb.location().distance(bench.player.location())).isLessThan(1D);
  }

  @Test
  void aPickaxeWithoutMendingLeavesTheOrbs() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.SECOND, 3);
    bench.player.holding(FakeItem.tool("diamond_pickaxe", 100));

    PickaxeKit.pactCatch(bench);

    assertThat(orb.location().x()).isEqualTo(5.5D);
  }
}
