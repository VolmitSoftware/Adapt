package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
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

/** TragOul leading Crafting, third ability: Skull Raised crowns a servant raised with a wither skeleton skull. */
class SkullRaisedTest {
  private static final Id SKULL = Id.minecraft("wither_skeleton_skull");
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
  void aSkullServantWearsTheSkullSpendsItAndHitsHarder() {
    bench.ability("tragoul", "crafting", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("tragoul", "crafting", AbilitySlot.THIRD, SkullRaised.class)).isNotNull();

    ServantTestRaise.ServantTestMob servant = servants.raise(new FakeItem(SKULL, 2));

    assertThat(servant.equipment(EquipmentSlot.HEAD).type()).isEqualTo(SKULL);
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(1);
    assertThat(servant.attributeValue(Attributes.ATTACK_DAMAGE)).isCloseTo(servant.attributeBase(Attributes.ATTACK_DAMAGE) + 1D, within(1.0E-9D));
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    strike(servant, zombie);
    assertThat(zombie.hasEffect(WITHER)).isFalse();
  }

  @Test
  void theTopLevelServantWithers() {
    bench.ability("tragoul", "crafting", AbilitySlot.THIRD, 3);
    ServantTestRaise.ServantTestMob servant = servants.raise(new FakeItem(SKULL, 1));
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    strike(servant, zombie);

    assertThat(zombie.hasEffect(WITHER)).isTrue();
  }

  @Test
  void withoutASkullTheServantStaysPlain() {
    bench.ability("tragoul", "crafting", AbilitySlot.THIRD, 3);

    ServantTestRaise.ServantTestMob servant = servants.raise(FakeItem.empty());

    assertThat(servant.equipment(EquipmentSlot.HEAD).isEmpty()).isTrue();
  }

  private void strike(ServantTestRaise.ServantTestMob servant, FakeLiving victim) {
    bench.adapt.post(new EntityDamageByEntityEvent(victim, servant, servant, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
