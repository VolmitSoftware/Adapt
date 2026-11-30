package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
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

/** Brewing leading Blocking, third ability: Emergency Draught drinks a helpful brew when the shield is lost. */
class EmergencyDraughtTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillBlocking.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private EntityDamageByEntityEvent blockedHit(FakeLiving attacker) {
    return bench.adapt.post(new EntityDamageByEntityEvent(bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY, (double base) -> base));
  }

  @Test
  void aBrokenShieldDrinksTheFirstHelpfulBrewInTheHotbar() {
    bench.ability("brewing", "blocking", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "blocking", AbilitySlot.THIRD, EmergencyDraught.class);
    bench.player.inventory().setItem(2, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));
    bench.player.inventory().setItem(5, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    bench.adapt.post(new PlayerItemBreakEvent(bench.player, FakeItem.of("shield")));

    assertThat(bench.player.effect(BrewTestKit.SPEED)).isNotNull();
    assertThat(bench.player.inventory().item(5).type()).isEqualTo(Id.minecraft("glass_bottle"));
    assertThat(bench.player.effect(BrewTestKit.POISON)).isNull();
  }

  @Test
  void anAxeThatDisablesTheShieldAlsoSetsItOff() {
    bench.ability("brewing", "blocking", AbilitySlot.THIRD, 3);
    bench.player.inventory().setItem(0, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
    bench.player.setBlocking(true);
    FakeLiving vindicator = MutationKit.zombie(bench.world, 1.5D, 61D, 0.5D);
    vindicator.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.of("iron_axe"));

    blockedHit(vindicator);
    bench.player.setCooldown(Id.minecraft("shield"), 100);
    bench.advance(2);

    assertThat(bench.player.effect(BrewTestKit.SPEED)).isNotNull();
  }

  @Test
  void anotherItemBreakingDrinksNothing() {
    bench.ability("brewing", "blocking", AbilitySlot.THIRD, 3);
    bench.player.inventory().setItem(0, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));

    bench.adapt.post(new PlayerItemBreakEvent(bench.player, FakeItem.of("iron_sword")));

    assertThat(bench.player.effect(BrewTestKit.SPEED)).isNull();
  }
}
