package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Taming, third ability: Chalk Leash turns a pet tied to a fence post into the guard of a yard. */
class ChalkLeashTest {
  private static final double Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ArchitectRig rig;
  private ChalkLeash leash;
  private FakeEntity knot;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "taming", SkillTaming.class);
    leash = rig.learn(AbilitySlot.THIRD, 1, ChalkLeash.class);
    knot = rig.bench.world.add(new FakeEntity(Id.minecraft("leash_knot"), new Loc(rig.bench.world, 10.5D, Y, 10.5D)));
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  private RigMob wolf(UUID owner, EntityRef holder) {
    RigMob wolf = rig.bench.world.add(new RigMob(Id.minecraft("wolf"), new Loc(rig.bench.world, 11.5D, Y, 10.5D)));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(owner);
    if (holder != null) {
      rig.bench.platform.host().animals().setLeashHolder(wolf, holder);
    }
    return wolf;
  }

  private void tick() {
    leash.onTick();
    rig.bench.advance(2);
  }

  @Test
  void aWolfTiedToAFencePostGoesAfterAZombieInTheYard() {
    RigMob wolf = wolf(rig.bench.player.uuid(), knot);
    FakeLiving zombie = rig.zombie(12.5D, Y, 11.5D);

    tick();

    assertThat(wolf.target()).isSameAs(zombie);
  }

  @Test
  void noChalkWandIsNeeded() {
    RigMob wolf = wolf(rig.bench.player.uuid(), knot);
    FakeLiving zombie = rig.zombie(9.5D, Y, 9.5D);

    tick();

    assertThat(rig.bench.player.inventory().offHand().isEmpty()).isTrue();
    assertThat(wolf.target()).isSameAs(zombie);
  }

  @Test
  void aHostileOutsideTheYardIsIgnored() {
    RigMob wolf = wolf(rig.bench.player.uuid(), knot);
    rig.zombie(18.5D, Y, 10.5D);

    tick();

    assertThat(wolf.target()).isNull();
  }

  @Test
  void aWolfLeashedToThePlayerDoesNothing() {
    RigMob wolf = wolf(rig.bench.player.uuid(), null);
    rig.bench.platform.host().animals().setLeashHolder(wolf, rig.bench.player);
    rig.zombie(12.5D, Y, 11.5D);

    tick();

    assertThat(wolf.target()).isNull();
  }

  @Test
  void aSittingWolfDoesNothing() {
    RigMob wolf = wolf(rig.bench.player.uuid(), knot);
    rig.bench.platform.host().animals().setSitting(wolf, true);
    rig.zombie(12.5D, Y, 11.5D);

    tick();

    assertThat(wolf.target()).isNull();
  }

  @Test
  void anotherPlayersTiedWolfDoesNothing() {
    RigMob wolf = wolf(UUID.randomUUID(), knot);
    rig.zombie(12.5D, Y, 11.5D);

    tick();

    assertThat(wolf.target()).isNull();
  }

  @Test
  void aPassiveAnimalInTheYardIsNotTargeted() {
    RigMob wolf = wolf(rig.bench.player.uuid(), knot);
    FakeLiving cow = rig.bench.world.add(new FakeLiving(Id.minecraft("cow"), new Loc(rig.bench.world, 12.5D, Y, 11.5D)));
    cow.trait(EntityTrait.ANIMAL);

    tick();

    assertThat(wolf.target()).isNull();
  }

  /** One chalk segment of the owner's alarm ring: its mark key and start point. */
  private record Segment(String key, Loc start) {
  }

  private List<Segment> ringsDuring(Runnable action) {
    List<Segment> segments = new ArrayList<>();
    AdaptPorts.install(MarkPort.class, new MarkPort() {
      @Override
      public boolean renders(PlayerRef viewer) {
        return true;
      }

      @Override
      public boolean line(String channel, String key, PlayerRef viewer, Loc start, Loc end, MarkStyle style, int durationTicks) {
        segments.add(new Segment(key, start));
        return true;
      }
    });
    try {
      action.run();
    } finally {
      AdaptPorts.uninstall(MarkPort.class);
    }
    return segments;
  }

  @Test
  void theAlarmRingIsCentredOnTheKnotAtThePetsGroundWithTheYardRadius() {
    wolf(rig.bench.player.uuid(), knot);
    rig.zombie(12.5D, Y, 11.5D);

    List<Segment> segments = ringsDuring(this::tick);

    assertThat(segments).isNotEmpty();
    for (Segment segment : segments) {
      double dx = segment.start().x() - 10.5D;
      double dz = segment.start().z() - 10.5D;
      assertThat(Math.sqrt(dx * dx + dz * dz)).as("yard radius at level 1").isCloseTo(6D, org.assertj.core.data.Offset.offset(1.0E-6D));
      assertThat(segment.start().y()).as("at the pet's ground").isCloseTo(Y + 0.05D, org.assertj.core.data.Offset.offset(1.0E-6D));
    }
  }

  @Test
  void twoTiedPetsOnDifferentKnotsEachRingTheirOwnYardOnce() {
    FakeEntity second = rig.bench.world.add(new FakeEntity(Id.minecraft("leash_knot"), new Loc(rig.bench.world, 30.5D, Y, 10.5D)));
    wolf(rig.bench.player.uuid(), knot);
    RigMob other = rig.bench.world.add(new RigMob(Id.minecraft("wolf"), new Loc(rig.bench.world, 31.5D, Y, 10.5D)));
    other.trait(EntityTrait.TAMEABLE);
    other.setTameOwner(rig.bench.player.uuid());
    rig.bench.platform.host().animals().setLeashHolder(other, second);
    rig.zombie(11.5D, Y, 11.5D);
    rig.zombie(31.5D, Y, 11.5D);

    List<Segment> segments = ringsDuring(() -> {
      tick();
      tick();
    });

    String owner = rig.bench.player.uuid().toString();
    assertThat(segments).filteredOn((Segment s) -> s.key().equals(owner + ":" + knot.uuid() + "#1")).hasSize(1);
    assertThat(segments).filteredOn((Segment s) -> s.key().equals(owner + ":" + second.uuid() + "#1")).hasSize(1);
  }
}
