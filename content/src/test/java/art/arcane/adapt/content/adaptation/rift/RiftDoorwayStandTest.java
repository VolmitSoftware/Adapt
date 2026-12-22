package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.field.Anchor;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** A standing doorway stays open without a caster and carries whoever it accepts, every time they walk in. */
class RiftDoorwayStandTest {
  @TempDir
  Path data;

  private final List<FieldSpec> entrances = new ArrayList<>();
  private TestPlatform platform;
  private TestAdapt adapt;
  private Loc near;
  private Loc far;

  @BeforeEach
  void start() {
    AdaptPorts.install(FieldPort.class, new FieldPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public Optional<Field> open(Loc center, FieldSpec spec) {
        if (spec.onEnter() != null) {
          entrances.add(spec);
        }
        return Optional.of(mock(Field.class));
      }
    });
    AdaptPorts.install(AnchorPort.class, new AnchorPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public Optional<Anchor> place(Loc location, AnchorSpec spec) {
        return Optional.of(mock(Anchor.class));
      }
    });
    platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    near = new Loc(platform.world(), 0.5D, 64D, 0.5D);
    far = new Loc(platform.world(), 200.5D, 64D, 0.5D);
  }

  @AfterEach
  void stop() {
    adapt.close();
    AdaptPorts.uninstall(FieldPort.class);
    AdaptPorts.uninstall(AnchorPort.class);
  }

  @Test
  void anAcceptedPlayerCrossesAgainAndAgainAndTheFarChunkIsLetGo() {
    List<EntityRef> arrived = new ArrayList<>();
    RiftDoorway door = RiftDoorway.stand(UUID.randomUUID(), near, far, (EntityRef entity) -> true, arrived::add);
    assertThat(door).isNotNull();
    assertThat(door.standing()).isTrue();
    assertThat(entrances).hasSize(1);
    assertThat(entrances.getFirst().lifetimeTicks()).isZero();
    FakePlayer walker = platform.player("Walker", 0.5D, 64D, 0.5D);

    enter(walker);
    assertThat(walker.location().x()).isGreaterThan(190D);
    assertThat(arrived).containsExactly(walker);
    assertThat(platform.world().chunkTickets()).isEmpty();

    walker.teleport(near, TeleportCause.PLUGIN);
    enter(walker);
    assertThat(walker.location().x()).isGreaterThan(190D);
    assertThat(arrived).hasSize(2);
    door.close();
  }

  @Test
  void aRefusedEntityStaysOnTheNearSide() {
    List<EntityRef> arrived = new ArrayList<>();
    RiftDoorway door = RiftDoorway.stand(UUID.randomUUID(), near, far, (EntityRef entity) -> false, arrived::add);
    FakePlayer stranger = platform.player("Stranger", 0.5D, 64D, 0.5D);

    enter(stranger);

    assertThat(stranger.location().x()).isLessThan(10D);
    assertThat(arrived).isEmpty();
    door.close();
  }

  @Test
  void anOwnerKeepsSeveralDoorsUntilEachCloses() {
    UUID owner = UUID.randomUUID();
    RiftDoorway first = RiftDoorway.stand(owner, near, far, (EntityRef entity) -> true, (EntityRef entity) -> {
    });
    RiftDoorway second = RiftDoorway.stand(owner, far, near, (EntityRef entity) -> true, (EntityRef entity) -> {
    });

    assertThat(RiftDoorway.standing(owner)).containsExactlyInAnyOrder(first, second);
    assertThat(first.owner()).isEqualTo(owner);
    assertThat(first.caster()).isNull();

    first.close();
    assertThat(RiftDoorway.standing(owner)).containsExactly(second);
    assertThat(first.standing()).isFalse();
    second.close();
    assertThat(RiftDoorway.standing(owner)).isEmpty();
  }

  private void enter(EntityRef entity) {
    entrances.getFirst().onEnter().accept(mock(Field.class), entity);
    platform.scheduler().advance(3);
  }
}
