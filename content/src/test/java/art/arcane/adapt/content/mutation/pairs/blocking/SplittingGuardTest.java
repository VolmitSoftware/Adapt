package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Axes, first ability: Splitting Guard sunders blocked attackers and knocks out parried shields. */
class SplittingGuardTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "axes", SkillAxes.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBlockWithAnAxeInHandStripsArmor() {
    shield.ability(AbilitySlot.FIRST, 1, SplittingGuard.class);
    shield.bench.player.holding(FakeItem.tool("iron_axe", 250));
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    attacker.setAttributeBase(Attributes.ARMOR, 10D);

    shield.blocked(attacker, 4D);

    assertThat(attacker.attributeValue(Attributes.ARMOR)).isCloseTo(9D, within(0.001D));
  }

  @Test
  void aTopLevelParryKnocksTheAttackersShieldOut() {
    shield.ability(AbilitySlot.FIRST, 3, SplittingGuard.class);
    shield.bench.player.holding(FakeItem.tool("iron_axe", 250));
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, 61D, 2.5D);
    rival.inventory().setOffHand(FakeItem.tool("shield", 336));
    rival.setAttributeBase(Attributes.ARMOR, 10D);
    shield.shield();
    shield.bench.player.setBlocking(true);
    shield.raise();

    shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, rival, rival, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 4D, false, FinalDamage.IDENTITY, base -> base));

    assertThat(rival.cooldownTicks(BlockingShields.SHIELD)).isEqualTo(120);
    assertThat(rival.attributeValue(Attributes.ARMOR)).isCloseTo(8D, within(0.001D));
  }

  @Test
  void withoutAnAxeNothingIsStripped() {
    shield.ability(AbilitySlot.FIRST, 3, SplittingGuard.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    attacker.setAttributeBase(Attributes.ARMOR, 10D);

    shield.blocked(attacker, 4D);

    assertThat(attacker.attributeValue(Attributes.ARMOR)).isEqualTo(10D);
  }
}
