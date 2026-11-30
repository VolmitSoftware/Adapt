package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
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
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Axes, second ability: Hatchet Servants fight with axes that sunder and split shields. */
class HatchetServantsTest {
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
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillAxes.class));
    servants = new ServantBench(bench);
  }

  @Test
  void aRaisedServantTakesAnAxeAndItsHitsCapAtTwoSunderStacks() {
    bench.ability("tragoul", "axes", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("tragoul", "axes", AbilitySlot.SECOND, HatchetServants.class)).isNotNull();
    ServantTestRaise.ServantTestMob servant = servants.raise();
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);

    for (int swing = 0; swing < 3; swing++) {
      strike(servant, zombie);
    }

    assertThat(servant.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("iron_axe"));
    assertThat(zombie.attributeValue(Attributes.ARMOR)).isCloseTo(7D, within(1.0E-9D));
  }

  @Test
  void theTopLevelBuildsFourStacks() {
    bench.ability("tragoul", "axes", AbilitySlot.SECOND, 3);
    ServantTestRaise.ServantTestMob servant = servants.raise();
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);

    for (int swing = 0; swing < 5; swing++) {
      strike(servant, zombie);
    }

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aServantWithoutAnAxeSundersNothing() {
    bench.ability("tragoul", "axes", AbilitySlot.SECOND, 3);
    ServantTestRaise.ServantTestMob servant = servants.servantAt(1.5D, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    zombie.setAttributeBase(Attributes.ARMOR, 10D);

    strike(servant, zombie);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isCloseTo(10D, within(1.0E-9D));
  }

  private void strike(ServantTestRaise.ServantTestMob servant, LivingRef victim) {
    bench.adapt.post(new EntityDamageByEntityEvent(victim, servant, servant, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }
}
