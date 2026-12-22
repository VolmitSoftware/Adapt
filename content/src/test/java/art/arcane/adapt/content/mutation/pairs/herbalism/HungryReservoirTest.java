package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
  void aChosenMealUsesOnlyTheBloodNeededForMissingFood() {
    learn(3);
    bench.player.holding(FakeItem.empty());
    bench.player.setFoodLevel(17);
    bench.player.setSneaking(true);
    double full = tide.blood(bench.player);
    for (int use = 0; use < 2; use++) {
      bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
          bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    }
    assertThat(bench.player.foodLevel()).isEqualTo(20);
    assertThat(tide.blood(bench.player)).isEqualTo(full - 3D);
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
