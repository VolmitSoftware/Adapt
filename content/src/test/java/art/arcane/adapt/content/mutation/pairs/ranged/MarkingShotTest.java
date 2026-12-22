package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Taming, first ability: Marking Shot sends nearby pets after an arrow's target. */
class MarkingShotTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillTaming.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 12.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theTwoNearestPetsChaseTheMarkAndBitesHarderAtTheFirstLevel() {
    bench.ability("ranged", "taming", AbilitySlot.FIRST, 1);
    RangedMob near = RangedMob.pet(bench.platform, bench.player, 2D, 0D);
    RangedMob far = RangedMob.pet(bench.platform, bench.player, 6D, 0D);

    archery.hit(archery.loose(), zombie, 3D);
    bench.advance(1);

    assertThat(near.target()).isSameAs(zombie);
    assertThat(far.target()).isSameAs(zombie);
    assertThat(bite(near).damage()).isEqualTo(5D);
    assertThat(bite(far).damage()).isEqualTo(5D);
  }

  @Test
  void theTopLevelSendsThreePets() {
    bench.ability("ranged", "taming", AbilitySlot.FIRST, 3);
    RangedMob a = RangedMob.pet(bench.platform, bench.player, 2D, 0D);
    RangedMob b = RangedMob.pet(bench.platform, bench.player, 3D, 0D);
    RangedMob c = RangedMob.pet(bench.platform, bench.player, 4D, 0D);

    archery.hit(archery.loose(), zombie, 3D);
    bench.advance(1);

    assertThat(List.of(a.target(), b.target(), c.target())).containsOnly(zombie);
    assertThat(bite(c).damage()).isEqualTo(7D);
  }

  @Test
  void aStrayPetIsNotCalled() {
    bench.ability("ranged", "taming", AbilitySlot.FIRST, 3);
    RangedMob stray = RangedMob.animal(bench.platform, Id.minecraft("wolf"), 2D, 0D);

    archery.hit(archery.loose(), zombie, 3D);
    bench.advance(1);

    assertThat(stray.target()).isNull();
  }

  private EntityDamageByEntityEvent bite(RangedMob pet) {
    return bench.adapt.post(new EntityDamageByEntityEvent(zombie, pet, pet, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
