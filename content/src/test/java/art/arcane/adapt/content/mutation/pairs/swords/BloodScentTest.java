package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Taming, first ability: Blood Scent sends pets at a bleeding target. */
class BloodScentTest {
  private static final Id WITHER = Id.minecraft("wither");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillTaming.class));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBleedingHitSendsTwoPetsAtTheFirstLevel() {
    learn(1);
    TargetingMob zombie = TargetingMob.monster(bench, 2.5D, 0.5D);
    TargetingMob near = TargetingMob.pet(bench, bench.player, 3.5D, 0.5D);
    TargetingMob far = TargetingMob.pet(bench, bench.player, 4.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(zombie.hasEffect(WITHER)).isTrue();
    assertThat(near.target()).isSameAs(zombie);
    assertThat(far.target()).isSameAs(zombie);
  }

  @Test
  void theTopLevelSendsEveryPetInRange() {
    learn(3);
    TargetingMob zombie = TargetingMob.monster(bench, 2.5D, 0.5D);
    TargetingMob near = TargetingMob.pet(bench, bench.player, 3.5D, 0.5D);
    TargetingMob far = TargetingMob.pet(bench, bench.player, 12.5D, 0.5D);
    TargetingMob away = TargetingMob.pet(bench, bench.player, 30.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(near.target()).isSameAs(zombie);
    assertThat(far.target()).isSameAs(zombie);
    assertThat(away.target()).isNull();
  }

  @Test
  void aHitWithoutWitherbladeSendsNoPet() {
    bench.ability("swords", "taming", AbilitySlot.FIRST, 3);
    TargetingMob zombie = TargetingMob.monster(bench, 2.5D, 0.5D);
    TargetingMob pet = TargetingMob.pet(bench, bench.player, 3.5D, 0.5D);

    bench.kit.hit(bench.player, zombie, 4D, false);

    assertThat(pet.target()).isNull();
  }

  @Test
  void fromTheSecondLevelASentPetsBiteRefreshesTheBleed() {
    learn(2);
    TargetingMob zombie = TargetingMob.monster(bench, 2.5D, 0.5D);
    TargetingMob pet = TargetingMob.pet(bench, bench.player, 3.5D, 0.5D);
    bench.kit.hit(bench.player, zombie, 4D, false);
    zombie.addEffect(EffectInstance.of(WITHER, 5, 0));

    bite(pet, zombie);

    assertThat(zombie.effect(WITHER).durationTicks()).isGreaterThan(5);
  }

  @Test
  void atTheFirstLevelABiteLeavesTheBleedAlone() {
    learn(1);
    TargetingMob zombie = TargetingMob.monster(bench, 2.5D, 0.5D);
    TargetingMob pet = TargetingMob.pet(bench, bench.player, 3.5D, 0.5D);
    bench.kit.hit(bench.player, zombie, 4D, false);
    zombie.addEffect(EffectInstance.of(WITHER, 5, 0));

    bite(pet, zombie);

    assertThat(zombie.effect(WITHER).durationTicks()).isEqualTo(5);
  }

  private void learn(int level) {
    bench.ability("swords", "taming", AbilitySlot.FIRST, level);
    assertThat(bench.handler("swords", "taming", AbilitySlot.FIRST, BloodScent.class)).isNotNull();
    bench.upgrade("swords", Witherblade.class, 1);
  }

  private void bite(TargetingMob pet, TargetingMob target) {
    bench.adapt.post(new EntityDamageByEntityEvent(target, pet, pet, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, false, FinalDamage.IDENTITY));
  }
}
