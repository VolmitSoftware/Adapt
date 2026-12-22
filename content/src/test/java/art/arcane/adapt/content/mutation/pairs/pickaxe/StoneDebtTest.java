package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosBorrowedTime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.value.Id;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Chronos, second ability: Stone Debt defers more of each hit while Stone Skin is up. */
class StoneDebtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillChronos.class));
    bench.kit.mutate("pickaxe", "chronos");
    PickaxeKit.learn(bench, "chronos", ChronosBorrowedTime.class, 1);
    PickaxeKit.stoneSkin(bench, 2);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void stoneSkinStacksDeferFifteenPercentOfTheHitAtTheFirstLevel() {
    bench.kit.learn("pickaxe", "chronos", AbilitySlot.SECOND, 1);

    assertThat(hit().damage()).isCloseTo(8.5D, Offset.offset(1.0E-6D));
  }

  @Test
  void theDeferredShareIsPaidBackOverTheNextSeconds() {
    bench.kit.learn("pickaxe", "chronos", AbilitySlot.SECOND, 3);
    hit();

    bench.advance(120);

    assertThat(bench.player.health()).isCloseTo(17D, Offset.offset(1.0E-6D));
  }

  @Test
  void withoutStoneSkinStacksTheHitIsLeftAlone() {
    bench.kit.learn("pickaxe", "chronos", AbilitySlot.SECOND, 3);
    bench.player.removeEffect(Id.minecraft("resistance"));

    assertThat(hit().damage()).isEqualTo(10D);
  }

  @Test
  void resistanceFromAnotherAbilityIsNotStoneSkin() {
    bench.kit.learn("pickaxe", "chronos", AbilitySlot.SECOND, 3);
    bench.player.removeEffect(Id.minecraft("resistance"));
    bench.player.addEffect(EffectInstance.of(Id.minecraft("resistance"), 200, 0));

    assertThat(hit().damage()).isEqualTo(10D);
  }

  private EntityDamageEvent hit() {
    EntityDamageEvent hit = new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D,
        FinalDamage.IDENTITY);
    bench.adapt.bus().post(hit, EventPriority.HIGH);
    return hit;
  }
}
