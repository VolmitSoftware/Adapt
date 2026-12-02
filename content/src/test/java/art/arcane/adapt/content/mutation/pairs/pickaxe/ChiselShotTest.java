package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.ChiselOdds;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Ranged, second ability: Chisel Shot chisels an ore far out of reach. */
class ChiselShotTest {
  private static final Id DIAMOND = Id.minecraft("diamond");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    open(data);
  }

  private void open(Path dir) {
    bench = new SignatureBench(dir, List.of(SkillPickaxes.class, SkillRanged.class));
    bench.kit.mutate("pickaxe", "ranged");
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    PickaxeKit.learn(bench, "pickaxe", Motherlode.class, 1);
    for (int y = 60; y <= 64; y++) {
      bench.world.set(0, y, 8, "diamond_ore");
    }
    ChiselOdds.breakChance(0D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anAirClickChipsTheFarOreAndWaitsOutItsCooldown() {
    bench.kit.learn("pickaxe", "ranged", AbilitySlot.SECOND, 1);
    bench.handler("pickaxe", "ranged", AbilitySlot.SECOND, ChiselShot.class).getConfig().chipChance = 1D;

    shoot();
    shoot();

    assertThat(bench.count(DIAMOND)).isEqualTo(1);
    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(2);
  }

  @Test
  void aFarChiselCracksTheOreAsOreChiselDoes() {
    bench.kit.learn("pickaxe", "ranged", AbilitySlot.SECOND, 1);
    bench.handler("pickaxe", "ranged", AbilitySlot.SECOND, ChiselShot.class).getConfig().chipChance = 0D;
    ChiselOdds.breakChance(1D);

    shoot();

    assertThat(ores()).isEqualTo(4);
  }

  @Test
  void aMendingPickaxeCannotChiselFar() {
    bench.kit.learn("pickaxe", "ranged", AbilitySlot.SECOND, 1);
    bench.handler("pickaxe", "ranged", AbilitySlot.SECOND, ChiselShot.class).getConfig().chipChance = 1D;
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250).enchant("mending", 1));

    shoot();

    assertThat(bench.count(DIAMOND)).isZero();
    assertThat(bench.player.inventory().mainHand().damage()).isZero();
  }

  private int ores() {
    int ores = 0;
    for (int y = 60; y <= 64; y++) {
      if (bench.world.blockAt(0, y, 8).type().equals(Id.minecraft("diamond_ore"))) {
        ores++;
      }
    }
    return ores;
  }

  @Test
  void withoutTheAbilityTheFarOreIsOutOfReach() {

    shoot();

    assertThat(bench.count(DIAMOND)).isZero();
  }

  private void shoot() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
