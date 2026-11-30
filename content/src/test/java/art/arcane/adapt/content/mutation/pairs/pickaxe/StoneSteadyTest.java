package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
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

/** Pickaxes leading Blocking, third ability: Stone Steady shortens an axe's shield disable. */
class StoneSteadyTest {
  private static final Id SHIELD = Id.minecraft("shield");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillBlocking.class));
    bench.kit.mutate("pickaxe", "blocking");
    bench.player.setBlocking(true);
    zombie = MutationKit.zombie(bench.world, 0.5D, 61D, 1.5D);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void twoStacksGetTheShieldBackSooner() {
    bench.kit.learn("pickaxe", "blocking", AbilitySlot.THIRD, 1);
    PickaxeKit.stoneSkin(bench, 2);

    disable();

    assertThat(bench.player.cooldownTicks(SHIELD)).isEqualTo(80);
  }

  @Test
  void oneStackIsNotEnough() {
    bench.kit.learn("pickaxe", "blocking", AbilitySlot.THIRD, 3);
    PickaxeKit.stoneSkin(bench, 1);

    disable();

    assertThat(bench.player.cooldownTicks(SHIELD)).isEqualTo(100);
  }

  private void disable() {
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 5D, false, FinalDamage.IDENTITY));
    bench.player.setCooldown(SHIELD, 100);
    bench.advance(2);
  }
}
