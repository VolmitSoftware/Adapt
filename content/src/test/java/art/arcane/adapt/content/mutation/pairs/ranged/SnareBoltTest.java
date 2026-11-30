package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Hunter, second ability: Snare Bolt carries a snare on a fully drawn arrow. */
class SnareBoltTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillHunter.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    bench.player.inventory().setOffHand(HunterSnares.buildSnareItem(2));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFullDrawCarriesTheSnareAndHoldsTheMobItHits() {
    bench.ability("ranged", "hunter", AbilitySlot.SECOND, 1);

    archery.hit(archery.loose(), zombie, 2D);

    assertThat(zombie.modifier(Attributes.MOVEMENT_SPEED, snareKey())).isNotNull();
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(1);
  }

  @Test
  void aMissArmsTheSnareWhereTheArrowLands() {
    bench.ability("ranged", "hunter", AbilitySlot.SECOND, 1);
    SnareBolt bolt = bench.handler("ranged", "hunter", AbilitySlot.SECOND, SnareBolt.class);
    BlockPos ground = new BlockPos(0, SignatureBench.Y - 1, 20);
    bench.world.set(ground, FakeBlockState.of("dirt"));
    archery.hitBlock(archery.loose(), ground, BlockFace.UP);

    zombie.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 20.5D));
    bolt.onTick();
    bench.advance(1);

    assertThat(zombie.modifier(Attributes.MOVEMENT_SPEED, snareKey())).isNotNull();
  }

  @Test
  void aWeakDrawCarriesNoSnare() {
    bench.ability("ranged", "hunter", AbilitySlot.SECOND, 3);

    archery.hit(archery.loose(0.5F, new Vec3(0D, 0D, 1D)), zombie, 2D);

    assertThat(zombie.modifier(Attributes.MOVEMENT_SPEED, snareKey())).isNull();
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(2);
  }

  private Id snareKey() {
    SnareBolt bolt = bench.handler("ranged", "hunter", AbilitySlot.SECOND, SnareBolt.class);
    return AdaptAttributeService.get().modifierKey(bolt.getId().toString(), "snare");
  }
}
