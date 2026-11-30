package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EquipmentSlot;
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

/** TragOul leading Seaborne, first ability: Drowned Rites turns servants raised by water into sea servants. */
class DrownedRitesTest {
  private static final Id DOLPHINS_GRACE = Id.minecraft("dolphins_grace");
  private static final Id TRIDENT = Id.minecraft("trident");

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
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillSeaborne.class));
    servants = new ServantBench(bench);
  }

  @Test
  void aServantRaisedInWaterSwimsButKeepsItsBowAtTheFirstLevel() {
    bench.ability("tragoul", "seaborne", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("tragoul", "seaborne", AbilitySlot.FIRST, DrownedRites.class)).isNotNull();
    bench.player.setInWater(true);

    ServantTestRaise.ServantTestMob servant = servants.raise();

    assertThat(servant.hasEffect(DOLPHINS_GRACE)).isTrue();
    assertThat(servant.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(Id.minecraft("bow"));
  }

  @Test
  void theTopLevelCarriesATridentAndCallsLightningInRain() {
    bench.ability("tragoul", "seaborne", AbilitySlot.FIRST, 3);
    bench.player.setInWater(true);
    bench.world.weather(true, false);
    ServantTestRaise.ServantTestMob servant = servants.raise();
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    bench.adapt.post(new EntityDamageByEntityEvent(zombie, servant, servant, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));

    assertThat(servant.equipment(EquipmentSlot.MAIN_HAND).type()).isEqualTo(TRIDENT);
    assertThat(bench.world.lightningStrikes()).hasSize(1);
    assertThat(zombie.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aServantRaisedOnDryLandStaysAsItWas() {
    bench.ability("tragoul", "seaborne", AbilitySlot.FIRST, 3);

    ServantTestRaise.ServantTestMob servant = servants.raise();

    assertThat(servant.hasEffect(DOLPHINS_GRACE)).isFalse();
  }
}
