package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.KineticsQuakeGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.testkit.FakeItem;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Kinetics, second ability: Quarry Quake adds toughness per Stone Skin stack to the brace. */
class QuarryQuakeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private LivingRef target;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillKinetics.class));
    bench.kit.mutate("pickaxe", "kinetics");
    PickaxeKit.learn(bench, "kinetics", KineticsQuakeGuard.class, 1);
    PickaxeKit.stoneSkin(bench, 2);
    target = art.arcane.adapt.testkit.MutationKit.zombie(bench.world, 2.5D, 61D, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void eachStackAddsHalfAPointOfToughnessAtTheFirstLevel() {
    double plain = smash();
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.SECOND, 1);

    assertThat(smash() - plain).isCloseTo(1D, Offset.offset(1.0E-6D));
  }

  @Test
  void withoutStacksTheBraceIsQuakeGuardsAlone() {
    double plain = smash();
    bench.kit.learn("pickaxe", "kinetics", AbilitySlot.SECOND, 3);
    bench.player.removeEffect(art.arcane.adapt.platform.value.Id.minecraft("resistance"));

    assertThat(smash()).isCloseTo(plain, Offset.offset(1.0E-6D));
  }

  private double smash() {
    bench.adapt.post(new EntityAttemptSmashAttackEvent(bench.player, target, FakeItem.of("mace"), true, UseResult.DEFAULT));
    bench.advance(1);
    return bench.player.attributeValue(Attributes.ARMOR_TOUGHNESS);
  }
}
