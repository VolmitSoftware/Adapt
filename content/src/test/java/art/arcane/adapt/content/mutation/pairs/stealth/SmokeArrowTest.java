package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Ranged, second ability: Smoke Arrow bursts into a smoke cloud where it lands. */
class SmokeArrowTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFullyDrawnArrowWithGunpowderInTheOffHandSmokesWhereItLands() {
    bench.ability("stealth", "ranged", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("stealth", "ranged", AbilitySlot.SECOND, SmokeArrow.class)).isNotNull();
    bench.player.setEquipment(EquipmentSlot.OFF_HAND, bench.platform.host().items().create(Id.minecraft("gunpowder")).copyWithAmount(2));
    StealthPairMob mob = StealthPairMob.at(bench.world, 10.5D, SignatureBench.Y, 0.5D);

    shoot(1F);
    bench.advance(1);

    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(1);
    assertThat(mob.hasEffect(Id.minecraft("blindness"))).isTrue();
  }

  @Test
  void aHalfDrawnArrowDoesNotSmoke() {
    bench.ability("stealth", "ranged", AbilitySlot.SECOND, 3);
    bench.player.setEquipment(EquipmentSlot.OFF_HAND, bench.platform.host().items().create(Id.minecraft("gunpowder")).copyWithAmount(2));

    shoot(0.5F);

    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(2);
  }

  private void shoot(float force) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, 10.5D, SignatureBench.Y, 0.5D)));
    arrow.setShooter(bench.player);
    bench.adapt.post(new EntityShootBowEvent(bench.player, bench.platform.host().items().create(Id.minecraft("bow")),
        bench.platform.host().items().create(Id.minecraft("arrow")), arrow, Hand.MAIN_HAND, force, true));
    bench.adapt.post(new ProjectileHitEvent(arrow, null, null, null));
  }
}
