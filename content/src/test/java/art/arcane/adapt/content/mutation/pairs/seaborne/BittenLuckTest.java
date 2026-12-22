package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Hunter, third ability: Bitten Luck doubles Luck after you are hit. */
class BittenLuckTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillHunter.class, "hunter");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void theHunterCanEarnLuckWithNoStartingBonusAndNoInjury() {
    BittenLuck ability = sea.ability(AbilitySlot.THIRD, 3, BittenLuck.class);
    sea.bench.player.setAttributeBase(Attributes.LUCK, 0D);
    sea.bench.adapt.post(new EntityDeathEvent(sea.zombie(2D), sea.bench.player, sea.bench.player, sea.bench.player,
        DamageCause.ENTITY_ATTACK, List.of(), 0));
    assertThat(luck(ability)).isNotNull();
    assertThat(sea.bench.player.modifier(Attributes.LUCK,
        AdaptAttributeService.get().modifierKey(ability.getId().toString(), "starting-luck"))).isNotNull();
  }

  @Test
  void aHitDoublesYourLuck() {
    BittenLuck ability = sea.ability(AbilitySlot.THIRD, 1, BittenLuck.class);
    sea.bench.player.setAttributeBase(Attributes.LUCK, 1D);

    hit();

    assertThat(luck(ability)).isNotNull();
    assertThat(luck(ability).amount()).isEqualTo(1D);
  }

  @Test
  void withoutTheAbilityNoLuckIsAdded() {
    sea.mutateOnly();
    BittenLuck ability = (BittenLuck) sea.bench.kit.adaptation("seaborne", "hunter", AbilitySlot.THIRD).getSignature();

    hit();

    assertThat(luck(ability)).isNull();
  }

  @Test
  void withNoLuckToDoubleNothingFires() {
    BittenLuck ability = sea.ability(AbilitySlot.THIRD, 1, BittenLuck.class);
    sea.bench.player.setAttributeBase(Attributes.LUCK, -10D);

    hit();

    assertThat(luck(ability)).isNull();
  }

  private AttributeMod luck(BittenLuck ability) {
    return sea.bench.player.modifier(Attributes.LUCK,
        AdaptAttributeService.get().modifierKey(ability.getId().toString(), "bitten-luck"));
  }

  private void hit() {
    FakeLiving zombie = sea.zombie(1D);
    sea.bench.adapt.post(new EntityDamageByEntityEvent(sea.bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 3D, false, FinalDamage.IDENTITY));
  }
}
