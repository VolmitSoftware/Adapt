package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Crafting, third ability: Skull Raised crowns a servant raised with a mob head in the off hand. */
class SkullRaisedTest {
  private static final Id SKELETON_SKULL = Id.minecraft("skeleton_skull");
  private static final Id WITHER_SKULL = Id.minecraft("wither_skeleton_skull");
  private static final Id WITHER = Id.minecraft("wither");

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
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillCrafting.class));
    servants = new ServantBench(bench);
  }

  @Test
  void aDeliberatelyHeldHeadWinsOverThePack() {
    bench.ability("tragoul", "crafting", AbilitySlot.THIRD, 3);
    bench.player.inventory().setItem(11, new FakeItem(WITHER_SKULL, 1));
    ServantTestRaise.ServantTestMob servant = servants.raise(new FakeItem(SKELETON_SKULL, 1));
    assertThat(servant.equipment(EquipmentSlot.HEAD).type()).isEqualTo(SKELETON_SKULL);
  }

  @Test
  void aPackedSkullCastsANonDroppingCrownWithoutUsingTheSkull() {
    bench.ability("tragoul", "crafting", AbilitySlot.THIRD, 3);
    bench.player.inventory().setItem(11, new FakeItem(WITHER_SKULL, 1));
    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.of("shield"));
    assertThat(servant.equipment(EquipmentSlot.HEAD).type()).isEqualTo(WITHER_SKULL);
    assertThat(servant.equipmentDropChance(EquipmentSlot.HEAD)).isZero();
    assertThat(bench.player.inventory().item(11).amount()).isOne();
  }

  @Test
  void theStatsShowTheCooldownBetweenCrowns() {
    SkullRaised skull = (SkullRaised) bench.ability("tragoul", "crafting", AbilitySlot.THIRD, 1).getSignature();
    StatLines lines = new StatLines();

    skull.addSignatureStats(1, lines);

    assertThat(lines.lines()).hasSize(3);
    assertThat(lines.lines().get(2)).contains("24").contains("Cooldown");
  }

  @Test
  void aSkeletonSkullServantWearsTheSkullKeepsItAndHitsHarder() {
    bench.ability("tragoul", "crafting", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("tragoul", "crafting", AbilitySlot.THIRD, SkullRaised.class)).isNotNull();

    ServantTestRaise.ServantTestMob servant = servants.raise(new FakeItem(SKELETON_SKULL, 2));

    assertThat(servant.equipment(EquipmentSlot.HEAD).type()).isEqualTo(SKELETON_SKULL);
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(2);
    assertThat(servant.attributeValue(Attributes.ATTACK_DAMAGE)).isCloseTo(servant.attributeBase(Attributes.ATTACK_DAMAGE) + 2D, within(1.0E-9D));
  }

  @Test
  void anyMobHeadCrownsTheServant() {
    bench.ability("tragoul", "crafting", AbilitySlot.THIRD, 1);

    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.of("creeper_head"));

    assertThat(servant.equipment(EquipmentSlot.HEAD).type()).isEqualTo(Id.minecraft("creeper_head"));
  }

  @Test
  void theTopLevelWitherSkullServantWithers() {
    bench.ability("tragoul", "crafting", AbilitySlot.THIRD, 3);
    ServantTestRaise.ServantTestMob servant = servants.raise(new FakeItem(WITHER_SKULL, 1));
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    strike(servant, zombie);

    assertThat(zombie.effect(WITHER).durationTicks()).isEqualTo(60);
  }

  @Test
  void theTopLevelSkeletonSkullServantHitsHarderWithoutWither() {
    bench.ability("tragoul", "crafting", AbilitySlot.THIRD, 3);
    ServantTestRaise.ServantTestMob servant = servants.raise(new FakeItem(SKELETON_SKULL, 1));
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    strike(servant, zombie);

    assertThat(servant.attributeValue(Attributes.ATTACK_DAMAGE)).isCloseTo(servant.attributeBase(Attributes.ATTACK_DAMAGE) + 6D, within(1.0E-9D));
    assertThat(zombie.hasEffect(WITHER)).isFalse();
  }

  @Test
  void withoutAHeadTheServantStaysPlain() {
    bench.ability("tragoul", "crafting", AbilitySlot.THIRD, 3);

    ServantTestRaise.ServantTestMob empty = servants.raise(FakeItem.empty());
    ServantTestRaise.ServantTestMob bone = servants.raise(FakeItem.of("bone"));

    assertThat(empty.equipment(EquipmentSlot.HEAD).isEmpty()).isTrue();
    assertThat(bone.equipment(EquipmentSlot.HEAD).isEmpty()).isTrue();
  }

  @Test
  void theWornHeadNeverDrops() {
    bench.ability("tragoul", "crafting", AbilitySlot.THIRD, 1);

    ServantTestRaise.ServantTestMob servant = servants.raise(new FakeItem(SKELETON_SKULL, 1));

    assertThat(servant.equipmentDropChance(EquipmentSlot.HEAD)).isZero();
  }

  @Test
  void aSecondRaiseInsideTheCooldownStaysPlain() {
    bench.ability("tragoul", "crafting", AbilitySlot.THIRD, 1);
    SkullRaised skull = bench.handler("tragoul", "crafting", AbilitySlot.THIRD, SkullRaised.class);

    servants.raise(new FakeItem(SKELETON_SKULL, 1));
    ServantTestRaise.ServantTestMob second = servants.raise(new FakeItem(SKELETON_SKULL, 1));

    assertThat(bench.ready(skull)).isFalse();
    assertThat(skull.cooldownMillis(1)).isEqualTo(24_000L);
    assertThat(skull.cooldownMillis(3)).isEqualTo(8_000L);
    assertThat(second.equipment(EquipmentSlot.HEAD).isEmpty()).isTrue();
  }

  private void strike(ServantTestRaise.ServantTestMob servant, FakeLiving victim) {
    bench.adapt.post(new EntityDamageByEntityEvent(victim, servant, servant, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }

  @Test
  void theCrownCueNamesTheSkullWorn() {
    bench.ability("tragoul", "crafting", AbilitySlot.THIRD, 1);
    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      servants.raise(new FakeItem(WITHER_SKULL, 1));

      assertThat(spy.named("skull_crown")).hasSize(1);
      assertThat(spy.named("skull_crown").get(0).args().id("head", null)).isEqualTo(WITHER_SKULL);
    }
  }
}
