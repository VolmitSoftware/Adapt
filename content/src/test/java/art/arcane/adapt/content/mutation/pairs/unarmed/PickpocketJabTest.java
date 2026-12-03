package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EquipmentSlot;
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

/** Unarmed leading Stealth, first ability: Pickpocket Jab pockets disarmed items. */
class PickpocketJabTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillStealth.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private PickpocketJab learn(int level) {
    bench.ability("unarmed", "stealth", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "stealth", AbilitySlot.FIRST, PickpocketJab.class);
  }

  @Test
  void theTopLevelPocketsTheDisarmedSword() {
    learn(3);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);

    moves.finish(zombie, 1);

    assertThat(bench.player.inventory().contains(Id.minecraft("iron_sword"), 1)).isTrue();
    assertThat(bench.world.items()).noneMatch((item) -> item.isValid() && item.item().type().equals(Id.minecraft("iron_sword")));
  }

  @Test
  void anOffHandShieldIsPocketedToo() {
    learn(3);
    zombie.setEquipment(EquipmentSlot.OFF_HAND, FakeItem.of("shield"));
    zombie.setEquipmentDropChance(EquipmentSlot.OFF_HAND, 1F);

    moves.finish(zombie, 1);

    assertThat(bench.player.inventory().contains(Id.minecraft("shield"), 1)).isTrue();
  }

  @Test
  void withoutTheAbilityTheSwordStaysOnTheGround() {
    bench.kit.mutate("unarmed", "stealth");
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_sword"));
    zombie.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 1F);

    moves.finish(zombie, 1);

    assertThat(bench.player.inventory().contains(Id.minecraft("iron_sword"), 1)).isFalse();
  }
}
