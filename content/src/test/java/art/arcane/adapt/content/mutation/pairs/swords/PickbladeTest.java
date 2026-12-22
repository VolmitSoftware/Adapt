package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Pickaxe, first ability: Pickblade makes a pickaxe hit deal the hotbar sword's damage as a sword hit. */
class PickbladeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private boolean mutated;
  private FakeItem pickaxe;
  private FakeItem sword;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillPickaxes.class));
    pickaxe = FakeItem.tool("iron_pickaxe", 250);
    sword = FakeItem.tool("iron_sword", 250);
    bench.player.holding(pickaxe);
    bench.player.inventory().setItem(1, sword);
    zombie = Kills.zombie(bench, 2.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPickaxeHitDealsTheHotbarSwordsDamageAtLevelOne() {
    learn(1);

    double damage = hit(4D).damage();

    assertThat(damage).isCloseTo(4D * 6D / 4D * 0.85D, within(1.0E-6D));
  }

  @Test
  void theTopLevelDealsTheWholeSwordHit() {
    learn(1);
    double first = hit(4D).damage();
    learn(3);
    double top = hit(4D).damage();

    assertThat(top).isCloseTo(6D, within(1.0E-6D));
    assertThat(top).isGreaterThan(first);
  }

  @Test
  void theSwordsDamageEnchantmentsCount() {
    learn(3);
    sword.enchant("sharpness", 3);

    double damage = hit(4D).damage();

    assertThat(damage).isCloseTo(6D + 2D, within(1.0E-6D));
  }

  @Test
  void theStrongestHotbarSwordIsUsed() {
    learn(3);
    bench.player.inventory().setItem(4, FakeItem.tool("diamond_sword", 1561));

    assertThat(hit(4D).damage()).isCloseTo(7D, within(1.0E-6D));
  }

  @Test
  void theHitCountsAsASwordHitForSwordsAdaptations() {
    learn(3);

    EntityDamageByEntityEvent hit = hit(4D);

    assertThat(Adaptation.MeleeContext.overriddenWeapon(hit)).isNotNull();
    assertThat(Adaptation.MeleeContext.overriddenWeapon(hit).type()).isEqualTo(Id.minecraft("iron_sword"));
  }

  @Test
  void witherbladeAppliesToThePickaxeHit() {
    learn(3);
    bench.upgrade("swords", Witherblade.class, 1);

    hit(4D);

    assertThat(SwordsKit.bleeding(zombie)).isTrue();
  }

  @Test
  void theSwordTakesNoWear() {
    learn(3);

    hit(4D);

    assertThat(sword.damage()).isZero();
  }

  @Test
  void withoutASwordOnTheHotbarThePickaxeHitsPlain() {
    learn(3);
    bench.player.inventory().setItem(1, null);

    EntityDamageByEntityEvent hit = hit(4D);

    assertThat(hit.damage()).isEqualTo(4D);
    assertThat(Adaptation.MeleeContext.overriddenWeapon(hit)).isNull();
  }

  @Test
  void aSwordOutsideTheHotbarDoesNotCount() {
    learn(3);
    bench.player.inventory().setItem(1, null);
    bench.player.inventory().setItem(12, sword);

    assertThat(hit(4D).damage()).isEqualTo(4D);
  }

  @Test
  void aSwordInHandIsLeftToTheSwordAlone() {
    learn(3);
    bench.player.holding(sword);

    EntityDamageByEntityEvent hit = hit(6D);

    assertThat(hit.damage()).isEqualTo(6D);
    assertThat(Adaptation.MeleeContext.overriddenWeapon(hit)).isNull();
  }

  private EntityDamageByEntityEvent hit(double damage) {
    return bench.kit.hit(bench.player, zombie, damage, false);
  }

  private void learn(int level) {
    if (mutated) {
      bench.kit.learn("swords", "pickaxe", AbilitySlot.FIRST, level);
    } else {
      bench.ability("swords", "pickaxe", AbilitySlot.FIRST, level);
      mutated = true;
    }
    assertThat(bench.handler("swords", "pickaxe", AbilitySlot.FIRST, Pickblade.class)).isNotNull();
  }
}
