package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.util.common.math.PlayerInputPort;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Agility, second ability: mounts hop fences and spare crops. */
class SureHoovesTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillAgility.class, "agility", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
    AdaptPorts.uninstall(PlayerInputPort.class);
  }

  @Test
  void aRiddenMountHeldAtAFenceHopsItWhileTheRiderPressesForward() {
    pets.learn(1);
    PetMob horse = ride("horse");
    horse.setOnGround(true);
    pets.player.moveTo(new Loc(pets.bench.world, 0.5D, 62D, 0.5D, -90F, 0F));
    AdaptPorts.install(PlayerInputPort.class, (PlayerRef rider) -> new PlayerInput(true, false, false, false, false, false, false));
    pets.bench.world.set(new BlockPos(1, 61, 0), FakeBlockState.of("oak_fence"));

    assertThat(pets.handler(SureHooves.class).vault(pets.player, horse, 1)).isTrue();
    assertThat(horse.velocity().x()).isPositive();
  }

  @Test
  void aRiddenMountStoppedByTheFenceIsPushedOverOnceItRisesAboveIt() {
    pets.learn(1);
    PetMob horse = ride("horse");
    horse.setOnGround(true);
    pets.player.moveTo(new Loc(pets.bench.world, 0.5D, 62D, 0.5D, -90F, 0F));
    AdaptPorts.install(PlayerInputPort.class, (PlayerRef rider) -> new PlayerInput(true, false, false, false, false, false, false));
    pets.bench.world.set(new BlockPos(1, 61, 0), FakeBlockState.of("oak_fence"));
    assertThat(pets.handler(SureHooves.class).vault(pets.player, horse, 1)).isTrue();
    horse.setVelocity(Vec3.ZERO);
    horse.setOnGround(false);

    pets.bench.advance(2);
    assertThat(horse.velocity()).isEqualTo(Vec3.ZERO);
    horse.moveTo(new Loc(pets.bench.world, 0.5D, 62.6D, 0.5D));
    pets.bench.advance(1);

    assertThat(horse.velocity().x()).isPositive();
    assertThat(horse.velocity().y()).isPositive();
  }

  @Test
  void aStillMountWithNoForwardKeyDoesNotHop() {
    pets.learn(1);
    PetMob horse = ride("horse");
    horse.setOnGround(true);
    pets.player.moveTo(new Loc(pets.bench.world, 0.5D, 62D, 0.5D, -90F, 0F));
    AdaptPorts.install(PlayerInputPort.class, (PlayerRef rider) -> new PlayerInput(false, false, false, false, false, false, false));
    pets.bench.world.set(new BlockPos(1, 61, 0), FakeBlockState.of("oak_fence"));

    assertThat(pets.handler(SureHooves.class).vault(pets.player, horse, 1)).isFalse();
  }

  @Test
  void yourMountHopsAFenceInItsPath() {
    pets.learn(1);
    PetMob horse = ride("horse");
    horse.setOnGround(true);
    horse.setVelocity(new Vec3(0.3D, 0D, 0D));
    pets.bench.world.set(new BlockPos(1, 61, 0), FakeBlockState.of("oak_fence"));

    assertThat(pets.handler(SureHooves.class).vault(pets.player, horse, 1)).isTrue();
    assertThat(horse.velocity().y()).isPositive();
  }

  @Test
  void yourMountDoesNotTrampleFarmland() {
    pets.learn(1);
    PetMob horse = ride("horse");
    pets.bench.world.set(new BlockPos(0, 60, 0), FakeBlockState.of("farmland"));

    EntityChangeBlockEvent trample = pets.bench.adapt.post(new EntityChangeBlockEvent(horse, pets.bench.world.blockAt(0, 60, 0),
        FakeBlockState.of("dirt")));

    assertThat(trample.isCancelled()).isTrue();
  }

  @Test
  void aStrayHorseStillTramples() {
    pets.learn(3);
    PetMob horse = pets.animal("horse", 0.5D, 0.5D);
    horse.addPassenger(pets.player);
    pets.bench.world.set(new BlockPos(0, 60, 0), FakeBlockState.of("farmland"));

    assertThat(pets.bench.adapt.post(new EntityChangeBlockEvent(horse, pets.bench.world.blockAt(0, 60, 0),
        FakeBlockState.of("dirt"))).isCancelled()).isFalse();
  }

  private PetMob ride(String type) {
    PetMob mount = pets.pet(type, 0.5D, 0.5D);
    mount.addPassenger(pets.player);
    return mount;
  }
}
