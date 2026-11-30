package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Taming, first ability: Collar Binding stores book enchantments on a pet. */
class CollarBindingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void aProtectionBookCutsThePetsDamage() {
    bench.ability("enchanting", "taming", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("enchanting", "taming", AbilitySlot.FIRST, CollarBinding.class)).isNotNull();
    TestMob wolf = pet();

    bind(wolf, Moves.book("protection", 4));

    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
    assertThat(Moves.hurt(bench, wolf, DamageCause.MAGIC, "magic", 10D).damage()).isCloseTo(8.8D, within(1.0E-9D));
  }

  @Test
  void sharpnessAddsBiteAndThornsHurtsAttackersFromTheSecondBook() {
    bench.ability("enchanting", "taming", AbilitySlot.FIRST, 2);
    TestMob wolf = pet();
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 4D, 0D);

    bind(wolf, Moves.book("sharpness", 2));
    bind(wolf, Moves.book("thorns", 3));

    assertThat(Moves.hit(bench, wolf, zombie, 4D).damage()).isCloseTo(5D, within(1.0E-9D));
    Moves.hit(bench, zombie, wolf, 2D);
    assertThat(zombie.damageTaken()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void theFirstLevelTakesOnlyOneBook() {
    bench.ability("enchanting", "taming", AbilitySlot.FIRST, 1);
    TestMob wolf = pet();

    bind(wolf, Moves.book("protection", 1));
    bind(wolf, Moves.book("protection", 4));

    assertThat(bench.player.inventory().mainHand().isEmpty()).isFalse();
  }

  private TestMob pet() {
    TestMob wolf = TestMob.spawn(bench.platform, "wolf", 2D, 0D);
    wolf.setTameOwner(bench.player.uuid());
    return wolf;
  }

  private void bind(TestMob pet, art.arcane.adapt.platform.item.ItemRef book) {
    bench.player.inventory().setMainHand(book);
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, pet, Hand.MAIN_HAND, new Vec3(0D, 0D, 0D)));
  }
}
