package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulVault;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Rift, third ability: Quiet Spoils sends an unseen kill's drops to your ender chest. */
class QuietSpoilsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anUnseenKillSendsTwoDropsToTheEnderChestAtTheFirstLevel() {
    bench.ability("stealth", "rift", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "rift", AbilitySlot.THIRD, QuietSpoils.class)).isNotNull();
    PairTests.unseen(bench);
    StealthPairMob mob = PairTests.mob(bench);
    bench.kit.hit(bench.player, mob, 1D, false);

    List<ItemRef> drops = die(mob);

    assertThat(drops).isEmpty();
    assertThat(bench.player.enderChest().contains(Id.minecraft("arrow"), 1)).isTrue();
    assertThat(bench.player.enderChest().contains(Id.minecraft("bone"), 1)).isTrue();
  }

  @Test
  void aPlayersInventoryNeverGoesIntoTheKillersEnderChest() {
    bench.ability("stealth", "rift", AbilitySlot.THIRD, 1);
    PairTests.unseen(bench);
    FakePlayer victim = bench.platform.player("Victim", 1.5D, SignatureBench.Y, 0.5D);
    bench.kit.hit(bench.player, victim, 1D, false);
    ItemRef bone = bench.platform.host().items().create(Id.minecraft("bone"));
    PlayerDeathEvent death = bench.adapt.post(new PlayerDeathEvent(victim, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, List.of(bone), 0, true, false, 0, 0, 0));

    assertThat(death.drops()).containsExactly(bone);
    assertThat(bench.player.enderChest().contains(bone.type(), 1)).isFalse();
  }

  @Test
  void aCancelledKillCannotMoveTheDrops() {
    bench.ability("stealth", "rift", AbilitySlot.THIRD, 1);
    PairTests.unseen(bench);
    StealthPairMob mob = PairTests.mob(bench);
    bench.kit.hit(bench.player, mob, 1D, false);
    ItemRef bone = bench.platform.host().items().create(Id.minecraft("bone"));
    EntityDeathEvent death = new EntityDeathEvent(mob, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, List.of(bone), 0);
    death.setPlatformCancelled(true);

    assertThat(bench.adapt.post(death).drops()).containsExactly(bone);
    assertThat(bench.player.enderChest().contains(bone.type(), 1)).isFalse();
  }

  @Test
  void aSeenKillKeepsItsDrops() {
    bench.ability("stealth", "rift", AbilitySlot.THIRD, 3);
    StealthPairMob mob = PairTests.mob(bench);
    bench.kit.hit(bench.player, mob, 1D, false);

    assertThat(die(mob)).hasSize(2);
  }

  @Test
  void aSoulLinkedDropIsLeftForItsOwnersLink() {
    bench.ability("stealth", "rift", AbilitySlot.THIRD, 1);
    PairTests.unseen(bench);
    StealthPairMob mob = PairTests.mob(bench);
    bench.kit.hit(bench.player, mob, 1D, false);
    ItemRef sword = bench.platform.host().items().create(Id.minecraft("diamond_sword"));
    EnchantingSoulVault.link(sword, "token");
    List<ItemRef> drops = new ArrayList<>(List.of(sword, bench.platform.host().items().create(Id.minecraft("bone"))));

    List<ItemRef> left = bench.adapt.post(new EntityDeathEvent(mob, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, drops, 0)).drops();

    assertThat(left).extracting(ItemRef::type).containsExactly(Id.minecraft("diamond_sword"));
    assertThat(bench.player.enderChest().contains(Id.minecraft("diamond_sword"), 1)).isFalse();
    assertThat(bench.player.enderChest().contains(Id.minecraft("bone"), 1)).isTrue();
  }

  private List<ItemRef> die(StealthPairMob mob) {
    List<ItemRef> drops = new ArrayList<>(List.of(bench.platform.host().items().create(Id.minecraft("bone")),
        bench.platform.host().items().create(Id.minecraft("arrow"))));
    return bench.adapt.post(new EntityDeathEvent(mob, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        drops, 0)).drops();
  }
}
