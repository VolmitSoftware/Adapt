package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillDiscovery;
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

/** Discovery leading Agility, third ability: Calculated Fall rolls out of a deep fall for levels. */
class CalculatedFallTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillAgility.class));
    bench.player.setLevel(10);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDeepFallIsSoftenedForThreeLevels() {
    bench.ability("discovery", "agility", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("discovery", "agility", AbilitySlot.THIRD, CalculatedFall.class)).isNotNull();

    EntityDamageEvent fall = fall(15D);

    assertThat(fall.damage()).isLessThan(15D);
    assertThat(bench.player.level()).isEqualTo(7);
  }

  @Test
  void theTopLevelCostsOneLevel() {
    bench.ability("discovery", "agility", AbilitySlot.THIRD, 3);

    fall(15D);

    assertThat(bench.player.level()).isEqualTo(9);
  }

  @Test
  void aLightFallIsLeftAlone() {
    bench.ability("discovery", "agility", AbilitySlot.THIRD, 3);

    EntityDamageEvent fall = fall(3D);

    assertThat(fall.damage()).isEqualTo(3D);
    assertThat(bench.player.level()).isEqualTo(10);
  }

  private EntityDamageEvent fall(double damage) {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FALL, Id.minecraft("fall"), damage,
        FinalDamage.IDENTITY));
  }
}
