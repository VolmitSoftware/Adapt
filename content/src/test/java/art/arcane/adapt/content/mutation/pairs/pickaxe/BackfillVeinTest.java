package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Architect, third ability: Backfill Vein seals the holes a vein leaves. */
class BackfillVeinTest {
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillArchitect.class));
    bench.kit.mutate("pickaxe", "architect");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Motherlode.class, 1);
    bench.player.setSneaking(true);
    bench.player.inventory().setItem(20, new FakeItem(COBBLESTONE, 10));
    bench.world.set(0, 58, 2, "iron_ore").set(1, 58, 2, "iron_ore").set(2, 58, 2, "iron_ore");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theVeinHolesAreFilledWithCobblestoneFromTheInventory() {
    bench.kit.learn("pickaxe", "architect", AbilitySlot.THIRD, 1);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 58, 2));

    assertThat(bench.world.blockAt(1, 58, 2).type()).isEqualTo(COBBLESTONE);
    assertThat(bench.world.blockAt(2, 58, 2).type()).isEqualTo(COBBLESTONE);
    assertThat(bench.count(COBBLESTONE)).isEqualTo(8);
  }

  @Test
  void aFilledHoleCountsAsPlacedSoMiningItAgainPaysNoXp() {
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    bench.kit.learn("pickaxe", "architect", AbilitySlot.THIRD, 1);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 58, 2));

    assertThat(bench.world.blockAt(1, 58, 2).type()).isEqualTo(COBBLESTONE);
    assertThat(XpProvenance.isPlayerPlaced(bench.world.blockAt(1, 58, 2))).isTrue();
    assertThat(XpProvenance.isPlayerPlaced(bench.world.blockAt(2, 58, 2))).isTrue();
  }

  @Test
  void withoutCobblestoneTheHolesStayOpen() {
    bench.kit.learn("pickaxe", "architect", AbilitySlot.THIRD, 3);
    bench.player.inventory().clear(20);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 58, 2));

    assertThat(bench.world.blockAt(1, 58, 2).isAir()).isTrue();
  }

  @Test
  void withoutTheAbilityNothingIsFilled() {

    PickaxeKit.mine(bench, bench.world.blockAt(0, 58, 2));

    assertThat(bench.world.blockAt(1, 58, 2).isAir()).isTrue();
    assertThat(bench.count(COBBLESTONE)).isEqualTo(10);
  }
}
