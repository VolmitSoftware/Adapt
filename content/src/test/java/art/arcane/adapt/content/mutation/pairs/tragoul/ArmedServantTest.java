package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Swords, second ability: Armed Servant hands a raised servant a copy of your sword. */
class ArmedServantTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  private EntityDamageByEntityEvent hit;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ServantBench servants;

  @AfterEach
  void stop() {
    bench.close();
  }

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillSwords.class));
    servants = new ServantBench(bench);
  }

  @Test
  void aServantRaisedWithASwordCarriesACopyAtSeventyPercentDamage() {
    bench.ability("tragoul", "swords", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("tragoul", "swords", AbilitySlot.SECOND, ArmedServant.class)).isNotNull();
    ItemRef sword = FakeItem.of("iron_sword");
    sword.setEnchantment(SHARPNESS, 3);

    ServantTestRaise.ServantTestMob servant = servants.raise(sword);
    strike(servant, MutationKit.zombie(bench.world, 2.5D, 61D, 0.5D), 10D);

    ItemRef carried = servant.equipment(EquipmentSlot.MAIN_HAND);
    assertThat(carried.type()).isEqualTo(Id.minecraft("iron_sword"));
    assertThat(carried.enchantmentLevel(SHARPNESS)).isEqualTo(3);
    assertThat(bench.player.inventory().offHand().type()).isEqualTo(Id.minecraft("iron_sword"));
    assertThat(hit.damage()).isCloseTo(7D, within(1.0E-9D));
  }

  @Test
  void theTopLevelHitsWithTheWholeSword() {
    bench.ability("tragoul", "swords", AbilitySlot.SECOND, 3);
    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.of("iron_sword"));

    strike(servant, MutationKit.zombie(bench.world, 2.5D, 61D, 0.5D), 10D);

    assertThat(hit.damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void withoutASwordTheServantKeepsItsBow() {
    bench.ability("tragoul", "swords", AbilitySlot.SECOND, 3);
    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.of("stick"));

    strike(servant, MutationKit.zombie(bench.world, 2.5D, 61D, 0.5D), 10D);

    assertThat(servant.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("bow"));
    assertThat(hit.damage()).isCloseTo(10D, within(1.0E-9D));
  }

  private void strike(ServantTestRaise.ServantTestMob servant, LivingRef victim, double damage) {
    hit = bench.adapt.post(new EntityDamageByEntityEvent(victim, servant, servant, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
