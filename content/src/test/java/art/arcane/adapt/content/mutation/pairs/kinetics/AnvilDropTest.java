package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeDisplay;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Kinetics leading Crafting, second ability: Anvil Drop. */
class AnvilDropTest {
  private static final Id ANVIL = Id.minecraft("anvil");
  private static final Id CHIPPED = Id.minecraft("chipped_anvil");
  private static final Id DAMAGED = Id.minecraft("damaged_anvil");
  private static final double Y = SignatureBench.Y;

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "crafting", SkillCrafting.class);
    k.holdMace();
    k.bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aDropCrushesTheTargetForTwoPerBlockFallen() {
    k.learn(AbilitySlot.SECOND, 1, AnvilDrop.class);
    carry(ANVIL);
    FakeLiving witch = target(20.5D);

    use();
    k.bench.advance(40);

    assertThat(witch.damageTaken()).isEqualTo(16D);
    assertThat(witch.lastDamageSource().uuid()).isEqualTo(k.bench.player.uuid());
  }

  @Test
  void theFallingAnvilShowsToClientsWithTheirOwnEffects() {
    k.learn(AbilitySlot.SECOND, 1, AnvilDrop.class);
    carry(ANVIL);
    target(20.5D);

    k.bench.world.spawnDisplays();

    try (MockedStatic<DisplayRig> rigs = mockStatic(DisplayRig.class, CALLS_REAL_METHODS)) {
      rigs.when(() -> DisplayRig.drawsCues(any(PlayerRef.class))).thenReturn(true);
      use();
      FakeDisplay anvil = k.bench.world.displays().getFirst();
      assertThat(anvil.transform().translation().y()).isEqualTo(8D);
      k.bench.advance(1);
      assertThat(anvil.transform().translation().y()).isZero();
    }

    assertThat(k.bench.world.blockDisplays())
        .anyMatch((FakeWorld.DisplayRequest request) -> request.block().type().equals(ANVIL));
  }

  @Test
  void aHigherLevelDropsFromHigherForMoreDamage() {
    k.learn(AbilitySlot.SECOND, 3, AnvilDrop.class);
    carry(ANVIL);
    FakeLiving witch = target(38.5D);

    use();
    k.bench.advance(40);

    assertThat(witch.damageTaken()).isEqualTo(24D);
  }

  @Test
  void theAnvilIsWornBeforeItFallsAndComesBackOneStageWorse() {
    k.learn(AbilitySlot.SECOND, 1, AnvilDrop.class);
    carry(ANVIL);
    target(20.5D);

    use();

    assertThat(k.bench.count(ANVIL)).isZero();
    assertThat(k.bench.count(CHIPPED)).isEqualTo(1);
  }

  @Test
  void aChippedAnvilBecomesDamaged() {
    k.learn(AbilitySlot.SECOND, 1, AnvilDrop.class);
    carry(CHIPPED);
    target(20.5D);

    use();

    assertThat(k.bench.count(CHIPPED)).isZero();
    assertThat(k.bench.count(DAMAGED)).isEqualTo(1);
  }

  @Test
  void aDamagedAnvilIsGoneAfterItsDrop() {
    k.learn(AbilitySlot.SECOND, 1, AnvilDrop.class);
    carry(DAMAGED);
    target(20.5D);

    use();

    assertThat(k.bench.count(ANVIL) + k.bench.count(CHIPPED) + k.bench.count(DAMAGED)).isZero();
  }

  @Test
  void theMostWornAnvilIsSpentFirst() {
    k.learn(AbilitySlot.SECOND, 1, AnvilDrop.class);
    carry(ANVIL);
    carry(DAMAGED);
    target(20.5D);

    use();

    assertThat(k.bench.count(ANVIL)).isEqualTo(1);
    assertThat(k.bench.count(DAMAGED)).isZero();
  }

  @Test
  void theAnvilNeverBecomesABlockOrAnItem() {
    k.learn(AbilitySlot.SECOND, 1, AnvilDrop.class);
    carry(ANVIL);
    target(20.5D);

    use();
    k.bench.advance(40);

    assertThat(k.bench.world.blockAt(0, (int) Y, 20).type()).isNotEqualTo(ANVIL);
    assertThat(k.bench.world.blockAt(0, (int) Y + 8, 20).type()).isNotEqualTo(ANVIL);
    assertThat(k.bench.world.items()).isEmpty();
  }

  @Test
  void creaturesBesideTheLandingTakeHalfAndFarOnesNothing() {
    k.learn(AbilitySlot.SECOND, 1, AnvilDrop.class);
    carry(ANVIL);
    FakeLiving witch = target(20.5D);
    FakeLiving beside = k.zombie(2.5D, 20.5D);
    FakeLiving far = k.zombie(6.5D, 20.5D);

    use();
    k.bench.advance(40);

    assertThat(witch.damageTaken()).isEqualTo(16D);
    assertThat(beside.damageTaken()).isEqualTo(8D);
    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void aRoofCutsTheFallAndTheDamage() {
    k.learn(AbilitySlot.SECOND, 1, AnvilDrop.class);
    carry(ANVIL);
    FakeLiving witch = target(20.5D);
    k.bench.world.set(new BlockPos(0, (int) Y + 5, 20), FakeBlockState.of("stone"));

    use();
    k.bench.advance(40);

    assertThat(witch.damageTaken()).isCloseTo(8D, within(0.5D));
  }

  @Test
  void aSecondDropWaitsOutTheCooldown() {
    k.learn(AbilitySlot.SECOND, 1, AnvilDrop.class);
    carry(ANVIL);
    carry(ANVIL);
    FakeLiving witch = target(20.5D);

    use();
    use();
    k.bench.advance(40);

    assertThat(witch.damageTaken()).isEqualTo(16D);
    assertThat(k.bench.count(CHIPPED)).isEqualTo(1);
  }

  @Test
  void aTargetBeyondTheRangeDropsNothing() {
    k.learn(AbilitySlot.SECOND, 1, AnvilDrop.class);
    carry(ANVIL);
    FakeLiving witch = target(30.5D);

    use();
    k.bench.advance(40);

    assertThat(witch.damageTaken()).isZero();
    assertThat(k.bench.count(ANVIL)).isEqualTo(1);
  }

  @Test
  void aRegionThePlayerCannotBuildInRefusesTheDrop() {
    k.learn(AbilitySlot.SECOND, 1, AnvilDrop.class);
    carry(ANVIL);
    FakeLiving witch = target(20.5D);
    Protector claim = new Claim(ProtectionCheck.BLOCK_PLACE);
    AdaptApi.protection().register(claim);
    try {
      use();
      k.bench.advance(40);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(witch.damageTaken()).isZero();
    assertThat(k.bench.count(ANVIL)).isEqualTo(1);
  }

  @Test
  void withoutAnAnvilOrWithoutSneakingNothingFalls() {
    k.learn(AbilitySlot.SECOND, 1, AnvilDrop.class);
    FakeLiving witch = target(20.5D);

    use();
    k.bench.advance(40);
    carry(ANVIL);
    k.bench.player.setSneaking(false);
    use();
    k.bench.advance(40);

    assertThat(witch.damageTaken()).isZero();
    assertThat(k.bench.count(ANVIL)).isEqualTo(1);
  }

  private void carry(Id type) {
    k.bench.player.inventory().addItem(FakeItem.of(type.path()));
  }

  private FakeLiving target(double z) {
    return k.zombie(0.5D, z);
  }

  private void use() {
    ItemRef mace = k.bench.player.inventory().mainHand();
    k.bench.adapt.post(new PlayerInteractEvent(k.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, mace, null,
        null, null, UseResult.DENY, UseResult.DEFAULT));
    k.bench.advance(1);
  }

  /** A claim that refuses one kind of action. */
  private record Claim(ProtectionCheck refused) implements Protector {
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
      return check != refused;
    }
  }
}
