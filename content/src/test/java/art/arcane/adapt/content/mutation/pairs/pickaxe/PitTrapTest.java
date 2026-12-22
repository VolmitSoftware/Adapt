package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Hunter, third ability: Pit Trap cracks the stone under a mob you hit with a pickaxe. */
class PitTrapTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Vec3 PUSH = new Vec3(0D, 0.4D, 1D);

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillHunter.class));
    bench.kit.mutate("pickaxe", "hunter");
    PickaxeKit.pickaxe(bench);
    bench.world.set(0, 60, 3, "stone").set(0, 60, 0, "stone");
    zombie = MutationKit.zombie(bench.world, 0.5D, 61D, 3.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPickaxeHitOnAZombieOnStoneCracksTheFloorOnTheNextTickAndSlowsIt() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.THIRD, 1);

    bench.kit.hit(bench.player, zombie, 2D, false);
    assertThat(bench.world.blockAt(0, 60, 3).isAir()).isFalse();
    bench.advance(1);

    assertThat(bench.world.blockAt(0, 60, 3).isAir()).isTrue();
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(60);
  }

  @Test
  void theCrackIsDrawnAtTheHoleMouthWithTheFloorsOwnBlockAndSound() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.THIRD, 1);
    List<AdaptEffectEvent> snaps = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_PIT_SNAP);

    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.advance(1);

    assertThat(snaps).singleElement().satisfies((AdaptEffectEvent snap) -> {
      assertThat(snap.location().position()).isEqualTo(new Vec3(0.5D, 61D, 3.5D));
      assertThat(snap.args().id("block", null)).isEqualTo(Id.minecraft("stone"));
      assertThat(snap.args().id("sound", null)).isEqualTo(Id.minecraft("block.stone.break"));
    });
  }

  @Test
  void theTrapHitCarriesNoKnockback() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.THIRD, 1);

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(knockback(zombie)).isEqualTo(Vec3.ZERO);
  }

  @Test
  void anOrdinaryPickaxeHitInsideTheCooldownKeepsItsKnockback() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.THIRD, 1);
    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.advance(2);
    bench.world.set(0, 60, 3, "stone");

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(knockback(zombie)).isEqualTo(PUSH);
    bench.advance(1);
    assertThat(bench.world.blockAt(0, 60, 3).isAir()).isFalse();
  }

  @Test
  void aSwordHitDoesNothing() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.THIRD, 3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.advance(1);

    assertThat(knockback(zombie)).isEqualTo(PUSH);
    assertThat(bench.world.blockAt(0, 60, 3).isAir()).isFalse();
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aMobOnPlacedStoneIsNotTrapped() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.THIRD, 3);
    PlacedBlocks placed = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(bench.world.blockAt(0, 60, 3), null);

      bench.kit.hit(bench.player, zombie, 2D, false);
      bench.advance(1);
    } finally {
      placed.uninstall();
    }

    assertThat(bench.world.blockAt(0, 60, 3).isAir()).isFalse();
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aMobOnDirtIsNotTrapped() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.THIRD, 3);
    bench.world.set(0, 60, 3, "dirt");

    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.advance(1);

    assertThat(bench.world.blockAt(0, 60, 3).isAir()).isFalse();
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aProtectedFloorIsNotBrokenAndAppliesNoSlowness() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.THIRD, 3);
    bench.adapt.bus().register(this, BlockBreakEvent.class, EventPriority.NORMAL,
        (BlockBreakEvent e) -> e.setCancelled(true));

    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.advance(1);

    assertThat(bench.world.blockAt(0, 60, 3).isAir()).isFalse();
    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void theBlockUnderThePlayerIsNeverBroken() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.THIRD, 3);
    FakeLiving close = MutationKit.zombie(bench.world, bench.player.location().x(), 61D,
        bench.player.location().z());

    bench.kit.hit(bench.player, close, 2D, false);
    bench.advance(1);

    assertThat(bench.world.blockAt(0, 60, 0).isAir()).isFalse();
    assertThat(close.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void withStalkersTrailTheMobIsMarked() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.THIRD, 1);
    bench.upgrade("hunter", StalkersTrail.class, 1);
    HunterBloodTrail trail = (HunterBloodTrail) bench.registry.getAdaptation(HunterBloodTrail.ID);

    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.advance(1);

    assertThat(trail.wounds.trails(bench.player.uuid(), zombie.uuid())).isTrue();
  }

  @Test
  void miningTheFloorUnderAMobNoLongerTrapsIt() {
    bench.kit.learn("pickaxe", "hunter", AbilitySlot.THIRD, 1);

    bench.breakBlock(bench.world.blockAt(0, 60, 3));
    bench.advance(1);

    assertThat(zombie.hasEffect(SLOWNESS)).isFalse();
  }

  private Vec3 knockback(FakeLiving target) {
    return bench.adapt.post(new EntityKnockbackEvent(target, EntityKnockbackEvent.Cause.ENTITY_ATTACK, PUSH)).knockback();
  }
}
