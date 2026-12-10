package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.CraftingStation;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Kinetics leading Enchanting: Enchant Breaker, Long Arm Study and Running Edge. */
class EnchantingPairsTest {
  private static final Id PROTECTION = Id.minecraft("protection");

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "enchanting", SkillEnchanting.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void enchantBreakerShutsOffTheTopEnchantmentForAWhile() {
    k.learn(AbilitySlot.FIRST, 1, EnchantBreaker.class);
    k.bench.upgrade("kinetics", Comet.class, 1);
    k.holdMace();
    FakeLiving zombie = k.zombie(1.5D, 0.5D);
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate").enchant("protection", 3).enchant("thorns", 1));

    k.smash(zombie, 4F);
    int during = zombie.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION);
    k.bench.advance(81);

    assertThat(during).isZero();
    assertThat(zombie.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION)).isEqualTo(3);
  }

  @Test
  void longArmStudyOpensAFarAnvilWithASpear() {
    k.learn(AbilitySlot.SECOND, 1, LongArmStudy.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    k.bench.world.set(0, SignatureBench.Y + 1, 5, "anvil");

    k.bench.adapt.post(new PlayerInteractEvent(k.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        k.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(k.bench.player.openStation()).isEqualTo(CraftingStation.ANVIL);
    assertThat(k.bench.player.openTitle()).isEqualTo("Long Arm Study");
  }

  @Test
  void runningEdgeAddsEnchantmentDamageAtTopSpeed() {
    k.learn(AbilitySlot.THIRD, 1, RunningEdge.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.bench.player.holding(FakeItem.tool("iron_spear", 250).enchant("sharpness", 2));
    FakeLiving zombie = k.zombie(0.5D, 2.5D);
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(0.3D, 0D, 0D)));
    k.bench.kit.hit(k.bench.player, zombie, 10D, false);

    double second = k.bench.kit.hit(k.bench.player, zombie, 10D, false).damage();

    assertThat(second).isGreaterThanOrEqualTo(10.375D - 1.0E-9D);
  }
}
