package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillTaming;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Taming, third ability: Rhythm Mend heals your pet with each repair. */
class RhythmMendTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PickaxeMob wolf;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillTaming.class));
    bench.kit.mutate("pickaxe", "taming");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", EternalPick.class, 1);
    wolf = PickaxeMob.pet(bench.platform, bench.player, 3.5D, 0.5D);
    wolf.setHealth(10D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aNaturalOreStrikePaysOutWithoutARepairRoll() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.THIRD, 3);
    PickaxeKit.mine(bench, bench.world.set(2, 58, 2, "diamond_ore").blockAt(2, 58, 2));
    assertThat(wolf.health()).isEqualTo(18D);
  }

  @Test
  void aRepairHealsTheHurtPet() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.THIRD, 1);

    mineWithRepair(2D);

    assertThat(wolf.health()).isEqualTo(11D);
  }

  @Test
  void theThreadNamesThePetAndItsHeight() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.THIRD, 1);
    List<AdaptEffectEvent> threads = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_HEAL_THREAD);

    mineWithRepair(2D);

    assertThat(threads).singleElement().satisfies((AdaptEffectEvent thread) -> {
      assertThat(thread.entity()).isSameAs(bench.player);
      assertThat(thread.args().entity("target", null)).isEqualTo(wolf.uuid());
      assertThat(thread.args().number("height", 0D)).isEqualTo(wolf.height());
    });
  }

  @Test
  void miningWithoutARepairHealsNothing() {
    bench.kit.learn("pickaxe", "taming", AbilitySlot.THIRD, 3);

    mineWithRepair(0D);

    assertThat(wolf.health()).isEqualTo(10D);
  }

  private void mineWithRepair(double restored) {
    bench.breakBlock(bench.world.set(2, 58, 2, "stone").blockAt(2, 58, 2));
    AdaptApi.players().find(bench.player).orElseThrow().addStat(PickaxeSignals.REPAIR_RHYTHM_STAT, restored);
    bench.advance(4);
  }
}
