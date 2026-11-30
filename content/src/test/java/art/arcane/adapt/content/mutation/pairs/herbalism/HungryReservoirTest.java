package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillTragOul;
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

/** Herbalism leading Tragoul, third ability: Hungry Reservoir soaks hits from blood once food runs low. */
class HungryReservoirTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private CrimsonTide tide;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void atTheLastFoodAHitIsSoakedFromBlood() {
    learn(1);
    starve();

    double full = tide.blood(bench.player);
    double left = hit(10D);

    assertThat(left).isLessThan(10D);
    assertThat(tide.blood(bench.player)).isLessThan(full);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelSoaksTwiceAsMuchPerBlood() {
    learn(1);
    starve();
    double start = tide.blood(bench.player);
    hit(4D);
    double firstCost = start - tide.blood(bench.player);
    bench.kit.learn("herbalism", "tragoul", AbilitySlot.THIRD, 3);
    tide.fill(bench.player, 100D);
    double full = tide.blood(bench.player);

    hit(4D);

    assertThat(full - tide.blood(bench.player)).isLessThan(firstCost);
  }

  @Test
  void aFedPlayerTakesNoBlood() {
    learn(3);
    bench.player.setFoodLevel(20);
    bench.player.setSaturation(5F);
    double full = tide.blood(bench.player);

    hit(4D);

    assertThat(tide.blood(bench.player)).isEqualTo(full);
  }

  private void learn(int level) {
    bench.ability("herbalism", "tragoul", AbilitySlot.THIRD, level);
    assertThat(bench.handler("herbalism", "tragoul", AbilitySlot.THIRD, HungryReservoir.class)).isNotNull();
    bench.upgrade("herbalism", IronStomach.class, 1);
    tide = bench.upgrade("tragoul", CrimsonTide.class, 3);
    tide.fill(bench.player, 20D);
  }

  private void starve() {
    bench.player.setFoodLevel(6);
    bench.player.setSaturation(0F);
  }

  private double hit(double damage) {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        damage, FinalDamage.IDENTITY)).damage();
  }
}
