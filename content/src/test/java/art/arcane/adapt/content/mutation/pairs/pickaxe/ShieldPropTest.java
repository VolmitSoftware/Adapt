package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Blocking, second ability: Shield Prop catches falling gravel on your shield. */
class ShieldPropTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillBlocking.class));
    bench.kit.mutate("pickaxe", "blocking");
    PickaxeKit.pickaxe(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void gravelLandingOnYouDropsAsAnItem() {
    bench.kit.learn("pickaxe", "blocking", AbilitySlot.SECOND, 1);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));

    assertThat(land().isCancelled()).isTrue();
    assertThat(bench.count(Id.minecraft("gravel"))).isEqualTo(1);
  }

  @Test
  void withoutAShieldTheGravelLands() {
    bench.kit.learn("pickaxe", "blocking", AbilitySlot.SECOND, 3);

    assertThat(land().isCancelled()).isFalse();
  }

  private EntityChangeBlockEvent land() {
    FakeEntity falling = bench.world.add(new FakeEntity(Id.minecraft("falling_block"), new Loc(bench.world, 0.5D, 62D, 0.5D)));
    return bench.adapt.post(new EntityChangeBlockEvent(falling, bench.world.blockAt(0, SignatureBench.Y, 0),
        FakeBlockState.of("gravel")));
  }
}
