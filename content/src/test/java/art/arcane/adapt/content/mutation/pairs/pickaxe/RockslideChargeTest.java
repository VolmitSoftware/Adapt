package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Unarmed, third ability: Rockslide Charge spends Stone Skin stacks on a throw. */
class RockslideChargeTest {
  private static final Id RESISTANCE = Id.minecraft("resistance");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillUnarmed.class));
    bench.kit.mutate("pickaxe", "unarmed");
    PickaxeKit.learn(bench, "unarmed", TitanFists.class, 1);
    PickaxeKit.stoneSkin(bench, 3);
    bench.player.setSprinting(true);
    zombie = MutationKit.zombie(bench.world, 0.5D, 61D, 1.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSprintingPunchSpendsTheStacksAndThrowsTheTarget() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.THIRD, 1);

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(bench.player.hasEffect(RESISTANCE)).isFalse();
    assertThat(zombie.velocity().z()).isGreaterThan(0D);
  }

  @Test
  void withoutTheAbilityTheStacksStay() {

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(bench.player.hasEffect(RESISTANCE)).isTrue();
  }
}
