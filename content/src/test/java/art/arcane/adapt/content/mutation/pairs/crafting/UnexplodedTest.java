package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.ItemMergeEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.MutationKit;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Chronos, third ability: Unexploded rewinds the blocks a blast took, paying stored time. */
class UnexplodedTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final Id AIR = Id.minecraft("air");
  private static final int Y = 64;
  private static final int BOTTLE_SLOT = 8;

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aRewindPutsTheBlastBackAndTakesItsDrops() {
    learn(1);
    bottle(60D);
    List<AdaptEffectEvent> cues = craft.cues(CraftingPairCues.UNEXPLODED);
    blast(0, 1, 2);

    assertThat(craft.bench.world.items()).hasSize(3);
    rewind();
    craft.bench.advance(5);

    assertThat(types(0, 1, 2)).containsOnly(STONE);
    assertThat(craft.bench.world.items().stream().filter(FakeItemEntity::isValid)).isEmpty();
    assertThat(ChronoTimeBottle.getStoredSeconds(craft.bench.player.inventory().item(BOTTLE_SLOT)))
        .isCloseTo(59D, within(1.0E-6D));
    assertThat(cues).hasSize(1);
  }

  @Test
  void aBlockWhoseDropWasPickedUpStaysGone() {
    learn(1);
    bottle(60D);
    blast(0, 1, 2);
    craft.bench.world.items().get(0).remove();

    rewind();
    craft.bench.advance(5);

    assertThat(types(0, 1, 2)).containsExactlyInAnyOrder(AIR, STONE, STONE);
  }

  @Test
  void aSpotFilledSinceIsLeftAlone() {
    learn(1);
    bottle(60D);
    blast(0);
    craft.bench.world.set(0, Y, 0, "dirt");

    rewind();
    craft.bench.advance(5);

    assertThat(craft.bench.world.blockAt(0, Y, 0).type()).isEqualTo(Id.minecraft("dirt"));
    assertThat(ChronoTimeBottle.getStoredSeconds(craft.bench.player.inventory().item(BOTTLE_SLOT)))
        .isCloseTo(60D, within(1.0E-6D));
  }

  @Test
  void aProtectedSpotIsNotRestored() {
    learn(1);
    bottle(60D);
    blast(0);
    Protector claim = new NoBuilding();
    AdaptApi.protection().register(claim);
    try {
      rewind();
      craft.bench.advance(5);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(craft.bench.world.blockAt(0, Y, 0).type()).isEqualTo(AIR);
  }

  @Test
  void heldDropsDoNotMerge() {
    learn(1);
    blast(0, 1);
    List<FakeItemEntity> drops = craft.bench.world.items();

    ItemMergeEvent merge = craft.bench.adapt.post(new ItemMergeEvent(drops.get(0), drops.get(1)));

    assertThat(merge.isCancelled()).isTrue();
  }

  @Test
  void anEmptyBottleRewindsNothing() {
    learn(1);
    blast(0);

    rewind();
    craft.bench.advance(5);

    assertThat(craft.bench.world.blockAt(0, Y, 0).type()).isEqualTo(AIR);
  }

  @Test
  void theCooldownHoldsTheNextRewind() {
    learn(1);
    bottle(60D);
    blast(0);
    rewind();
    craft.bench.advance(5);
    blast(1);

    rewind();
    craft.bench.advance(5);

    assertThat(craft.bench.world.blockAt(1, Y, 0).type()).isEqualTo(AIR);
  }

  @Test
  void higherLevelsReachFurtherFromTheClick() {
    learn(1);
    bottle(60D);
    blast(20);
    rewind();
    craft.bench.advance(5);
    assertThat(craft.bench.world.blockAt(20, Y, 0).type()).isEqualTo(AIR);

    craft.bench.kit.learn("crafting", "chronos", AbilitySlot.THIRD, 3);
    craft.bench.player.inventory().setItem(BOTTLE_SLOT, ChronoTimeBottle.withStoredSeconds(60D));
    rewind();
    craft.bench.advance(5);
    assertThat(craft.bench.world.blockAt(20, Y, 0).type()).isEqualTo(STONE);
  }

  private void learn(int level) {
    craft.ability(AbilitySlot.THIRD, level, Unexploded.class);
  }

  private void bottle(double seconds) {
    craft.bench.player.inventory().setItem(BOTTLE_SLOT, ChronoTimeBottle.withStoredSeconds(seconds));
  }

  /** Sets stone at each x, blows it up with full yield and clears it the way the game does. */
  private void blast(int... xs) {
    List<BlockRef> blocks = new ArrayList<>();
    for (int x : xs) {
      craft.bench.world.set(x, Y, 0, "stone");
      blocks.add(craft.bench.world.blockAt(x, Y, 0));
    }
    EntityRef creeper = MutationKit.zombie(craft.bench.world, 0.5D, Y, 2.5D);
    EntityExplodeEvent e = craft.bench.adapt.post(new EntityExplodeEvent(creeper,
        new Loc(craft.bench.world, 0.5D, Y, 0.5D), blocks, 1F));
    assertThat(e.yield()).isZero();
    for (int x : xs) {
      craft.bench.world.set(x, Y, 0, "air");
    }
    creeper.remove();
  }

  private void rewind() {
    ItemRef clock = FakeItem.of("clock");
    craft.bench.player.holding(clock);
    craft.bench.player.setSneaking(true);
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        clock, craft.bench.world.blockAt(0, Y - 1, 0), null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private List<Id> types(int... xs) {
    List<Id> types = new ArrayList<>();
    for (int x : xs) {
      types.add(craft.bench.world.blockAt(x, Y, 0).type());
    }
    return types;
  }

  private static final class NoBuilding implements Protector {
    @Override
    public String name() {
      return "nobuilding";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.BLOCK_PLACE;
    }
  }
}
