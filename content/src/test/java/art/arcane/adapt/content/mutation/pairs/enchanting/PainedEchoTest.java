package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulReactiveDamage;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading TragOul, second ability: Pained Echo charges a carried book from Will of Pain drains. */
class PainedEchoTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @Test
  void steadyDrainsRaiseTheBookAtTheFirstLevel() throws Exception {
    bench.ability("enchanting", "tragoul", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "tragoul", AbilitySlot.SECOND, PainedEcho.class)).isNotNull();
    swordAndOffHandBook();

    drain(4D, 11, true, false);
    assertThat(level(bench.player.inventory().offHand())).isEqualTo(1);
    drain(4D, 1, true, false);

    assertThat(level(bench.player.inventory().offHand())).isEqualTo(2);
  }

  @Test
  void theTopLevelNeedsHalfTheDrains() throws Exception {
    bench.ability("enchanting", "tragoul", AbilitySlot.SECOND, 3);
    swordAndOffHandBook();

    drain(4D, 6, true, false);

    assertThat(level(bench.player.inventory().offHand())).isEqualTo(2);
  }

  @Test
  void ordinaryHitsDoNotCharge() throws Exception {
    bench.ability("enchanting", "tragoul", AbilitySlot.SECOND, 3);
    swordAndOffHandBook();

    drain(4D, 12, false, false);

    assertThat(level(bench.player.inventory().offHand())).isEqualTo(1);
  }

  @Test
  void aMainHandBookStillCharges() throws Exception {
    bench.ability("enchanting", "tragoul", AbilitySlot.SECOND, 3);
    bench.player.holding(Moves.book("sharpness", 1));

    drain(4D, 6, true, false);

    assertThat(level(bench.player.inventory().mainHand())).isEqualTo(2);
  }

  @Test
  void aHotbarBookCharges() throws Exception {
    bench.ability("enchanting", "tragoul", AbilitySlot.SECOND, 3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.player.inventory().setItem(6, Moves.book("sharpness", 1));

    drain(4D, 6, true, false);

    assertThat(level(bench.player.inventory().item(6))).isEqualTo(2);
  }

  @Test
  void aSpawnerMobIsFarmed() throws Exception {
    bench.ability("enchanting", "tragoul", AbilitySlot.SECOND, 3);
    swordAndOffHandBook();

    drain(4D, 12, true, true);

    assertThat(level(bench.player.inventory().offHand())).isEqualTo(1);
  }

  private void swordAndOffHandBook() {
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));
  }

  private void drain(double damage, int times, boolean reactive, boolean spawner) throws Exception {
    Method apply = TragoulReactiveDamage.class.getDeclaredMethod("apply", Runnable.class);
    apply.setAccessible(true);
    for (int i = 0; i < times; i++) {
      TestMob zombie = TestMob.spawn(bench.platform, "zombie", 3D, 0D);
      if (spawner) {
        MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);
      }
      Runnable hit = () -> bench.adapt.post(new EntityDamageByEntityEvent(zombie, bench.player, bench.player,
          DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
      if (reactive) {
        apply.invoke(null, hit);
      } else {
        hit.run();
      }
    }
  }

  private static int level(ItemRef book) {
    return book.storedEnchantments().get(SHARPNESS);
  }
}
