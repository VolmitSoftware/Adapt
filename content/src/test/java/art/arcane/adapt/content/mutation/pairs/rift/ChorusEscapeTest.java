package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftVoidEscape;
import art.arcane.adapt.content.adaptation.rift.upgraded.Voidborn;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeWorld;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Herbalism, third ability: Chorus Escape pays a Void Skin save with chorus fruit. */
class ChorusEscapeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id CHORUS = Id.minecraft("chorus_fruit");
  private static final Id PEARL = Id.minecraft("ender_pearl");

  @Test
  void strandedFruitComesBackOnceAndNeverAsAPearl() {
    bench.player.data().set(DataKey.adapt("rift_void_skin_reserved_pearl", DataCodecs.STRING),
        "chorus:3:" + UUID.randomUUID());
    Voidborn born = bench.upgrade("rift", Voidborn.class, 1);
    born.escape.restoreStrandedReservation(bench.player);
    born.escape.restoreStrandedReservation(bench.player);
    assertThat(bench.count(CHORUS)).isEqualTo(3);
    assertThat(bench.count(PEARL)).isZero();
  }

  @Test
  void aNamedFruitIsNeverTaken() {
    bench.ability("rift", "herbalism", AbilitySlot.THIRD, 3);
    ready(1);
    bench.player.inventory().removeItem(CHORUS, 1);
    FakeItem named = new FakeItem(CHORUS, 1);
    named.setDisplayName("Orchard keepsake");
    bench.player.inventory().setItem(5, named);
    assertThat(lethal().isCancelled()).isFalse();
    assertThat(bench.count(CHORUS)).isOne();
  }

  @Test
  void aFullPackNeverSpillsAnEmergencyPearl() {
    bench.ability("rift", "herbalism", AbilitySlot.THIRD, 3);
    ready(5);
    for (int slot = 0; slot < 36; slot++) {
      if (bench.player.inventory().item(slot) == null || bench.player.inventory().item(slot).isEmpty()) {
        bench.player.inventory().setItem(slot, new FakeItem(Id.minecraft("stone"), 64));
      }
    }
    assertThat(lethal().isCancelled()).isTrue();
    bench.advance(1);
    assertThat(bench.count(CHORUS)).isEqualTo(4);
    assertThat(bench.count(PEARL)).isZero();
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void withNoPearlAChorusFruitPaysForTheSave() {
    bench.ability("rift", "herbalism", AbilitySlot.THIRD, 3);
    assertThat(bench.handler("rift", "herbalism", AbilitySlot.THIRD, ChorusEscape.class)).isNotNull();
    ready(4);
    Loc origin = bench.player.location();

    EntityDamageEvent hit = lethal();
    bench.advance(1);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(bench.player.location().distance(origin)).isGreaterThan(3D);
    assertThat(bench.count(CHORUS)).isEqualTo(3);
    assertThat(bench.count(PEARL)).isZero();
  }

  @Test
  void theFirstLevelSpendsThreeFruit() {
    bench.ability("rift", "herbalism", AbilitySlot.THIRD, 1);
    ready(4);

    assertThat(lethal().isCancelled()).isTrue();
    bench.advance(1);
    assertThat(bench.count(CHORUS)).isEqualTo(1);
  }

  @Test
  void tooFewFruitLetTheHitLand() {
    bench.ability("rift", "herbalism", AbilitySlot.THIRD, 1);
    ready(2);

    assertThat(lethal().isCancelled()).isFalse();
    assertThat(bench.count(CHORUS)).isEqualTo(2);
  }

  @Test
  void aSaveThatCannotHappenGivesTheFruitBack() {
    bench.ability("rift", "herbalism", AbilitySlot.THIRD, 3);
    bench.upgrade("rift", Voidborn.class, 1);
    bench.player.inventory().addItem(new FakeItem(CHORUS, 4));
    bench.player.setHealth(4D);
    bench.world.spawnLocation(new Loc(new FakeWorld("elsewhere"), 0D, 64D, 0D, 0F, 0F));

    assertThat(lethal().isCancelled()).isFalse();
    assertThat(bench.count(CHORUS)).isEqualTo(4);
    assertThat(bench.count(PEARL)).isZero();
  }

  @Test
  void withPearlsInThePackChorusFruitStillPaysAndThePearlsAreKept() {
    bench.ability("rift", "herbalism", AbilitySlot.THIRD, 3);
    ready(1);
    bench.player.inventory().addItem(new FakeItem(PEARL, 16));
    Loc origin = bench.player.location();

    EntityDamageEvent hit = lethal();
    bench.advance(1);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(bench.player.location().distance(origin)).isGreaterThan(3D);
    assertThat(bench.count(CHORUS)).isZero();
    assertThat(bench.count(PEARL)).isEqualTo(16);
  }

  @Test
  void aSaveThatCannotHappenGivesTheFruitBackWithPearlsPresent() {
    bench.ability("rift", "herbalism", AbilitySlot.THIRD, 3);
    bench.upgrade("rift", Voidborn.class, 1);
    bench.player.inventory().addItem(new FakeItem(CHORUS, 4));
    bench.player.inventory().addItem(new FakeItem(PEARL, 5));
    bench.player.setHealth(4D);
    bench.world.spawnLocation(new Loc(new FakeWorld("elsewhere"), 0D, 64D, 0D, 0F, 0F));

    assertThat(lethal().isCancelled()).isFalse();
    assertThat(bench.count(CHORUS)).isEqualTo(4);
    assertThat(bench.count(PEARL)).isEqualTo(5);
  }

  @Test
  void aSaveOnCooldownSpendsNoFruit() {
    bench.ability("rift", "herbalism", AbilitySlot.THIRD, 3);
    ready(4);
    bench.player.inventory().addItem(new FakeItem(PEARL, 2));
    RiftVoidEscape.DEATH_SAVE.activate(bench.player, System.currentTimeMillis(), 100_000L);

    assertThat(lethal().isCancelled()).isFalse();
    assertThat(bench.count(CHORUS)).isEqualTo(4);
    assertThat(bench.count(PEARL)).isEqualTo(2);
  }

  private void ready(int fruit) {
    bench.upgrade("rift", Voidborn.class, 1);
    for (int x = -VoidSaveBench.FLOOR; x <= VoidSaveBench.FLOOR; x++) {
      for (int z = -VoidSaveBench.FLOOR; z <= VoidSaveBench.FLOOR; z++) {
        bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
    bench.player.inventory().addItem(new FakeItem(CHORUS, fruit));
    bench.player.setHealth(4D);
  }

  private EntityDamageEvent lethal() {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.CUSTOM, Id.minecraft("generic"), 10D,
        FinalDamage.IDENTITY));
  }
}
