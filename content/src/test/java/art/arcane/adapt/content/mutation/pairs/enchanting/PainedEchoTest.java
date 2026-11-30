package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulReactiveDamage;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading TragOul, second ability: Pained Echo charges the held book from Will of Pain drains. */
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
    bench.player.holding(Moves.book("sharpness", 1));

    drain(4D, 6, true);
    assertThat(level()).isEqualTo(1);
    drain(4D, 14, true);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void theTopLevelNeedsHalfTheDrains() throws Exception {
    bench.ability("enchanting", "tragoul", AbilitySlot.SECOND, 3);
    bench.player.holding(Moves.book("sharpness", 1));

    drain(4D, 8, true);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void ordinaryHitsDoNotCharge() throws Exception {
    bench.ability("enchanting", "tragoul", AbilitySlot.SECOND, 3);
    bench.player.holding(Moves.book("sharpness", 1));

    drain(4D, 12, false);

    assertThat(level()).isEqualTo(1);
  }

  private void drain(double damage, int times, boolean reactive) throws Exception {
    Method apply = TragoulReactiveDamage.class.getDeclaredMethod("apply", Runnable.class);
    apply.setAccessible(true);
    for (int i = 0; i < times; i++) {
      TestMob zombie = TestMob.spawn(bench.platform, "zombie", 3D, 0D);
      Runnable hit = () -> bench.adapt.post(new EntityDamageByEntityEvent(zombie, bench.player, bench.player,
          DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
      if (reactive) {
        apply.invoke(null, hit);
      } else {
        hit.run();
      }
    }
  }

  private int level() {
    return bench.player.inventory().mainHand().storedEnchantments().get(SHARPNESS);
  }
}
