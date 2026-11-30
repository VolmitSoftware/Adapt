package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.enchanting.upgraded.Soulforged;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Enchanting, third ability: Flowing Script pours an unhit flow run into the off hand book. */
class FlowingScriptTest {
  private static final DataKey<Integer> CHARGE = DataKey.adapt("echo-charge", DataCodecs.INT);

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
  void anUnhitRunPoursOneChargePerStackAtTheFirstLevel() {
    bench.ability("swords", "enchanting", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("swords", "enchanting", AbilitySlot.THIRD, FlowingScript.class)).isNotNull();
    run();

    bench.advance(100);

    assertThat(charge()).isEqualTo(3);
  }

  @Test
  void theTopLevelPoursThreePerStack() {
    bench.ability("swords", "enchanting", AbilitySlot.THIRD, 3);
    run();

    bench.advance(100);

    assertThat(charge()).isEqualTo(9);
  }

  @Test
  void aRunThatEndsWithYouHitPoursNothing() {
    bench.ability("swords", "enchanting", AbilitySlot.THIRD, 3);
    run();
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.MAGIC, Id.minecraft("magic"), 2D,
        FinalDamage.IDENTITY));

    bench.advance(100);

    assertThat(charge()).isZero();
  }

  private void run() {
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.upgrade("swords", TempestFlow.class, 1);
    bench.upgrade("enchanting", Soulforged.class, 1);
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft("unbreaking"), 1);
    bench.player.inventory().setOffHand(book);
    DuelMob foe = DuelMob.monster(bench.world, 2.5D, 0.5D);
    for (int i = 0; i < 3; i++) {
      bench.kit.hit(bench.player, foe, 2D, false);
    }
  }

  private int charge() {
    return bench.player.inventory().offHand().data().getOrDefault(CHARGE, 0);
  }
}
