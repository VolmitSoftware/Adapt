package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading TragOul, third ability: Banked Globes stores uncollected Bone Harvest globes in the ender chest. */
class BankedGlobesTest {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id MAGMA_CREAM = Id.minecraft("magma_cream");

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
  void aGlobeLeftLyingGoesToTheEnderChestAfterTheDelay() {
    bench.ability("rift", "tragoul", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "tragoul", AbilitySlot.THIRD, BankedGlobes.class)).isNotNull();
    ItemEntityRef globe = kill(SNOWBALL, bench.player.uuid());

    bench.advance(60);
    assertThat(globe.isValid()).isTrue();
    bench.advance(50);

    assertThat(globe.isValid()).isFalse();
    assertThat(bench.player.enderChest().contains(SNOWBALL, 1)).isTrue();
  }

  @Test
  void theTopLevelBanksSooner() {
    bench.ability("rift", "tragoul", AbilitySlot.THIRD, 3);
    ItemEntityRef globe = kill(SNOWBALL, bench.player.uuid());

    bench.advance(65);

    assertThat(globe.isValid()).isFalse();
    assertThat(bench.player.enderChest().contains(SNOWBALL, 1)).isTrue();
  }

  @Test
  void aBankedBloodGlobeGivesItsBuffWhenUsed() {
    bench.ability("rift", "tragoul", AbilitySlot.THIRD, 3);
    kill(MAGMA_CREAM, bench.player.uuid());
    bench.advance(65);
    ItemRef banked = bench.player.enderChest().item(bench.player.enderChest().first(MAGMA_CREAM));
    bench.player.inventory().setMainHand(banked);

    PlayerInteractEvent use = bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR,
        Hand.MAIN_HAND, banked, null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(use.useItem()).isEqualTo(UseResult.DENY);
    assertThat(bench.player.hasEffect(Id.minecraft("regeneration"))).isTrue();
    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  @Test
  void aBankedGlobeClickOnACraftingTableWithoutSneakingOpensTheTable() {
    bench.ability("rift", "tragoul", AbilitySlot.THIRD, 3);
    kill(MAGMA_CREAM, bench.player.uuid());
    bench.advance(65);
    ItemRef banked = bench.player.enderChest().item(bench.player.enderChest().first(MAGMA_CREAM));
    bench.player.inventory().setMainHand(banked);
    bench.world.set(2, SignatureBench.Y, 0, "crafting_table");

    PlayerInteractEvent use = bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK,
        Hand.MAIN_HAND, banked, bench.world.blockAt(2, SignatureBench.Y, 0), BlockFace.WEST, null, null, null));

    assertThat(use.useBlock()).isEqualTo(UseResult.DEFAULT);
    assertThat(use.useItem()).isEqualTo(UseResult.DENY);
    assertThat(bench.player.hasEffect(Id.minecraft("regeneration"))).isFalse();
    assertThat(bench.player.inventory().mainHand().isEmpty()).isFalse();
  }

  @Test
  void aBankedGlobeIsInertForAPlayerWithoutTheAbility() {
    bench.ability("rift", "tragoul", AbilitySlot.THIRD, 3);
    kill(MAGMA_CREAM, bench.player.uuid());
    bench.advance(65);
    ItemRef banked = bench.player.enderChest().item(bench.player.enderChest().first(MAGMA_CREAM));
    FakePlayer stranger = bench.platform.player("Stranger", 0.5D, SignatureBench.Y, 2.5D);
    bench.adapt.join(stranger);
    stranger.inventory().setMainHand(banked);

    PlayerInteractEvent use = bench.adapt.post(new PlayerInteractEvent(stranger, InteractAction.RIGHT_CLICK_AIR,
        Hand.MAIN_HAND, banked, null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(use.useItem()).isEqualTo(UseResult.DENY);
    assertThat(stranger.hasEffect(Id.minecraft("regeneration"))).isFalse();
    assertThat(stranger.inventory().mainHand().isEmpty()).isFalse();
  }

  @Test
  void anotherPlayersGlobeIsLeftAlone() {
    bench.ability("rift", "tragoul", AbilitySlot.THIRD, 3);
    ItemEntityRef globe = kill(SNOWBALL, UUID.randomUUID());

    bench.advance(65);

    assertThat(globe.isValid()).isTrue();
    assertThat(bench.player.enderChest().contains(SNOWBALL, 1)).isFalse();
  }

  private ItemEntityRef kill(Id kind, UUID owner) {
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    ItemEntityRef globe = bench.world.dropItem(new Vec3(3.5D, SignatureBench.Y + 0.35D, 0.5D), FakeItem.of(kind.path()));
    globe.setOwner(owner);
    globe.data().set(TragoulBoneHarvest.GLOBE_KEY, (byte) 1);
    bench.adapt.post(new EntityDeathEvent(zombie, bench.player, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        List.of(), 0));
    return globe;
  }
}
