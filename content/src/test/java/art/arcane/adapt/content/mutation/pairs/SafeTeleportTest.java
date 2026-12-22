package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SafeTeleportTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private PairAbility<?> owner;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
    owner = owner(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMobMovesToAFreeSpotAndArrivesStill() {
    FakeLiving zombie = creature(bench, "zombie", 2D);
    zombie.setVelocity(new Vec3(0.5D, 0.2D, 0D));
    zombie.setFallDistance(4F);
    Loc to = spot(6D);

    assertThat(SafeTeleport.admits(owner, bench.player, zombie, to)).isTrue();
    assertThat(SafeTeleport.moveEntity(owner, bench.player, zombie, to)).isTrue();

    assertThat(zombie.location().x()).isEqualTo(6D);
    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(zombie.fallDistance()).isZero();
  }

  @Test
  void aPlayerRefusedByTheRegionStaysWhereTheyAre() {
    Protector deny = new DenyEastOf(5D, ProtectionCheck.REGION);
    AdaptApi.protection().register(deny);
    try {
      Loc before = bench.player.location();

      assertThat(SafeTeleport.moveEntity(owner, bench.player, bench.player, spot(8D))).isFalse();

      assertThat(bench.player.location()).isEqualTo(before);
      assertThat(SafeTeleport.moveEntity(owner, bench.player, bench.player, spot(3D))).isTrue();
      assertThat(bench.player.location().x()).isEqualTo(3D);
    } finally {
      AdaptApi.protection().unregister(deny);
    }
  }

  @Test
  void aMobIsNotSentIntoAClaimedRegion() {
    FakeLiving zombie = creature(bench, "zombie", 2D);
    Protector deny = new DenyEastOf(5D, ProtectionCheck.REGION);
    AdaptApi.protection().register(deny);
    try {
      assertThat(SafeTeleport.moveEntity(owner, bench.player, zombie, spot(8D))).isFalse();
      assertThat(zombie.location().x()).isEqualTo(2D);
    } finally {
      AdaptApi.protection().unregister(deny);
    }
  }

  @Test
  void anotherPlayersPetIsRefusedButTheOwnersOwnPetMoves() {
    FakePlayer stranger = bench.platform.player("Stranger", 9D, SignatureBench.Y, 0D);
    FakeLiving theirs = pet(2D, stranger);
    FakeLiving own = pet(3D, bench.player);

    assertThat(SafeTeleport.moveEntity(owner, bench.player, theirs, spot(6D))).isFalse();
    assertThat(theirs.location().x()).isEqualTo(2D);
    assertThat(SafeTeleport.moveEntity(owner, bench.player, own, spot(6D))).isTrue();
  }

  @Test
  void aSpotInsideABlockIsRefused() {
    FakeLiving zombie = creature(bench, "zombie", 2D);
    bench.world.set(6, SignatureBench.Y, 0, "stone");

    assertThat(SafeTeleport.moveEntity(owner, bench.player, zombie, spot(6.5D).add(0D, 0D, 0.5D))).isFalse();
    assertThat(zombie.location().x()).isEqualTo(2D);
  }

  @Test
  void noEntityCrossesWorlds() {
    FakeWorld other = bench.platform.host().world("other", true);
    FakeLiving zombie = creature(bench, "zombie", 2D);
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), spot(1D)));
    Loc there = new Loc(other, 4D, SignatureBench.Y, 0D);

    assertThat(SafeTeleport.moveEntity(owner, bench.player, zombie, there)).isFalse();
    assertThat(SafeTeleport.moveEntity(owner, bench.player, arrow, there)).isFalse();
    assertThat(SafeTeleport.moveEntity(owner, bench.player, bench.player, there)).isFalse();
    assertThat(bench.player.world()).isSameAs(bench.world);
  }

  static PairAbility<?> owner(SignatureBench bench) {
    bench.ability("architect", "chronos", AbilitySlot.FIRST, 1);
    return (PairAbility<?>) bench.kit.adaptation("architect", "chronos", AbilitySlot.FIRST).getSignature();
  }

  /** A tracked creature at full 20 health on the bench line, {@code x} blocks east of the origin. */
  static FakeLiving creature(SignatureBench bench, String type, double x) {
    FakeLiving living = bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, 0D)));
    living.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    living.setHealth(20D);
    bench.platform.host().track(living);
    return living;
  }

  private Loc spot(double x) {
    return new Loc(bench.world, x, SignatureBench.Y, 0D);
  }

  private FakeLiving pet(double x, PlayerRef tamer) {
    FakeLiving wolf = creature(bench, "wolf", x);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(tamer.uuid());
    return wolf;
  }

  /** Refuses one check east of a line. */
  private record DenyEastOf(double x, ProtectionCheck refused) implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != refused || location == null || location.x() <= x;
    }
  }
}
