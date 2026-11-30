package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Seaborne, third ability: Rain Shield makes wet hits cost no food and soak more. */
class RainShieldTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillSeaborne.class));
    bench.player.setFoodLevel(20);
    bench.player.setSaturation(5F);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aWetHitSoaksMoreAndKeepsYourFood() {
    bench.ability("herbalism", "seaborne", AbilitySlot.THIRD, 1);
    bench.upgrade("herbalism", IronStomach.class, 1);
    bench.player.setInWater(true);

    EntityDamageEvent hit = hit(6D);

    assertThat(hit.damage()).isLessThanOrEqualTo(5D);
    assertThat(bench.player.foodLevel()).isEqualTo(20);
    assertThat(bench.player.saturation()).isEqualTo(5F);
  }

  @Test
  void theTopLevelSoaksThreeAndWaitsBetweenHits() {
    bench.ability("herbalism", "seaborne", AbilitySlot.THIRD, 3);
    bench.upgrade("herbalism", IronStomach.class, 1);
    bench.player.setInWater(true);

    EntityDamageEvent first = hit(10D);
    EntityDamageEvent second = hit(10D);

    assertThat(first.damage()).isLessThan(second.damage());
    assertThat(first.damage()).isLessThanOrEqualTo(7D);
  }

  @Test
  void aDryHitIsNotSoaked() {
    bench.ability("herbalism", "seaborne", AbilitySlot.THIRD, 3);
    bench.world.weather(false, false);

    assertThat(hit(6D).damage()).isEqualTo(6D);
  }

  private EntityDamageEvent hit(double damage) {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        damage, FinalDamage.IDENTITY));
  }
}
