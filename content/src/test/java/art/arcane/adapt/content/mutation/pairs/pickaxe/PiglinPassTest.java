package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.nether.NetherPiglinBroker;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Nether, second ability: Piglin Pass keeps piglins calm while you mine their gold. */
class PiglinPassTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PickaxeMob piglin;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillNether.class));
    bench.kit.mutate("pickaxe", "nether");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "nether", NetherPiglinBroker.class, 1);
    piglin = bench.world.add(new PickaxeMob(Id.minecraft("piglin"), new Loc(bench.world, 4.5D, 61D, 0.5D)));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void miningNetherGoldDoesNotAngerThePiglin() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.SECOND, 1);

    bench.breakBlock(bench.world.set(2, 60, 2, "nether_gold_ore").blockAt(2, 60, 2));

    assertThat(target().isCancelled()).isTrue();
  }

  @Test
  void gildedBlackstoneWaitsForTheSecondLevel() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.SECOND, 1);

    bench.breakBlock(bench.world.set(2, 60, 2, "gilded_blackstone").blockAt(2, 60, 2));

    assertThat(target().isCancelled()).isFalse();
  }

  private EntityTargetEvent target() {
    return bench.adapt.post(new EntityTargetEvent(piglin, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }
}
