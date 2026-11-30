package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Excavation, third ability: Spray Ricochet flings clods off soft ground at hostiles. */
class SprayRicochetTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillExcavation.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 10.5D);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 10), FakeBlockState.of("dirt"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aStrikeOnDirtFlingsAClodThatHitsForHalfAtTheFirstLevel() {
    bench.ability("ranged", "excavation", AbilitySlot.THIRD, 1);

    archery.hitBlock(archery.loose(), new BlockPos(0, SignatureBench.Y - 1, 10), BlockFace.UP);

    List<FakeProjectile> clods = clods();
    assertThat(clods).hasSize(1);
    assertThat(clods.get(0).velocity().x()).isGreaterThan(0D);
    EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(zombie, clods.get(0), bench.player,
        DamageCause.PROJECTILE, Id.minecraft("thrown"), 0D, false, FinalDamage.IDENTITY));
    assertThat(hit.damage()).isEqualTo(2D);
  }

  @Test
  void theTopLevelFlingsTwo() {
    bench.ability("ranged", "excavation", AbilitySlot.THIRD, 3);

    archery.hitBlock(archery.loose(), new BlockPos(0, SignatureBench.Y - 1, 10), BlockFace.UP);

    assertThat(clods()).hasSize(2);
  }

  @Test
  void withNoHostileNearNoClodFlies() {
    bench.ability("ranged", "excavation", AbilitySlot.THIRD, 3);
    zombie.moveTo(zombie.location().add(60D, 0D, 0D));

    archery.hitBlock(archery.loose(), new BlockPos(0, SignatureBench.Y - 1, 10), BlockFace.UP);

    assertThat(clods()).isEmpty();
  }

  private List<FakeProjectile> clods() {
    List<FakeProjectile> clods = new ArrayList<>();
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof FakeProjectile clod && clod.isValid() && Id.minecraft("snowball").equals(clod.type())) {
        clods.add(clod);
      }
    }
    return clods;
  }
}
