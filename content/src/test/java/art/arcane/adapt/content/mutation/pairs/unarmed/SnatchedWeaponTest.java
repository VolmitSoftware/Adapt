package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Hunter, third ability: Snatched Weapon pockets disarmed items. */
class SnatchedWeaponTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillHunter.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private SnatchedWeapon learn(int level) {
    bench.ability("unarmed", "hunter", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "hunter", AbilitySlot.THIRD, SnatchedWeapon.class);
  }

  @Test
  void aDisarmedSwordFliesIntoYourInventory() {
    learn(1);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);

    moves.finish(zombie, 1);

    assertThat(bench.player.inventory().contains(Id.minecraft("iron_sword"), 1)).isTrue();
  }

  @Test
  void theDisarmedMobCanDropExtraLoot() {
    learn(3).getConfig().extraRollByLevel[2] = 1D;
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);
    moves.finish(zombie, 1);
    zombie.setDead(true);

    EntityDeathEvent death = bench.adapt.post(new EntityDeathEvent(zombie, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, new ArrayList<>(List.of(FakeItem.of("rotten_flesh"))), 0));

    assertThat(death.drops().size() + bench.count(Id.minecraft("rotten_flesh"))).isEqualTo(2);
  }

  @Test
  void gearTheDisarmedMobPickedUpIsNeverCopied() {
    learn(3).getConfig().extraRollByLevel[2] = 1D;
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);
    moves.finish(zombie, 1);
    FakeItem diamonds = new FakeItem(Id.minecraft("diamond"), 64);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, diamonds);
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 2F);
    bench.adapt.post(new EntityDamageEvent(zombie, DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"),
        zombie.health() + 1D, FinalDamage.IDENTITY));
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.empty());
    zombie.setDead(true);

    EntityDeathEvent death = bench.adapt.post(new EntityDeathEvent(zombie, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, new ArrayList<>(List.of(diamonds.copy())), 0));

    int inDrops = death.drops().stream().mapToInt((ItemRef drop) -> drop.type().equals(Id.minecraft("diamond")) ? drop.amount() : 0).sum();
    assertThat(inDrops + bench.count(Id.minecraft("diamond"))).isEqualTo(64);
  }

  @Test
  void aMobThatWasNotDisarmedDropsAsUsual() {
    learn(3).getConfig().extraRollByLevel[2] = 1D;
    zombie.setDead(true);

    EntityDeathEvent death = bench.adapt.post(new EntityDeathEvent(zombie, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, new ArrayList<>(List.of(FakeItem.of("rotten_flesh"))), 0));

    assertThat(death.drops().size() + bench.count(Id.minecraft("rotten_flesh"))).isEqualTo(1);
  }
}
