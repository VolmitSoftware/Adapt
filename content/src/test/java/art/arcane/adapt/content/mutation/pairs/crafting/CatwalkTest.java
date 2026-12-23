package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Agility, second ability: Catwalk unrolls a walkway after an Air Dash over a drop. */
class CatwalkTest {
  private static final DataKey<Integer> RESERVE = DataKey.adapt("masterwork_reserve", DataCodecs.INT);
  private static final DataKey<int[]> JOURNAL = DataKey.adapt("crafting-catwalk", DataCodecs.INT_ARRAY);
  private static final Id PLANKS = Id.minecraft("oak_planks");
  private static final int Y = SignatureBench.Y;
  private static final double STRIDE = 0.3D;
  private static final double DASH_STRIDE = 1.4D;

  @TempDir
  Path data;

  private CraftingBench craft;
  private double z;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillAgility.class, "agility");
    for (int x = -2; x <= 2; x++) {
      for (int dz = 0; dz <= 2; dz++) {
        craft.bench.world.set(x, Y - 1, dz, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void anAirDashOverADropLaysAWalkwayAheadWhileYouSprint() {
    learn(1);
    floor(Y - 5);
    wearOwnBoots(0);

    dashOff(0F);
    walk(20, 0F, true);

    assertThat(block(Y, -1).type()).isEqualTo(PLANKS);
    assertThat(laid()).isGreaterThanOrEqualTo(6);
    assertThat(craft.bench.world.items()).isEmpty();
  }

  @Test
  void theWalkwayStaysUnderAndAheadOfADashingPlayer() {
    learn(3);
    floor(Y - 30);
    wearOwnBoots(0);

    takeOff(0F);
    dash();

    for (int tick = 0; tick < 6; tick++) {
      stride(DASH_STRIDE, 0F, false);
      craft.bench.advance(1);
      int under = (int) Math.floor(z);
      assertThat(block(Y, under).type()).as("under the feet in tick %d", tick).isEqualTo(PLANKS);
      assertThat(block(Y, under - 1).type()).as("one ahead in tick %d", tick).isEqualTo(PLANKS);
      assertThat(block(Y, under - 2).type()).as("two ahead in tick %d", tick).isEqualTo(PLANKS);
    }
  }

  @Test
  void aDashWhileLookingUpStartsToClimbAheadOfThePlayersOwnBody() {
    learn(3);
    floor(Y - 30);
    wearOwnBoots(0);
    craft.bench.world.add(craft.bench.player);

    takeOff(-30F);
    dash();
    stride(DASH_STRIDE, -30F, false);
    craft.bench.advance(1);
    walk(10, -30F, false);

    assertThat(block(Y, -3).type()).isEqualTo(PLANKS);
    assertThat(block(Y, -4).type()).isEqualTo(PLANKS);
    assertThat(block(Y + 1, -5).type()).isEqualTo(PLANKS);
    assertThat(block(Y + 2, -7).type()).isEqualTo(PLANKS);
  }

  @Test
  void aSprintJumpOffTheLedgeWithoutADashLaysNothing() {
    learn(3);
    floor(Y - 5);
    wearOwnBoots(0);

    takeOff(0F);
    walk(10, 0F, false);

    assertThat(laid()).isZero();
  }

  @Test
  void anAirDashOverFlatGroundLaysNothing() {
    learn(3);
    floor(Y - 1);
    wearOwnBoots(0);

    dashOff(0F);
    walk(10, 0F, false);

    assertThat(laid()).isZero();
  }

  @Test
  void aShallowDropLaysNothing() {
    learn(3);
    floor(Y - 4);
    wearOwnBoots(0);

    dashOff(0F);
    walk(10, 0F, false);

    assertThat(laid()).isZero();
  }

  @Test
  void bootsSomeoneElseMadeLayNothing() {
    learn(3);
    floor(Y - 5);
    craft.bench.player.inventory().setArmor(EquipmentSlot.FEET, FakeItem.tool("iron_boots", 195));

    dashOff(0F);
    walk(10, 0F, true);

    assertThat(laid()).isZero();
  }

  @Test
  void eachBlockWearsTheBootsByOne() {
    learn(1);
    floor(Y - 5);
    ItemRef boots = wearOwnBoots(0);

    dashOff(0F);
    walk(12, 0F, true);

    assertThat(worn().damage()).isEqualTo(laid());
    assertThat(boots.type()).isEqualTo(Id.minecraft("iron_boots"));
  }

  @Test
  void theWearComesOffTheMasterworkBonusFirst() {
    learn(1);
    floor(Y - 5);
    wearOwnBoots(40);

    dashOff(0F);
    walk(12, 0F, true);

    assertThat(worn().damage()).isZero();
    assertThat(worn().data().get(RESERVE)).isEqualTo(40 - laid());
  }

  @Test
  void theLengthCapRisesWithLevel() {
    learn(1);
    floor(Y - 30);
    wearOwnBoots(0);

    dashOff(0F);
    walk(80, 0F, true);
    assertThat(laid()).isEqualTo(12);
  }

  @Test
  void theTopLevelReachesTwentyEightBlocks() {
    learn(3);
    floor(Y - 30);
    wearOwnBoots(0);

    dashOff(0F);
    walk(100, 0F, true);

    assertThat(laid()).isEqualTo(28);
  }

  @Test
  void lookingUpClimbsOneBlockPerTwoForward() {
    learn(3);
    floor(Y - 30);
    wearOwnBoots(0);

    dashOff(-30F);
    walk(30, -30F, false);

    assertThat(block(Y, -1).type()).isEqualTo(PLANKS);
    assertThat(block(Y + 1, -3).type()).isEqualTo(PLANKS);
    assertThat(block(Y + 2, -5).type()).isEqualTo(PLANKS);
    assertThat(block(Y + 3, -7).type()).isEqualTo(PLANKS);
  }

  @Test
  void aLookPastThirtyDegreesIsClamped() {
    learn(3);
    floor(Y - 30);
    wearOwnBoots(0);

    dashOff(-80F);
    walk(30, -80F, false);

    assertThat(block(Y + 1, -3).type()).isEqualTo(PLANKS);
    assertThat(block(Y + 2, -5).type()).isEqualTo(PLANKS);
    assertThat(block(Y + 2, -4).isAir()).isTrue();
  }

  @Test
  void aProtectedSpotEndsTheWalkway() {
    learn(3);
    floor(Y - 30);
    wearOwnBoots(0);
    BlockRef claimed = block(Y, -4);
    Protector claim = refusing(claimed);
    AdaptApi.protection().register(claim);
    try {
      dashOff(0F);
      walk(40, 0F, true);

      assertThat(block(Y, -3).type()).isEqualTo(PLANKS);
      assertThat(claimed.isAir()).isTrue();
      assertThat(block(Y, -5).isAir()).isTrue();
    } finally {
      AdaptApi.protection().unregister(claim);
    }
  }

  @Test
  void theCooldownRunsFromTheWalkwaysEnd() {
    learn(1);
    floor(Y - 30);
    wearOwnBoots(0);

    dashOff(0F);
    walk(6, 0F, true);
    assertThat(laid()).isGreaterThan(0);
    craft.bench.player.setSprinting(false);
    craft.bench.advance(160);
    assertThat(laid()).isZero();

    dashOff(0F);
    walk(6, 0F, true);

    assertThat(laid()).isZero();
  }

  @Test
  void walkwayBlocksCrumbleAfterYouLeaveThemAndDropNothing() {
    learn(1);
    floor(Y - 30);
    wearOwnBoots(0);

    dashOff(0F);
    walk(6, 0F, true);
    craft.bench.player.setSprinting(false);
    craft.bench.player.moveTo(new Loc(craft.bench.world, 0.5D, Y, 1.5D, 180F, 0F));
    craft.bench.advance(160);

    assertThat(laid()).isZero();
    assertThat(craft.bench.world.items()).isEmpty();
  }

  @Test
  void takingOffAWalkwayBlockDoesNotRefillAirCharges() {
    learn(1);
    floor(Y - 30);
    wearOwnBoots(0);
    Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);

    dashOff(0F);
    int afterDash = sky.charges.getOrDefault(craft.bench.player.uuid(), 0);
    walk(4, 0F, true);
    hop();

    assertThat(sky.charges.getOrDefault(craft.bench.player.uuid(), 0)).isEqualTo(afterDash);
  }

  @Test
  void walkwayBlocksAreJournaledSoACrashRemovesThem() {
    learn(1);
    floor(Y - 30);
    wearOwnBoots(0);

    dashOff(0F);
    walk(4, 0F, true);

    int[] journal = craft.bench.world.chunkData(0, -1).get(JOURNAL);
    assertThat(journal).isNotNull();
    assertThat(journal.length).isGreaterThan(0);
    assertThat(Catwalk.walkway(new SkillPair(Id.adapt("crafting"), Id.adapt("agility")), block(Y, -1))).isTrue();
  }

  @Test
  void theStatsAreTheLengthAndTheCooldown() {
    Catwalk catwalk = learn(1);
    StatLines stats = new StatLines();

    catwalk.addSignatureStats(1, stats);

    assertThat(stats.lines()).hasSize(2);
    assertThat(catwalk.cooldownMillis(1)).isZero();
  }

  private Catwalk learn(int level) {
    Catwalk catwalk = craft.ability(AbilitySlot.SECOND, level, Catwalk.class);
    craft.learn("agility", "agility/air_dash", 3, AgilityAirDash.class);
    return catwalk;
  }

  private ItemRef wearOwnBoots(int reserve) {
    ItemRef boots = FakeItem.tool("iron_boots", 195);
    Forging.stamp(boots, craft.bench.player);
    if (reserve > 0) {
      boots.data().set(RESERVE, reserve);
    }
    craft.bench.player.inventory().setArmor(EquipmentSlot.FEET, boots);
    return boots;
  }

  private ItemRef worn() {
    return craft.bench.player.inventory().armor(EquipmentSlot.FEET);
  }

  /** A sprint jump off the ledge's edge: on the stone, then a block up and over the drop. */
  private void takeOff(float pitch) {
    z = 0.5D;
    craft.bench.player.setSprinting(true);
    craft.bench.player.setOnGround(true);
    move(new Loc(craft.bench.world, 0.5D, Y, z, 180F, pitch));
    craft.bench.player.setOnGround(false);
    z = -0.5D;
    move(new Loc(craft.bench.world, 0.5D, Y + 1D, z, 180F, pitch));
  }

  /** A sprint jump off the ledge and an Air Dash over the drop. */
  private void dashOff(float pitch) {
    takeOff(pitch);
    dash();
    craft.bench.advance(1);
  }

  private void dash() {
    craft.bench.adapt.post(new PlayerInteractEvent(craft.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  /** Sprints toward the drop for {@code ticks}, standing on the walkway or running through the air above it. */
  private void walk(int ticks, float pitch, boolean grounded) {
    for (int tick = 0; tick < ticks; tick++) {
      stride(STRIDE, pitch, grounded);
      craft.bench.advance(1);
    }
  }

  private void stride(double blocks, float pitch, boolean grounded) {
    Loc from = craft.bench.player.location();
    z -= blocks;
    craft.bench.player.setOnGround(grounded);
    move(new Loc(craft.bench.world, 0.5D, from.y(), z, 180F, pitch));
  }

  /** Steps off the walkway into the air, as a jump does. */
  private void hop() {
    Loc from = craft.bench.player.location();
    craft.bench.player.setOnGround(false);
    move(from.add(0D, 0.4D, -STRIDE));
    craft.bench.advance(1);
  }

  private void move(Loc to) {
    Loc from = craft.bench.player.location();
    craft.bench.player.moveTo(to);
    craft.bench.adapt.post(new PlayerMoveEvent(craft.bench.player, from, to));
  }

  private BlockRef block(int y, int blockZ) {
    return craft.bench.world.blockAt(0, y, blockZ);
  }

  private int laid() {
    int count = 0;
    for (int bz = -40; bz <= -1; bz++) {
      for (int y = Y - 2; y <= Y + 20; y++) {
        if (PLANKS.equals(block(y, bz).type())) {
          count++;
        }
      }
    }
    return count;
  }

  private void floor(int y) {
    for (int bz = -45; bz <= -1; bz++) {
      for (int x = -2; x <= 2; x++) {
        craft.bench.world.set(x, y, bz, "stone");
      }
    }
  }

  private static Protector refusing(BlockRef at) {
    return new Protector() {
      @Override
      public String name() {
        return "claims";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.BLOCK_PLACE || location.blockX() != at.x() || location.blockY() != at.y()
            || location.blockZ() != at.z();
      }
    };
  }
}
