package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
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

/** Brewing leading Blocking, first ability: Coated Rim moves a harmful drink onto the shield. */
class CoatedRimTest {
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
  void aPoisonDrunkWithAShieldCoatsItAndTheNextBlockedAttackersArePoisoned() {
    bench.ability("brewing", "blocking", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "blocking", AbilitySlot.FIRST, CoatedRim.class);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    bench.player.setBlocking(true);
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, 61D, 0.5D);

    PlayerItemConsumeEvent drink = BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));
    blockedHit(zombie);

    assertThat(Brews.effects(drink.item())).isEmpty();
    assertThat(zombie.effect(BrewTestKit.POISON)).isEqualTo(EffectInstance.of(BrewTestKit.POISON, 60, 0));
  }

  @Test
  void theCoatingWearsOffAfterItsBlocks() {
    bench.ability("brewing", "blocking", AbilitySlot.FIRST, 1);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    bench.player.setBlocking(true);
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));
    blockedHit(MutationKit.zombie(bench.world, 1.5D, 61D, 0.5D));
    blockedHit(MutationKit.zombie(bench.world, 1.5D, 61D, 1.5D));
    FakeLiving third = MutationKit.zombie(bench.world, 1.5D, 61D, 2.5D);

    blockedHit(third);

    assertThat(third.effect(BrewTestKit.POISON)).isNull();
  }

  @Test
  void withoutAShieldTheDrinkIsYours() {
    bench.ability("brewing", "blocking", AbilitySlot.FIRST, 3);

    PlayerItemConsumeEvent drink = BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));

    assertThat(Brews.effects(drink.item())).isNotEmpty();
  }
}
