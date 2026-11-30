package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.nether.NetherGhastWard;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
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
import static org.assertj.core.api.Assertions.within;

/** Axes leading Nether, third ability: Charred Bark keeps bark through fire and cuts blasts. */
class CharredBarkTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillNether.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void burningTakesHealthInsteadOfBark() {
    axes.bench.ability("axes", "nether", AbilitySlot.THIRD, 1);
    bark();
    double absorption = axes.bench.player.absorption();
    double health = axes.bench.player.health();

    EntityDamageEvent burn = hurt(DamageCause.FIRE_TICK, 1D);

    assertThat(burn.isCancelled()).isTrue();
    assertThat(axes.bench.player.absorption()).isEqualTo(absorption);
    assertThat(axes.bench.player.health()).isEqualTo(health - 1D);
  }

  @Test
  void aBlastIsCutHarderAtTheTopLevel() {
    axes.bench.ability("axes", "nether", AbilitySlot.THIRD, 3);
    bark();
    NetherGhastWard ward = (NetherGhastWard) axes.bench.registry.getAdaptation(NetherGhastWard.ID);

    EntityDamageEvent blast = hurt(DamageCause.BLOCK_EXPLOSION, 10D);

    double cut = Math.min(0.8D, ward.getExplosionReduction(1) * 1.75D);
    assertThat(blast.damage()).isCloseTo(10D * (1D - cut), within(1.0E-9D));
  }

  @Test
  void withoutBarkFireBurnsAsUsual() {
    axes.bench.ability("axes", "nether", AbilitySlot.THIRD, 3);

    assertThat(hurt(DamageCause.FIRE_TICK, 1D).isCancelled()).isFalse();
    assertThat(hurt(DamageCause.BLOCK_EXPLOSION, 10D).damage()).isEqualTo(10D);
  }

  private void bark() {
    for (int i = 0; i < 3; i++) {
      axes.chop(2, 61, 0, "oak_log");
    }
  }

  private EntityDamageEvent hurt(DamageCause cause, double damage) {
    return axes.bench.adapt.post(new EntityDamageEvent(axes.bench.player, cause, Id.minecraft("on_fire"), damage,
        FinalDamage.IDENTITY));
  }
}
