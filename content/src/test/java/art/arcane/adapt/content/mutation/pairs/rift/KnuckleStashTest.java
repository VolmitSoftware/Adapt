package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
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

/** Rift leading Unarmed, third ability: Knuckle Stash sends bare hand kill drops to the ender chest. */
class KnuckleStashTest {
  private static final Id BONE = Id.minecraft("bone");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBareHandKillSendsItsDropsToTheEnderChest() {
    bench.ability("rift", "unarmed", AbilitySlot.THIRD, 1);
    bench.upgrade("rift", PocketRealm.class, 1);
    assertThat(bench.handler("rift", "unarmed", AbilitySlot.THIRD, KnuckleStash.class)).isNotNull();

    EntityDeathEvent death = kill(stack("bone", 3), stack("iron_ingot", 1));

    assertThat(death.drops()).isEmpty();
    assertThat(bench.player.enderChest().contains(BONE, 3)).isTrue();
    assertThat(bench.player.enderChest().contains(Id.minecraft("iron_ingot"), 1)).isTrue();
  }

  @Test
  void theFirstLevelStashesTwelveItemsAndDropsTheRest() {
    bench.ability("rift", "unarmed", AbilitySlot.THIRD, 1);
    bench.upgrade("rift", PocketRealm.class, 1);

    EntityDeathEvent death = kill(stack("bone", 18));

    assertThat(bench.player.enderChest().contains(BONE, 12)).isTrue();
    assertThat(bench.player.enderChest().contains(BONE, 13)).isFalse();
    assertThat(death.drops()).singleElement().extracting(ItemRef::amount).isEqualTo(6);
  }

  @Test
  void theTopLevelStashesFortyEight() {
    bench.ability("rift", "unarmed", AbilitySlot.THIRD, 3);
    bench.upgrade("rift", PocketRealm.class, 1);

    EntityDeathEvent death = kill(stack("bone", 52));

    assertThat(bench.player.enderChest().contains(BONE, 48)).isTrue();
    assertThat(death.drops()).singleElement().extracting(ItemRef::amount).isEqualTo(4);
  }

  @Test
  void withoutAVoidMagnetTheDropsFallAsUsual() {
    bench.ability("rift", "unarmed", AbilitySlot.THIRD, 3);

    EntityDeathEvent death = kill(stack("bone", 3));

    assertThat(death.drops()).hasSize(1);
  }

  @Test
  void aSwordKillDropsAsUsual() {
    bench.ability("rift", "unarmed", AbilitySlot.THIRD, 3);
    bench.upgrade("rift", PocketRealm.class, 1);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    EntityDeathEvent death = kill(stack("bone", 3));

    assertThat(death.drops()).hasSize(1);
    assertThat(bench.player.enderChest().contains(BONE, 1)).isFalse();
  }

  private EntityDeathEvent kill(ItemRef... drops) {
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    return bench.adapt.post(new EntityDeathEvent(zombie, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, List.of(drops), 0));
  }

  private static ItemRef stack(String type, int amount) {
    FakeItem item = FakeItem.of(type);
    item.setAmount(amount);
    return item;
  }
}
