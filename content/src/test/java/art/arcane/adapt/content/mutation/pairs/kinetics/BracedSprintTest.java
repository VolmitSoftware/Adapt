package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Agility, third ability: Braced Sprint turns Armor-Up armor into knockback resistance. */
class BracedSprintTest {
  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "agility", SkillAgility.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void eachArmorUpPointAddsKnockbackResistanceWithASpearHeld() {
    BracedSprint ability = k.learn(AbilitySlot.THIRD, 1, BracedSprint.class);
    k.holdSpear();
    plating(5D);

    move();

    assertThat(resistance(ability)).isCloseTo(0.15D, within(1.0E-9D));
    assertThat(k.bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theResistanceStopsAtTheLevelCap() {
    BracedSprint ability = k.learn(AbilitySlot.THIRD, 3, BracedSprint.class);
    k.holdMace();
    plating(30D);

    move();

    assertThat(resistance(ability)).isCloseTo(0.6D, within(1.0E-9D));
  }

  @Test
  void anEmptyHandGetsNothing() {
    BracedSprint ability = k.learn(AbilitySlot.THIRD, 3, BracedSprint.class);
    plating(5D);

    move();

    assertThat(resistance(ability)).isZero();
  }

  private void plating(double armor) {
    AdaptAttributeService.get().apply(k.bench.player, AgilityArmorUp.ID.toString(), "plating", Attributes.ARMOR, armor,
        AttributeOperation.ADD_VALUE);
  }

  private void move() {
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(0.3D, 0D, 0D)));
  }

  private double resistance(BracedSprint ability) {
    AttributeMod mod = k.bench.player.modifier(Attributes.KNOCKBACK_RESISTANCE,
        AdaptAttributeService.get().modifierKey(ability.getId().toString(), "braced-sprint"));
    return mod == null ? 0D : mod.amount();
  }
}
