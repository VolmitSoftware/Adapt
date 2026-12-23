package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.testkit.RecordingFx;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Architect leading Rift, second ability: Pocket Wand tops up a short wand stack from the ender chest. */
class PocketWandTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "rift", SkillRift.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aShortStackIsToppedUpFromTheEnderChest() {
    rig.learn(AbilitySlot.SECOND, 1, PocketWand.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 3);
    rig.bench.player.setSneaking(true);
    for (int x = -1; x <= 1; x++) {
      rig.block(x, SignatureBench.Y, 3, "stone");
    }
    FakeItem stored = FakeItem.of("stone");
    stored.setAmount(10);
    rig.bench.player.enderChest().setItem(0, stored);
    FakeItem hand = FakeItem.of("stone");
    rig.bench.player.holding(hand);

    rig.block(0, SignatureBench.Y, 4, "stone");
    rig.bench.adapt.post(new BlockPlaceEvent(rig.bench.player, rig.bench.world.blockAt(0, SignatureBench.Y, 4), FakeBlockState.of("air"),
        rig.bench.world.blockAt(0, SignatureBench.Y, 3), hand, Hand.MAIN_HAND));
    rig.bench.advance(1);

    assertThat(rig.bench.player.inventory().mainHand().amount()).isEqualTo(3);
    assertThat(rig.bench.player.enderChest().item(0).amount()).isEqualTo(8);
  }

  @Test
  void theRefillShowsAtTheMainHandNotAheadOfTheFeet() {
    rig.learn(AbilitySlot.SECOND, 1, PocketWand.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 3);
    rig.bench.player.setSneaking(true);
    for (int x = -1; x <= 1; x++) {
      rig.block(x, SignatureBench.Y, 3, "stone");
    }
    FakeItem stored = FakeItem.of("stone");
    stored.setAmount(10);
    rig.bench.player.enderChest().setItem(0, stored);
    FakeItem hand = FakeItem.of("stone");
    rig.bench.player.holding(hand);
    rig.bench.platform.fx().clear();

    rig.block(0, SignatureBench.Y, 4, "stone");
    rig.bench.adapt.post(new BlockPlaceEvent(rig.bench.player, rig.bench.world.blockAt(0, SignatureBench.Y, 4), FakeBlockState.of("air"),
        rig.bench.world.blockAt(0, SignatureBench.Y, 3), hand, Hand.MAIN_HAND));

    Loc point = FxAnchors.hand(rig.bench.player, Hand.MAIN_HAND);
    List<RecordingFx.Particle> pocket = rig.bench.platform.fx().particles().stream()
        .filter((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("reverse_portal"))).toList();
    assertThat(pocket).isNotEmpty().allSatisfy((RecordingFx.Particle p) -> {
      assertThat(p.x()).isCloseTo(point.x(), within(1.0E-6D));
      assertThat(p.y()).isCloseTo(point.y(), within(1.0E-6D));
      assertThat(p.z()).isCloseTo(point.z(), within(1.0E-6D));
    });
  }

  @Test
  void theHeldStackIsToppedUpOnceAfterThePlacement() {
    rig.learn(AbilitySlot.SECOND, 1, PocketWand.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 3);
    rig.bench.player.setSneaking(true);
    for (int x = -1; x <= 1; x++) {
      rig.block(x, SignatureBench.Y, 3, "stone");
    }
    FakeItem stored = FakeItem.of("stone");
    stored.setAmount(10);
    rig.bench.player.enderChest().setItem(0, stored);
    FakeItem hand = FakeItem.of("stone");
    rig.bench.player.holding(hand);

    rig.block(0, SignatureBench.Y, 4, "stone");
    rig.bench.adapt.post(new BlockPlaceEvent(rig.bench.player, rig.bench.world.blockAt(0, SignatureBench.Y, 4), FakeBlockState.of("air"),
        rig.bench.world.blockAt(0, SignatureBench.Y, 3), hand, Hand.MAIN_HAND));

    assertThat(hand.amount()).isEqualTo(1);
    hand.setAmount(0);
    rig.bench.advance(1);
    assertThat(rig.bench.player.inventory().mainHand().amount()).isEqualTo(2);
    assertThat(rig.bench.player.enderChest().item(0).amount()).isEqualTo(8);
  }

  @Test
  void withoutTheWandReadyNothingIsPulled() {
    rig.learn(AbilitySlot.SECOND, 3, PocketWand.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 3);
    rig.block(0, SignatureBench.Y, 3, "stone");
    FakeItem stored = FakeItem.of("stone");
    stored.setAmount(10);
    rig.bench.player.enderChest().setItem(0, stored);
    FakeItem hand = FakeItem.of("stone");
    rig.bench.player.holding(hand);

    rig.block(0, SignatureBench.Y, 4, "stone");
    rig.bench.adapt.post(new BlockPlaceEvent(rig.bench.player, rig.bench.world.blockAt(0, SignatureBench.Y, 4), FakeBlockState.of("air"),
        rig.bench.world.blockAt(0, SignatureBench.Y, 3), hand, Hand.MAIN_HAND));
    rig.bench.advance(1);

    assertThat(rig.bench.player.inventory().mainHand().amount()).isEqualTo(1);
  }

  @Test
  void tintedGlassLivingWallRefusesPullsNothing() {
    rig.close();
    rig = new ArchitectRig(data.resolve("wall"), "rift", SkillRift.class, SkillBlocking.class, SkillStealth.class);
    FakePlayer guard = rig.bench.platform.player("Guard", 0.5D, SignatureBench.Y, 0.5D);
    guard.inventory().setOffHand(FakeItem.tool("shield", 336));
    AdaptPlayer guardProfile = rig.bench.adapt.join(guard);
    new MutationKit(rig.bench.adapt, guardProfile).mutate("blocking", "stealth");
    guardProfile.getData().getSkillLine("blocking").setAdaptation(SkillHost.of(rig.bench.registry.getSkill("blocking"))
        .getUpgrades().stream().filter(LivingWall.class::isInstance).findFirst().orElseThrow(), 1);
    guard.setBlocking(true);
    guard.setSneaking(true);
    rig.bench.adapt.post(new PlayerToggleSneakEvent(guard, true));
    rig.bench.advance(21);
    guard.setSneaking(false);
    rig.bench.adapt.post(new PlayerToggleSneakEvent(guard, false));
    guard.setBlocking(false);
    List<BlockRef> wall = tintedGlass();
    assertThat(wall).isNotEmpty();
    BlockRef spot = wall.stream().max(Comparator.comparingInt(BlockRef::y)).orElseThrow();
    rig.bench.advance(11);
    rig.bench.adapt.post(new PlayerInteractEvent(guard, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        guard.inventory().mainHand(), spot, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
    rig.bench.advance(5);
    assertThat(tintedGlass()).isEmpty();

    rig.learn(AbilitySlot.SECOND, 1, PocketWand.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 3);
    rig.bench.player.moveTo(new Loc(rig.bench.world, spot.x() + 0.5D, SignatureBench.Y, spot.z() - 3.5D));
    rig.bench.player.setSneaking(true);
    BlockRef against = spot.relative(BlockFace.UP);
    for (int dx = -1; dx <= 1; dx++) {
      rig.block(against.x() + dx, against.y(), against.z(), "tinted_glass");
    }
    FakeItem stored = FakeItem.of("tinted_glass");
    stored.setAmount(10);
    rig.bench.player.enderChest().setItem(0, stored);
    FakeItem hand = FakeItem.of("tinted_glass");
    rig.bench.player.holding(hand);

    rig.block(spot.x(), spot.y(), spot.z(), "tinted_glass");
    BlockPlaceEvent placed = rig.bench.adapt.post(new BlockPlaceEvent(rig.bench.player, spot, FakeBlockState.of("air"),
        against, hand, Hand.MAIN_HAND));
    rig.bench.advance(1);

    assertThat(placed.isCancelled()).isTrue();
    assertThat(rig.bench.player.enderChest().item(0).amount()).isEqualTo(10);
  }

  private List<BlockRef> tintedGlass() {
    List<BlockRef> found = new ArrayList<>();
    for (int x = -4; x <= 4; x++) {
      for (int y = SignatureBench.Y - 1; y <= SignatureBench.Y + 3; y++) {
        for (int z = -4; z <= 5; z++) {
          BlockRef block = rig.bench.world.blockAt(x, y, z);
          if (Id.minecraft("tinted_glass").equals(block.type())) {
            found.add(block);
          }
        }
      }
    }
    return found;
  }
}
