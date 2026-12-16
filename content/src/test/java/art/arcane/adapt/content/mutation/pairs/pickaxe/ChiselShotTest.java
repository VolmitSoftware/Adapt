package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.value.Vec3;
import java.util.Optional;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
  void aDelayedShotCannotMineThroughAnObstructionOrCashInAnOreThatHasGone() {
    bench.kit.learn("pickaxe", "ranged", AbilitySlot.SECOND, 1);
    ChiselShot shot = bench.handler("pickaxe", "ranged", AbilitySlot.SECOND, ChiselShot.class);
    shot.getConfig().chipChance = 1D;
    BoltPort bolts = mock(BoltPort.class);
    Bolt bolt = mock(Bolt.class);
    when(bolts.available()).thenReturn(true);
    when(bolts.fire(any(), any(), any(), any())).thenReturn(Optional.of(bolt));
    AdaptPorts.install(BoltPort.class, bolts);
    try {
      var spec = org.mockito.ArgumentCaptor.forClass(BoltSpec.class);
      shoot();
      verify(bolts).fire(any(), any(), any(), spec.capture());
      BlockRef wall = bench.world.set(0, 62, 4, "stone").blockAt(0, 62, 4);
      spec.getValue().onHit().accept(new BoltHit(bolt, null, wall, wall.center(), Vec3.ZERO, 0, true));
      assertThat(bench.count(DIAMOND)).isZero();
      BlockRef target = bench.world.blockAt(0, 62, 8);
      target.setType(Id.minecraft("stone"), false);
      spec.getValue().onHit().accept(new BoltHit(bolt, null, target, target.center(), Vec3.ZERO, 0, true));
      assertThat(bench.count(DIAMOND)).isZero();
    } finally {
      AdaptPorts.uninstall(BoltPort.class);
    }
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
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
