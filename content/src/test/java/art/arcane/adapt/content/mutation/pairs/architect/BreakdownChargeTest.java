package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.adaptation.crafting.upgraded.Unmaker;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.engine.platform.EngineRecipeView;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.recipe.RecipeChoice;
import art.arcane.adapt.platform.recipe.RecipeView;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static art.arcane.adapt.content.mutation.signature.SignatureBench.Y;
import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Crafting, second ability: Breakdown Charge unmakes a crafted block you placed into a burst in a fight. */
class BreakdownChargeTest {
  private static final Id STAIRS = Id.minecraft("stone_brick_stairs");
  private static final Id BRICKS = Id.minecraft("bricks");
  private static final Id BRICK = Id.minecraft("brick");
  private static final Id STONE_BRICKS = Id.minecraft("stone_bricks");
  private static final Id DIRT = Id.minecraft("dirt");

  @TempDir
  Path data;

  private ArchitectRig rig;
  private OwnedWorld owned;
  private BreakdownCharge charge;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "crafting", SkillCrafting.class);
    owned = new OwnedWorld();
    recipe(STAIRS, STONE_BRICKS, List.of("S  ", "SS ", "SSS"), 4);
    recipe(BRICKS, BRICK, List.of("BB", "BB"), 1);
    recipe(STONE_BRICKS, Id.minecraft("stone"), List.of("SS", "SS"), 4);
    rig.bench.player.setSneaking(true);
    try {
      Thread.sleep(2L);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }

  @AfterEach
  void stop() {
    owned.close();
    rig.close();
  }

  private void relearn(int level) {
    rig.bench.kit.learn("architect", "crafting", AbilitySlot.SECOND, level);
  }

  private void learn(int level) {
    charge = rig.learn(AbilitySlot.SECOND, level, BreakdownCharge.class);
  }

  private void recipe(Id result, Id ingredient, List<String> shape, int amount) {
    FakeItem made = FakeItem.of(result.path());
    made.setAmount(amount);
    rig.bench.platform.recipes().serverRecipe(new EngineRecipeView(result, RecipeView.Kind.SHAPED, shape,
        Map.of('S', RecipeChoice.ofTypes(List.of(ingredient)), 'B', RecipeChoice.ofTypes(List.of(ingredient))), List.of(), made));
  }

  /** A block of {@code type} the bench player placed at x, z. */
  private BlockRef placed(int x, int z, String type) {
    BlockRef block = rig.block(x, Y, z, type);
    owned.own(block, rig.bench.player);
    return block;
  }

  private void fight(FakeLiving mob) {
    new CombatTag.Feed().on(new EntityDamageByEntityEvent(mob, rig.bench.player, rig.bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));
  }

  private PlayerInteractEvent punch(BlockRef block) {
    return rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND,
        rig.bench.player.inventory().mainHand(), block, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private double expected(int level, Id type, double multiplier) {
    return (new double[]{4D, 6D, 8D}[level - 1] + ArchitectBrickbat.heft(type)) * multiplier;
  }

  @Test
  void aPlacedBrickStairBurstsAndDamagesNearbyHostiles() {
    learn(1);
    BlockRef stairs = placed(2, 2, "stone_brick_stairs");
    FakeLiving near = rig.zombie(2.5D, Y, 3.5D);
    FakeLiving far = rig.zombie(2.5D, Y, 12.5D);
    fight(near);

    punch(stairs);
    rig.bench.advance(5);

    assertThat(stairs.isAir()).isTrue();
    assertThat(near.damageTaken()).isCloseTo(expected(1, STAIRS, 1.5D), Offset.offset(0.01D));
    assertThat(far.damageTaken()).isZero();
    assertThat(near.velocity().length()).isGreaterThan(0D);
    assertThat(rig.bench.count(STAIRS)).isEqualTo(1);
  }

  @Test
  void theTopLevelBurstHitsHarderAndReachesFarther() {
    learn(3);
    BlockRef block = placed(2, 2, "stone_bricks");
    FakeLiving edge = rig.zombie(2.5D, Y, 7.0D);
    fight(edge);

    punch(block);
    rig.bench.advance(5);

    assertThat(edge.damageTaken()).isCloseTo(expected(3, STONE_BRICKS, 1.25D), Offset.offset(0.01D));
    assertThat(rig.bench.count(STONE_BRICKS)).isEqualTo(1);
  }

  @Test
  void theDroppedPartsAreWhatUnmakerGivesOrTheBlockItself() {
    learn(1);
    BlockRef bricks = placed(2, 2, "bricks");
    List<ItemRef> unmade = Unmaker.parts(bricks.state());
    int expected = unmade == null ? 1 : unmade.stream().filter((ItemRef part) -> part.type().equals(BRICK)).mapToInt(ItemRef::amount).sum();
    FakeLiving mob = rig.zombie(2.5D, Y, 3.5D);
    fight(mob);

    punch(bricks);
    rig.bench.advance(5);

    assertThat(bricks.isAir()).isTrue();
    assertThat(unmade == null ? rig.bench.count(BRICKS) : rig.bench.count(BRICK)).isEqualTo(expected);
  }

  @Test
  void aBlockUnmakerRefusesBurstsNothing() {
    learn(1);
    Subscription refused = Unmaker.deny((ItemRef item) -> item.type().equals(STAIRS));
    try {
      BlockRef stairs = placed(2, 2, "stone_brick_stairs");
      FakeLiving mob = rig.zombie(2.5D, Y, 3.5D);
      fight(mob);

      punch(stairs);
      rig.bench.advance(5);

      assertThat(stairs.isAir()).isFalse();
      assertThat(mob.damageTaken()).isZero();
    } finally {
      refused.cancel();
    }
  }

  @Test
  void naturalBlocksBlocksOfOthersAndUncraftedMaterialsDoNotTrigger() {
    learn(1);
    FakeLiving mob = rig.zombie(2.5D, Y, 3.5D);
    fight(mob);
    BlockRef natural = rig.block(2, Y, 2, "stone_brick_stairs");
    BlockRef other = rig.block(4, Y, 2, "stone_brick_stairs");
    FakePlayer stranger = rig.bench.platform.player("Stranger", 9.5D, Y, 9.5D);
    owned.own(other, stranger);
    BlockRef dirt = placed(6, 2, "dirt");

    punch(natural);
    punch(other);
    punch(dirt);
    rig.bench.advance(5);

    assertThat(natural.isAir()).isFalse();
    assertThat(other.isAir()).isFalse();
    assertThat(dirt.type()).isEqualTo(DIRT);
    assertThat(mob.damageTaken()).isZero();
  }

  @Test
  void outsideACombatTheSneakPunchDoesNotUnmake() {
    learn(1);
    charge.getConfig().combatWindowMillis = 1L;
    BlockRef stairs = placed(2, 2, "stone_brick_stairs");
    FakeLiving mob = rig.zombie(2.5D, Y, 3.5D);
    fight(mob);
    try {
      Thread.sleep(5L);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }

    punch(stairs);
    rig.bench.advance(5);

    assertThat(stairs.isAir()).isFalse();
    assertThat(mob.damageTaken()).isZero();
  }

  @Test
  void aSwingAtABlockPastArmsReachBurstsItOnlyInsideTheLevelsRange() {
    learn(1);
    FakeLiving mob = rig.zombie(0.5D, Y, 9.5D);
    fight(mob);
    BlockRef block = rig.block(0, Y + 1, 8, "stone_bricks");
    owned.own(block, rig.bench.player);
    rig.bench.player.moveTo(new Loc(rig.bench.world, 0.5D, Y, 0.5D));

    rig.bench.adapt.post(new PlayerAnimationEvent(rig.bench.player, PlayerAnimationEvent.Animation.ARM_SWING));
    rig.bench.advance(5);
    assertThat(block.isAir()).as("eight blocks is past the level 1 range of six").isFalse();

    relearn(2);
    rig.bench.adapt.post(new PlayerAnimationEvent(rig.bench.player, PlayerAnimationEvent.Animation.ARM_SWING));
    rig.bench.advance(5);

    assertThat(block.isAir()).isTrue();
    assertThat(mob.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void aPlayerInTheBurstTakesHalfAndIsNotKnockedBack() {
    learn(1);
    BlockRef stairs = placed(2, 2, "stone_brick_stairs");
    FakePlayer rival = rig.bench.platform.player("Rival", 2.5D, Y, 3.5D);
    FakeLiving mob = rig.zombie(3.5D, Y, 3.5D);
    fight(mob);

    punch(stairs);
    rig.bench.advance(5);

    assertThat(rival.damageTaken()).isCloseTo(expected(1, STAIRS, 1.5D) * 0.5D, Offset.offset(0.01D));
    assertThat(rival.velocity().length()).isZero();
    assertThat(mob.damageTaken()).isCloseTo(expected(1, STAIRS, 1.5D), Offset.offset(0.01D));
  }

  @Test
  void claimedLandRefusesTheBurst() {
    learn(1);
    BlockRef stairs = placed(2, 2, "stone_brick_stairs");
    FakeLiving mob = rig.zombie(2.5D, Y, 3.5D);
    fight(mob);
    Protector claim = new Protector() {
      @Override
      public String name() {
        return "claim";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.BLOCK_BREAK;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      punch(stairs);
      rig.bench.advance(5);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(stairs.isAir()).isFalse();
    assertThat(mob.damageTaken()).isZero();
  }

  @Test
  void theCooldownShortensWithTheLevelAndHoldsAfterABurst() {
    learn(1);
    assertThat(charge.cooldownMillis(1)).isEqualTo(6_000L);
    assertThat(charge.cooldownMillis(2)).isEqualTo(5_000L);
    assertThat(charge.cooldownMillis(3)).isEqualTo(4_000L);
    BlockRef first = placed(2, 2, "stone_brick_stairs");
    BlockRef second = placed(3, 2, "stone_brick_stairs");
    FakeLiving mob = rig.zombie(2.5D, Y, 3.5D);
    fight(mob);

    punch(first);
    punch(second);
    rig.bench.advance(5);

    assertThat(first.isAir()).isTrue();
    assertThat(second.isAir()).isFalse();
    assertThat(rig.bench.ready(charge)).isFalse();
  }

  @Test
  void aFightWithoutABlockInRangeLeavesTheStairsAlone() {
    learn(1);
    BlockRef stairs = placed(2, 2, "stone_brick_stairs");
    FakeLiving distant = rig.zombie(2.5D, Y, 12.5D);
    fight(distant);

    punch(stairs);
    rig.bench.advance(5);

    assertThat(stairs.isAir()).isFalse();
  }
}
