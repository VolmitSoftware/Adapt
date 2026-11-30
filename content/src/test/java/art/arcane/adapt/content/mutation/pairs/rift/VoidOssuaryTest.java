package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillTragOul;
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
import static org.assertj.core.api.Assertions.within;

/** Rift leading TragOul, second ability: Void Ossuary spends an ender chest bone when the inventory has none. */
class VoidOssuaryTest {
  private static final Id BONE = Id.minecraft("bone");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillTragOul.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBoneFromTheEnderChestAbsorbsPartOfTheUsualShare() {
    bench.ability("rift", "tragoul", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "tragoul", AbilitySlot.SECOND, VoidOssuary.class)).isNotNull();
    Deathless deathless = bench.upgrade("tragoul", Deathless.class, 1);
    bench.player.enderChest().addItem(new FakeItem(BONE, 2));

    EntityDamageEvent hit = hit();

    double share = deathless.getAbsorbPercent(1) * 0.6D;
    assertThat(hit.damage()).isCloseTo(10D * (1D - share), within(1.0E-9D));
    assertThat(bench.player.enderChest().contains(BONE, 2)).isFalse();
    assertThat(bench.player.enderChest().contains(BONE, 1)).isTrue();
  }

  @Test
  void theTopLevelAbsorbsTheWholeUsualShare() {
    bench.ability("rift", "tragoul", AbilitySlot.SECOND, 3);
    Deathless deathless = bench.upgrade("tragoul", Deathless.class, 3);
    bench.player.enderChest().addItem(new FakeItem(BONE, 1));

    EntityDamageEvent hit = hit();

    assertThat(hit.damage()).isCloseTo(10D * (1D - deathless.getAbsorbPercent(3)), within(1.0E-9D));
  }

  @Test
  void aBoneInTheInventoryIsSpentFirstAndTheChestKeepsItsOwn() {
    bench.ability("rift", "tragoul", AbilitySlot.SECOND, 3);
    bench.upgrade("tragoul", Deathless.class, 1);
    bench.player.inventory().addItem(new FakeItem(BONE, 1));
    bench.player.enderChest().addItem(new FakeItem(BONE, 1));

    hit();

    assertThat(bench.player.enderChest().contains(BONE, 1)).isTrue();
    assertThat(bench.player.inventory().contains(BONE, 1)).isFalse();
  }

  @Test
  void withoutBoneArmorTheChestBoneStays() {
    bench.ability("rift", "tragoul", AbilitySlot.SECOND, 3);
    bench.player.enderChest().addItem(new FakeItem(BONE, 1));

    EntityDamageEvent hit = hit();

    assertThat(hit.damage()).isEqualTo(10D);
    assertThat(bench.player.enderChest().contains(BONE, 1)).isTrue();
  }

  private EntityDamageEvent hit() {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        10D, FinalDamage.IDENTITY));
  }
}
