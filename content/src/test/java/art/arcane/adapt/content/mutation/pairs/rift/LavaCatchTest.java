package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Nether, second ability: Lava Catch saves burning items into the ender chest. */
class LavaCatchTest {
  private static final Id DIAMOND = Id.minecraft("diamond");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anItemFallingIntoLavaNearYouGoesToTheEnderChest() {
    bench.ability("rift", "nether", AbilitySlot.SECOND, 1);
    bench.upgrade("rift", PocketRealm.class, 1);
    assertThat(bench.handler("rift", "nether", AbilitySlot.SECOND, LavaCatch.class)).isNotNull();
    FakeItemEntity item = drop(3.5D);

    EntityDamageEvent burn = burn(item, DamageCause.LAVA);

    assertThat(burn.isCancelled()).isTrue();
    assertThat(item.isValid()).isFalse();
    assertThat(bench.player.enderChest().contains(DIAMOND, 1)).isTrue();
  }

  @Test
  void theTopLevelCatchesFartherThanTheFirst() {
    bench.ability("rift", "nether", AbilitySlot.SECOND, 1);
    bench.upgrade("rift", PocketRealm.class, 1);
    FakeItemEntity far = drop(7.5D);

    assertThat(burn(far, DamageCause.FIRE).isCancelled()).isFalse();

    bench.kit.learn("rift", "nether", AbilitySlot.SECOND, 3);
    assertThat(burn(far, DamageCause.FIRE).isCancelled()).isTrue();
    assertThat(bench.player.enderChest().contains(DIAMOND, 1)).isTrue();
  }

  @Test
  void otherDamageToAnItemIsLeftAlone() {
    bench.ability("rift", "nether", AbilitySlot.SECOND, 3);
    bench.upgrade("rift", PocketRealm.class, 1);
    FakeItemEntity item = drop(2.5D);

    assertThat(burn(item, DamageCause.ENTITY_EXPLOSION).isCancelled()).isFalse();
    assertThat(item.isValid()).isTrue();
  }

  @Test
  void withoutAVoidMagnetTheItemBurns() {
    bench.ability("rift", "nether", AbilitySlot.SECOND, 3);
    FakeItemEntity item = drop(2.5D);

    assertThat(burn(item, DamageCause.LAVA).isCancelled()).isFalse();
    assertThat(item.isValid()).isTrue();
  }

  @Test
  void aPlayerWhoHasNotLearnedItLetsTheItemBurn() {
    bench.kit.mutate("rift", "nether");
    FakeItemEntity item = drop(2.5D);

    assertThat(burn(item, DamageCause.LAVA).isCancelled()).isFalse();
    assertThat(item.isValid()).isTrue();
  }

  private FakeItemEntity drop(double x) {
    return (FakeItemEntity) bench.world.dropItem(new Vec3(x, SignatureBench.Y, 0.5D), FakeItem.of("diamond"));
  }

  private EntityDamageEvent burn(FakeItemEntity item, DamageCause cause) {
    return bench.adapt.post(new EntityDamageEvent(item, cause, Id.minecraft("lava"), 4D, FinalDamage.IDENTITY));
  }
}
