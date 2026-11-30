package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EquipmentSlot;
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

/** Unarmed leading Crafting, third ability: Padded Cannon keeps Glass Cannon in leather. */
class PaddedCannonTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillCrafting.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private PaddedCannon learn(int level) {
    bench.ability("unarmed", "crafting", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "crafting", AbilitySlot.THIRD, PaddedCannon.class);
  }

  private void teach(int level) {
    bench.kit.learn("unarmed", "crafting", AbilitySlot.THIRD, level);
  }

  private double punch() {
    return bench.kit.hit(bench.player, zombie, 1D, false).damage();
  }

  @Test
  void leatherKeepsHalfOfGlassCannonsBonusAtTheFirstLevel() {
    bench.kit.mutate("unarmed", "crafting");
    bench.upgrade("unarmed", TitanFists.class, 3);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("leather_chestplate"));
    double plain = punch();

    teach(1);

    assertThat(punch()).isGreaterThan(plain);
  }

  @Test
  void ironArmorGetsNothingBack() {
    bench.kit.mutate("unarmed", "crafting");
    bench.upgrade("unarmed", TitanFists.class, 3);
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    double plain = punch();

    teach(3);

    assertThat(punch()).isEqualTo(plain);
  }

  @Test
  void moreLeatherThanTheLevelAllowsGetsNothing() {
    bench.kit.mutate("unarmed", "crafting");
    bench.upgrade("unarmed", TitanFists.class, 3);
    bench.player.inventory().setArmor(EquipmentSlot.HEAD, FakeItem.of("leather_helmet"));
    bench.player.inventory().setArmor(EquipmentSlot.CHEST, FakeItem.of("leather_chestplate"));
    bench.player.inventory().setArmor(EquipmentSlot.LEGS, FakeItem.of("leather_leggings"));
    double plain = punch();

    teach(1);

    assertThat(punch()).isEqualTo(plain);
  }
}
