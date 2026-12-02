package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Ranged, third ability: Quarry Archer adds arrow damage per Stone Skin stack on stone. */
class QuarryArcherTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillRanged.class));
    bench.kit.mutate("pickaxe", "ranged");
    PickaxeKit.stoneSkin(bench, 2);
    bench.world.set(0, SignatureBench.Y - 1, 0, "stone");
    zombie = MutationKit.zombie(bench.world, 0.5D, 61D, 8.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anArrowShotOnStoneHitsHarderPerStack() {
    bench.kit.learn("pickaxe", "ranged", AbilitySlot.THIRD, 1);

    assertThat(shootAndHit()).isCloseTo(10.6D, Offset.offset(1.0E-6D));
  }

  @Test
  void anArrowShotOffStoneHitsNormally() {
    bench.kit.learn("pickaxe", "ranged", AbilitySlot.THIRD, 3);
    bench.world.set(0, SignatureBench.Y - 1, 0, "grass_block");

    assertThat(shootAndHit()).isEqualTo(10D);
  }

  private double shootAndHit() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(bench.world, 0.5D, 62D, 1.5D)));
    bench.adapt.post(new EntityShootBowEvent(bench.player, FakeItem.of("bow"), FakeItem.of("arrow"), arrow, Hand.MAIN_HAND,
        1F, true));
    return bench.adapt.post(new EntityDamageByEntityEvent(zombie, arrow, bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 10D, false, FinalDamage.IDENTITY)).damage();
  }
}
