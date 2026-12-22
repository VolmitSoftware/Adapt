package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHoldsProbe;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The shared Unarmed pair kit: hostile foes, homing flights and the clap's input rules. */
class UnarmedHooksPairTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillExcavation.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private EarthClap learnClap() {
    bench.ability("unarmed", "excavation", AbilitySlot.FIRST, 1);
    return bench.handler("unarmed", "excavation", AbilitySlot.FIRST, EarthClap.class);
  }

  private void softGround() {
    for (int x = -1; x <= 1; x++) {
      for (int z = 0; z <= 4; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("dirt"));
      }
    }
  }

  private PlayerInteractEvent swing(InteractAction action) {
    bench.player.setSneaking(true);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, action, Hand.MAIN_HAND, bench.player.inventory().mainHand(),
        null, BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));
  }

  @Test
  void aClapSwingAtABlockIsNotAClap() {
    learnClap();
    softGround();
    EarthStore.add(bench.player, 6, 64);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);

    swing(InteractAction.LEFT_CLICK_BLOCK);
    assertThat(EarthStore.get(bench.player)).isEqualTo(6);
    assertThat(zombie.damageTaken()).isZero();

    swing(InteractAction.LEFT_CLICK_AIR);
    assertThat(EarthStore.get(bench.player)).isZero();
    assertThat(zombie.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void aClapRightAfterAFailedGrabIsASwallowedSwing() {
    learnClap();
    softGround();
    EarthStore.add(bench.player, 6, 64);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);

    UnarmedHoldsProbe.failedGrab(bench.player);
    swing(InteractAction.LEFT_CLICK_AIR);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void hostileFoesKeepMonstersAndThoseTargetingThePlayerAndDropAnimalsAndVillagers() {
    EarthClap owner = learnClap();
    FakeLiving monster = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    FakeLiving cow = new FakeLiving(Id.minecraft("cow"), new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D));
    cow.trait(EntityTrait.ANIMAL);
    FakeLiving villager = new FakeLiving(Id.minecraft("villager"), new Loc(bench.world, 3.5D, SignatureBench.Y, 0.5D));
    villager.trait(EntityTrait.VILLAGER);
    bench.world.add(cow);
    bench.world.add(villager);

    List<LivingRef> hostile = UnarmedKit.hostileFoes(owner, bench.player, bench.player.location(), 8D, 10);

    assertThat(hostile).containsExactly(monster);
    assertThat(UnarmedKit.hostile(monster)).isTrue();
    assertThat(UnarmedKit.hostile(cow)).isFalse();
    assertThat(UnarmedKit.hostile(villager)).isFalse();
    assertThat(UnarmedKit.foes(owner, bench.player, bench.player.location(), 8D, 10)).contains(monster, cow, villager);
  }

  @Test
  void hostileFoesStopAtTheCap() {
    EarthClap owner = learnClap();
    MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    assertThat(UnarmedKit.hostileFoes(owner, bench.player, bench.player.location(), 8D, 1)).hasSize(1);
  }

  @Test
  void aHomingFlightBendsTowardTheTargetAtItsTurnRateAndKeepsItsSpeed() {
    FakeLiving body = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 0.5D);
    body.setVelocity(new Vec3(1D, 0.3D, 0D));
    Loc point = new Loc(bench.world, 0.5D, SignatureBench.Y, 20.5D);
    List<Vec3> seen = new ArrayList<>();

    Flight.home(body, () -> point, 0.2D, 40, (Flight flight) -> {
      seen.add(flight.velocity());
      return false;
    });
    bench.platform.scheduler().advance(1);

    Vec3 bent = body.velocity();
    assertThat(Math.hypot(bent.x(), bent.z())).isCloseTo(1D, within(1.0E-9D));
    assertThat(bent.z()).isCloseTo(Math.sin(0.2D), within(1.0E-9D));
    assertThat(bent.y()).isEqualTo(0.3D);
    assertThat(seen).hasSize(1);
  }

  @Test
  void aHomingFlightWithoutAPointFliesStraightAndStopsWhenTheWatcherSaysSo() {
    FakeLiving body = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 0.5D);
    body.setVelocity(new Vec3(1D, 0D, 0D));
    int[] ticks = {0};

    Flight.home(body, () -> null, 0.2D, 40, (Flight flight) -> ++ticks[0] >= 2);
    bench.platform.scheduler().advance(6);

    assertThat(body.velocity()).isEqualTo(new Vec3(1D, 0D, 0D));
    assertThat(ticks[0]).isEqualTo(2);
  }
}
