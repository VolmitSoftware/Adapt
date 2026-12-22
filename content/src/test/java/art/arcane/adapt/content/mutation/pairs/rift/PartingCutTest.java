package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Swords, second ability: Parting Cut cuts the attacker from where you stood. */
class PartingCutTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillSwords.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aVoluntaryBlinkCutsOnlyTheNearestThreat() {
    bench.ability("rift", "swords", AbilitySlot.SECOND, 3);
    FakeLiving first = attackerWithSword();
    first.trait(EntityTrait.MONSTER);
    FakeLiving far = RiftArrivalMoves.zombie(bench, 3D);
    far.trait(EntityTrait.MONSTER);
    RiftArrivalMoves.blink(bench, bench.player.location().add(5D, 0D, 0D));
    assertThat(first.damageTaken()).isCloseTo(8D, within(1.0E-9D));
    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void theAfterImageCutsTheAttackerForHalfTheSwordDamage() {
    bench.ability("rift", "swords", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "swords", AbilitySlot.SECOND, PartingCut.class)).isNotNull();
    FakeLiving zombie = attackerWithSword();

    VoidSaveBench.escape(bench, hitBy(zombie));

    assertThat(zombie.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void theTopLevelCutsForTheFullSwordDamage() {
    bench.ability("rift", "swords", AbilitySlot.SECOND, 3);
    FakeLiving zombie = attackerWithSword();

    VoidSaveBench.escape(bench, hitBy(zombie));

    assertThat(zombie.damageTaken()).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void withoutASwordInHandNothingIsCut() {
    bench.ability("rift", "swords", AbilitySlot.SECOND, 3);
    VoidSaveBench.ready(bench);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2D, SignatureBench.Y, 0.5D);

    VoidSaveBench.escape(bench, hitBy(zombie));

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aSaveFromAFallCutsNobody() {
    bench.ability("rift", "swords", AbilitySlot.SECOND, 3);
    FakeLiving zombie = attackerWithSword();

    VoidSaveBench.save(bench);

    assertThat(zombie.damageTaken()).isZero();
  }

  private FakeLiving attackerWithSword() {
    bench.player.holding(FakeItem.of("iron_sword"));
    VoidSaveBench.ready(bench);
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 8D);
    return MutationKit.zombie(bench.world, 2D, SignatureBench.Y, 0.5D);
  }

  private EntityDamageByEntityEvent hitBy(FakeLiving zombie) {
    return new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY);
  }
}
