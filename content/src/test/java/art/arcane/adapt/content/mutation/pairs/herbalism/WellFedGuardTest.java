package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.VanillaAbsorption;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Blocking, first ability: Well-Fed Guard spares the shield and gives absorption after a meal. */
class WellFedGuardTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillBlocking.class));
    VanillaAbsorption.zeroCeiling(bench.player);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void afterAMealABlockedHitCostsNoDurabilityAndGivesAbsorption() {
    bench.ability("herbalism", "blocking", AbilitySlot.FIRST, 1);
    meal(5F);

    PlayerItemDamageEvent wear = wear();
    block();

    assertThat(wear.damage()).isZero();
    assertThat(VanillaAbsorption.kept(bench.player)).isEqualTo(2D);
  }

  @Test
  void theTopLevelGivesUpToTheMealsSaturation() {
    bench.ability("herbalism", "blocking", AbilitySlot.FIRST, 3);
    meal(5F);

    block();
    block();

    assertThat(VanillaAbsorption.kept(bench.player)).isEqualTo(5D);
  }

  @Test
  void withoutAMealTheShieldWearsAsUsual() {
    bench.ability("herbalism", "blocking", AbilitySlot.FIRST, 3);

    assertThat(wear().damage()).isEqualTo(1);
    block();
    assertThat(VanillaAbsorption.kept(bench.player)).isZero();
  }

  private void meal(float saturationGained) {
    bench.player.setSaturation(0F);
    HerbalismG1Fixtures.eat(bench, "bread");
    bench.player.setSaturation(saturationGained);
    bench.advance(1);
  }

  private PlayerItemDamageEvent wear() {
    return bench.adapt.post(new PlayerItemDamageEvent(bench.player, FakeItem.tool("shield", 336), 1, 1));
  }

  private void block() {
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 4D,
        FinalDamage.IDENTITY, (double base) -> base));
  }
}
