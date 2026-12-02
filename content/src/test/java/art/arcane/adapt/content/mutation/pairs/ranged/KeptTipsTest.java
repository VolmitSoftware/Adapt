package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedArrowRecovery;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Crafting, second ability: Kept Tips returns some tipped arrows with their tip. */
class KeptTipsTest {
  private static final Id TIPPED = Id.minecraft("tipped_arrow");
  private static final PotionContents POISON = PotionContents.of(Id.minecraft("poison"));

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillCrafting.class));
    archery = new Archery(bench);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 6.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void everySecondTippedHitComesBackWithItsTipAtTheTopLevel() {
    bench.ability("ranged", "crafting", AbilitySlot.SECOND, 3);
    archery.learn("ranged", RangedArrowRecovery.ID, RangedArrowRecovery.class, 1);

    tippedHit();
    tippedHit();

    assertThat(bench.count(TIPPED)).isEqualTo(1);
    ItemRef kept = bench.player.inventory().item(bench.player.inventory().first(TIPPED));
    assertThat(kept.potionContents()).contains(POISON);
  }

  @Test
  void theFirstLevelKeepsOneInFour() {
    bench.ability("ranged", "crafting", AbilitySlot.SECOND, 1);
    archery.learn("ranged", RangedArrowRecovery.ID, RangedArrowRecovery.class, 1);

    tippedHit();
    tippedHit();
    tippedHit();
    assertThat(bench.count(TIPPED)).isZero();
    tippedHit();
    assertThat(bench.count(TIPPED)).isEqualTo(1);
  }

  @Test
  void aKeptTipIsTheOnlyArrowThatHitReturns() throws ReflectiveOperationException {
    KeptTips kept = bench.handler("ranged", "crafting", AbilitySlot.SECOND, KeptTips.class);
    bench.ability("ranged", "crafting", AbilitySlot.SECOND, 3);
    kept.getConfig().keepEveryByLevel = new int[]{1, 1, 1};
    RangedArrowRecovery recovery = archery.learn("ranged", RangedArrowRecovery.ID, RangedArrowRecovery.class, 1);
    Object config = recovery.getConfig();
    Field chance = config.getClass().getDeclaredField("hitChance");
    chance.setAccessible(true);
    chance.set(config, new double[]{100D});

    FakeProjectile arrow = archery.loose();
    FakeItem carried = new FakeItem(TIPPED, 1);
    carried.setPotionContents(POISON);
    arrow.setItem(carried);
    arrow.setArrowPotion(POISON);
    archery.hit(arrow, zombie, 3D);
    bench.advance(2);

    assertThat(bench.count(TIPPED) + bench.count(Archery.ARROW)).isEqualTo(1);
  }

  @Test
  void plainArrowsKeepNoTip() {
    bench.ability("ranged", "crafting", AbilitySlot.SECOND, 3);
    archery.hit(archery.loose(), zombie, 3D);
    archery.hit(archery.loose(), zombie, 3D);
    bench.advance(1);
    assertThat(bench.count(TIPPED)).isZero();
  }

  @Test
  void aPlayerWithoutTheMutationKeepsNoTip() {
    tippedHit();
    tippedHit();

    assertThat(bench.count(TIPPED)).isZero();
  }

  private void tippedHit() {
    FakeProjectile arrow = archery.loose();
    arrow.setArrowPotion(POISON);
    arrow.setPickupRule(ArrowPickup.ALLOWED);
    archery.hit(arrow, zombie, 3D);
    bench.advance(1);
  }
}
