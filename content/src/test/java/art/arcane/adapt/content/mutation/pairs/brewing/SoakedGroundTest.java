package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Excavation, first ability: Soaked Ground turns a splash on soft ground into a dosing patch. */
class SoakedGroundTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillExcavation.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aMobWalkingOntoThePatchLaterStillGetsAShortDose() {
    bench.ability("brewing", "excavation", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "excavation", AbilitySlot.FIRST, SoakedGround.class);
    BlockRef dirt = bench.world.set(4, SignatureBench.Y - 1, 4, "dirt").blockAt(4, SignatureBench.Y - 1, 4);

    hit(dirt, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"));
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 4.5D);
    bench.advance(21);

    assertThat(zombie.effect(BrewTestKit.POISON)).isEqualTo(EffectInstance.of(BrewTestKit.POISON, 60, 0));
  }

  @Test
  void thePatchDriesUpAfterItsTime() {
    bench.ability("brewing", "excavation", AbilitySlot.FIRST, 1);
    BlockRef dirt = bench.world.set(4, SignatureBench.Y - 1, 4, "dirt").blockAt(4, SignatureBench.Y - 1, 4);

    hit(dirt, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"));
    bench.advance(200);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 4.5D);
    bench.advance(40);

    assertThat(zombie.effect(BrewTestKit.POISON)).isNull();
  }

  @Test
  void stoneTakesNoSoak() {
    bench.ability("brewing", "excavation", AbilitySlot.FIRST, 3);
    BlockRef stone = bench.world.set(4, SignatureBench.Y - 1, 4, "stone").blockAt(4, SignatureBench.Y - 1, 4);

    hit(stone, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"));
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 4.5D);
    bench.advance(40);

    assertThat(zombie.effect(BrewTestKit.POISON)).isNull();
  }

  @Test
  void thePatchLeavesAPlayerWhereFightingIsOffUnharmed() {
    bench.ability("brewing", "excavation", AbilitySlot.FIRST, 1);
    BlockRef dirt = bench.world.set(4, SignatureBench.Y - 1, 4, "dirt").blockAt(4, SignatureBench.Y - 1, 4);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 4.5D);
    FakePlayer bystander = bench.platform.player("Bystander", 3.5D, SignatureBench.Y, 5.5D);

    BrewTestKit.withoutPvp(() -> {
      hit(dirt, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"));
      bench.advance(21);
    });

    assertThat(bystander.effect(BrewTestKit.POISON)).isNull();
    assertThat(zombie.effect(BrewTestKit.POISON)).isNotNull();
  }

  @Test
  void theThrowerStandingOnThePatchIsLeftAlone() {
    bench.ability("brewing", "excavation", AbilitySlot.FIRST, 1);
    BlockRef dirt = bench.world.set(4, SignatureBench.Y - 1, 4, "dirt").blockAt(4, SignatureBench.Y - 1, 4);

    hit(dirt, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"));
    bench.player.moveTo(new Loc(bench.world, 4.5D, SignatureBench.Y, 4.5D));
    bench.advance(21);

    assertThat(bench.player.effect(BrewTestKit.POISON)).isNull();
  }

  private void hit(BlockRef block, ItemRef potion) {
    FakeProjectile thrown = new FakeProjectile(potion.type(), block.center());
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    bench.adapt.post(new ProjectileHitEvent(thrown, null, block, BlockFace.UP));
  }
}
