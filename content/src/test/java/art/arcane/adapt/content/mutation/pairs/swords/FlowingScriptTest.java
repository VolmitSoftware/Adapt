package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.enchanting.upgraded.Soulforged;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;

/** Swords leading Enchanting, third ability: Flowing Script pours an unhit flow run into the enchanted sword. */
class FlowingScriptTest {
  private static final DataKey<Integer> CHARGE = DataKey.adapt("echo-charge", DataCodecs.INT);
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anUnhitRunPoursTwoChargesPerStackIntoTheEnchantedSwordAtTheFirstLevel() {
    bench.ability("swords", "enchanting", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("swords", "enchanting", AbilitySlot.THIRD, FlowingScript.class)).isNotNull();
    run(sword(3), false);

    bench.advance(100);

    assertThat(charge(bench.player.inventory().mainHand())).isEqualTo(6);
  }

  @Test
  void theTopLevelPoursSixPerStack() {
    bench.ability("swords", "enchanting", AbilitySlot.THIRD, 3);
    run(sword(3), false);

    bench.advance(100);

    assertThat(charge(bench.player.inventory().mainHand())).isEqualTo(18);
  }

  @Test
  void aRunThatEndsWithYouHitPoursNothing() {
    bench.ability("swords", "enchanting", AbilitySlot.THIRD, 3);
    run(sword(3), false);
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.MAGIC, Id.minecraft("magic"), 2D,
        FinalDamage.IDENTITY));

    bench.advance(100);

    assertThat(charge(bench.player.inventory().mainHand())).isZero();
  }

  @Test
  void aPlainSwordGetsNothing() {
    bench.ability("swords", "enchanting", AbilitySlot.THIRD, 3);
    run(FakeItem.tool("iron_sword", 250), false);

    bench.advance(100);

    assertThat(charge(bench.player.inventory().mainHand())).isZero();
  }

  @Test
  void aSwordAtItsMaximumLevelsGetsNothing() {
    bench.ability("swords", "enchanting", AbilitySlot.THIRD, 3);
    run(sword(5), false);

    bench.advance(100);

    assertThat(charge(bench.player.inventory().mainHand())).isZero();
  }

  @Test
  void switchingSlotsBeforeTheRunEndsPoursNothing() {
    bench.ability("swords", "enchanting", AbilitySlot.THIRD, 3);
    run(sword(3), false);
    FakeItem other = sword(3);
    bench.player.inventory().setItem(1, other);
    bench.player.inventory().setHeldSlot(1);

    bench.advance(100);

    assertThat(charge(other)).isZero();
    assertThat(charge(bench.player.inventory().item(0))).isZero();
  }

  @Test
  void anEnchantedBookInTheOffHandIsIgnored() {
    bench.ability("swords", "enchanting", AbilitySlot.THIRD, 3);
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft("unbreaking"), 1);
    bench.player.inventory().setOffHand(book);
    run(FakeItem.tool("iron_sword", 250), false);

    bench.advance(100);

    assertThat(charge(bench.player.inventory().offHand())).isZero();
  }

  @Test
  void aRunAgainstFarmedMobsPoursNothing() {
    bench.ability("swords", "enchanting", AbilitySlot.THIRD, 3);
    run(sword(3), true);

    bench.advance(100);

    assertThat(charge(bench.player.inventory().mainHand())).isZero();
  }

  private FakeItem sword(int sharpness) {
    FakeItem sword = FakeItem.tool("iron_sword", 250);
    sword.setEnchantment(SHARPNESS, sharpness);
    return sword;
  }

  @Test
  void thePouredRunGlowsUpTheHeldSwordWithoutAFlight() {
    bench.ability("swords", "enchanting", AbilitySlot.THIRD, 1);
    try (SwordsCueSpy spy = new SwordsCueSpy();
         MockedStatic<FidelityKit> fidelity = mockStatic(FidelityKit.class, CALLS_REAL_METHODS)) {
      run(sword(3), false);
      bench.advance(100);

      List<SwordsCueSpy.Sent> sent = spy.named("flowing_script");
      assertThat(sent).hasSize(1);
      assertThat(sent.get(0).entity()).isEqualTo(bench.player);
      assertThat(sent.get(0).args().integer("stacks", 0)).isEqualTo(3);
      assertThat(sent.get(0).args().flag("raised")).isFalse();
      assertThat(sent.get(0).fallbackParticles()).containsOnly(Id.minecraft("enchant"));
      fidelity.verify(() -> FidelityKit.fly(any(), any(Loc.class), any(EntityRef.class)), never());
    }
  }

  private void run(FakeItem sword, boolean farmed) {
    bench.player.inventory().setHeldSlot(0);
    bench.player.holding(sword);
    bench.upgrade("swords", TempestFlow.class, 1);
    bench.upgrade("enchanting", Soulforged.class, 1);
    DuelMob foe = DuelMob.monster(bench.world, 2.5D, 0.5D);
    if (farmed) {
      MobOrigin.record(foe, CreatureSpawnEvent.Reason.SPAWNER);
    }
    for (int i = 0; i < 3; i++) {
      bench.kit.hit(bench.player, foe, 2D, false);
    }
  }

  private int charge(ItemRef item) {
    return item.data().getOrDefault(CHARGE, 0);
  }
}
