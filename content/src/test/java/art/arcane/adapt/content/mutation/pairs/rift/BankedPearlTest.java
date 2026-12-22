package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Trueflight;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Ranged, third ability: Banked Pearl adds pearl rebounds that keep their speed. */
class BankedPearlTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void withRicochetBoltAPearlBanksOffAWallAtFullSpeed() {
    bench.ability("rift", "ranged", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "ranged", AbilitySlot.THIRD, BankedPearl.class)).isNotNull();
    bench.upgrade("ranged", Trueflight.class, 1);
    FakeProjectile pearl = pearl();

    assertThat(hit(pearl).isCancelled()).isTrue();
    assertThat(pearl.isValid()).isFalse();
    FakeProjectile banked = flying();
    assertThat(banked.type()).isEqualTo(Id.minecraft("ender_pearl"));
    assertThat(banked.shooter()).isSameAs(bench.player);
    assertThat(banked.velocity().x()).isLessThan(0D);
    assertThat(banked.velocity().length()).isCloseTo(1.2D, within(1.0E-9D));
    assertThat(hit(banked).isCancelled()).isFalse();
  }

  @Test
  void aPearlPearlReboundAlreadyBouncedStillBanks() {
    bench.ability("rift", "ranged", AbilitySlot.THIRD, 3);
    bench.upgrade("ranged", Trueflight.class, 1);
    FakeProjectile pearl = pearl();
    pearl.data().set(DataKey.adapt("rift_pearl_rebounded", DataCodecs.BYTE), (byte) 1);

    assertThat(hit(pearl).isCancelled()).isTrue();
    assertThat(hit(flying()).isCancelled()).isTrue();
    assertThat(hit(flying()).isCancelled()).isTrue();
    assertThat(hit(flying()).isCancelled()).isFalse();
  }

  @Test
  void aPearlAnotherHandlerAlreadyRemovedIsNotBanked() {
    bench.ability("rift", "ranged", AbilitySlot.THIRD, 3);
    bench.upgrade("ranged", Trueflight.class, 1);
    FakeProjectile pearl = pearl();
    pearl.remove();

    hit(pearl);

    assertThat(bench.world.entities().stream().filter((EntityRef entity) -> entity instanceof FakeProjectile && entity.isValid()))
        .isEmpty();
  }

  @Test
  void theBankedCopyIsNoFreshThrow() {
    bench.ability("rift", "ranged", AbilitySlot.THIRD, 1);
    bench.upgrade("ranged", Trueflight.class, 1);
    FakeProjectile pearl = pearl();

    hit(pearl);

    assertThat(RangedProjectiles.isCopy(flying())).isTrue();
  }

  @Test
  void withoutRicochetBoltThePearlLands() {
    bench.ability("rift", "ranged", AbilitySlot.THIRD, 3);

    assertThat(hit(pearl()).isCancelled()).isFalse();
  }

  private FakeProjectile pearl() {
    FakeProjectile pearl = new FakeProjectile(Id.minecraft("ender_pearl"), new Loc(bench.world, 1.7D, 62D, 0.5D));
    pearl.setShooter(bench.player);
    pearl.setVelocity(new Vec3(1.2D, 0D, 0D));
    return bench.world.add(pearl);
  }

  private ProjectileHitEvent hit(FakeProjectile pearl) {
    bench.world.set(2, 62, 0, "stone");
    return bench.adapt.post(new ProjectileHitEvent(pearl, null, bench.world.blockAt(2, 62, 0), BlockFace.WEST));
  }

  private FakeProjectile flying() {
    return bench.world.entities().stream()
        .filter((EntityRef entity) -> entity instanceof FakeProjectile && entity.isValid())
        .map((EntityRef entity) -> (FakeProjectile) entity)
        .reduce((FakeProjectile first, FakeProjectile second) -> second)
        .orElseThrow();
  }
}
