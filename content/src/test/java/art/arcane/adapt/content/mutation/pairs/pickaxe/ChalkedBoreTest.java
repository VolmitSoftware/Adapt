package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.content.input.FakeBindings;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Architect, second ability: Chalked Bore cuts along a chalk guide. */
class ChalkedBoreTest {
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillArchitect.class));
    bench.kit.mutate("pickaxe", "architect");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Earthshaker.class, 1);
    PickaxeKit.learn(bench, "architect", MasterBuilder.class, 1);
    ItemRef wand = ChalkWandItem.create(ChalkWandItem.Tool.STRAIGHTEDGE);
    ChalkWandItem.writePlan(wand, new ChalkWandItem.Plan(bench.world.uid(),
        List.of(new ChalkWandItem.Point(0, 60, 3), new ChalkWandItem.Point(9, 60, 3)), ChalkWandItem.Plane.XZ));
    bench.player.inventory().setOffHand(wand);
    bench.player.setSneaking(true);
    for (int x = 0; x <= 9; x++) {
      bench.world.set(x, 60, 3, "stone");
    }
  }

  @AfterEach
  void stop() {
    bench.close();
    FakeBindings.uninstall();
  }

  @Test
  void withTheStanceOnItsOwnKeyTheKeyBoresAndSneakingAloneDoesNot() {
    bench.kit.learn("pickaxe", "architect", AbilitySlot.SECOND, 1);
    FakeBindings keys = FakeBindings.install();
    keys.rebind(PickaxesDeclarations.Bindings.MINING_STANCE);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 3));
    assertThat(bench.world.blockAt(2, 60, 3).type()).isEqualTo(STONE);

    bench.world.set(0, 60, 3, "stone");
    bench.player.setSneaking(false);
    keys.press(bench.player, PickaxesDeclarations.Bindings.MINING_STANCE);
    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 3));

    assertThat(bench.world.blockAt(4, 60, 3).isAir()).isTrue();
  }

  @Test
  void sneakMiningOnTheGuideBoresTheNextFourGuideBlocks() {
    bench.kit.learn("pickaxe", "architect", AbilitySlot.SECOND, 1);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 3));

    assertThat(bench.world.blockAt(4, 60, 3).isAir()).isTrue();
    assertThat(bench.world.blockAt(5, 60, 3).type()).isEqualTo(STONE);
  }

  @Test
  void theTopLevelBoresTwelveSoTheWholeGuideOpens() {
    bench.kit.learn("pickaxe", "architect", AbilitySlot.SECOND, 3);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 3));

    assertThat(bench.world.blockAt(9, 60, 3).isAir()).isTrue();
  }

  @Test
  void withoutTheAbilityOnlyTheSwungBlockBreaks() {

    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 3));

    assertThat(bench.world.blockAt(2, 60, 3).type()).isEqualTo(STONE);
  }
}
