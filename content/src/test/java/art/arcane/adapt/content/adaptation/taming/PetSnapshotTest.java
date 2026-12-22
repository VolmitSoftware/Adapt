package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeSnapshots;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PetSnapshotTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer owner;
  private FakeSnapshots snapshots;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    owner = platform.player("Packmaster", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTaming.class));
    snapshots = FakeSnapshots.install();
  }

  @AfterEach
  void stop() {
    snapshots.close();
    adapt.close();
  }

  @Test
  void aSnapshotSpawnsOnceWithAFreshUuidAndTheSameToken() {
    FakeLiving wolf = wolf();
    UUID token = PetSnapshot.token(wolf);

    PetSnapshot snapshot = PetSnapshot.capture(wolf, false);
    wolf.remove();
    LivingRef back = snapshot.spawn(new Loc(platform.world(), 4.5D, 61D, 0.5D), owner);
    LivingRef again = snapshot.spawn(new Loc(platform.world(), 4.5D, 61D, 0.5D), owner);

    assertThat(snapshot.token()).isEqualTo(token);
    assertThat(back).isNotNull();
    assertThat(back.uuid()).isNotEqualTo(wolf.uuid());
    assertThat(back.health()).isEqualTo(12D);
    assertThat(PetSnapshot.tokenOf(back)).isEqualTo(token);
    assertThat(back.tameOwner()).isEqualTo(owner.uuid());
    assertThat(snapshot.spent()).isTrue();
    assertThat(again).isNull();
  }

  @Test
  void anotherPlayerCannotSpawnSomeoneElsesPet() {
    FakePlayer rival = platform.player("Rival", 2.5D, 61D, 0.5D);
    PetSnapshot snapshot = PetSnapshot.capture(wolf(), false);

    assertThat(snapshot.spawn(new Loc(platform.world(), 4.5D, 61D, 0.5D), rival)).isNull();
    assertThat(snapshot.spent()).isFalse();
  }

  @Test
  void encodedSnapshotsDecodeToTheSameRecord() {
    FakeLiving wolf = wolf();
    PetSnapshot snapshot = PetSnapshot.capture(wolf, true);

    PetSnapshot decoded = PetSnapshot.decode(snapshot.encode());

    assertThat(decoded.token()).isEqualTo(snapshot.token());
    assertThat(decoded.owner()).isEqualTo(owner.uuid());
    assertThat(decoded.type()).isEqualTo(Id.minecraft("wolf"));
    assertThat(decoded.spawn(new Loc(platform.world(), 4.5D, 61D, 0.5D), owner)).isNotNull();
    assertThat(PetSnapshot.decode(new byte[] {1, 2, 3})).isNull();
  }

  @Test
  void theTokenIsMadeOnceAndReadingItNeverMakesOne() {
    FakeLiving wolf = wolf();

    assertThat(PetSnapshot.tokenOf(wolf)).isNull();
    UUID token = PetSnapshot.token(wolf);

    assertThat(PetSnapshot.token(wolf)).isEqualTo(token);
    assertThat(PetSnapshot.tokenOf(wolf)).isEqualTo(token);
  }

  @Test
  void nothingIsCapturedWithoutASnapshotPort() {
    snapshots.close();

    assertThat(PetSnapshot.capture(wolf(), false)).isNull();
  }

  private FakeLiving wolf() {
    FakeLiving wolf = platform.world().add(new FakeLiving(Id.minecraft("wolf"), new Loc(platform.world(), 2.5D, 61D, 0.5D)));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(owner.uuid());
    wolf.setHealth(12D);
    platform.host().track(wolf);
    return wolf;
  }
}
