package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Excavation, second ability: Earth Mover at your field hangs clods over its pinned mobs. */
class OverburdenTest {
  private static final int Y = SignatureBench.Y;
  private static final double CX = 0.5D;
  private static final double CZ = -5.5D;
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillExcavation.class));
    bench.player.teleport(new Loc(bench.world, 0.5D, Y, 0.5D, 0F, 0F), TeleportCause.PLUGIN);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("chronos", "excavation", AbilitySlot.SECOND, level);
    bench.handler("chronos", "excavation", AbilitySlot.SECOND, Overburden.class);
    Adaptation<?> mover = bench.registry.getAdaptation(ExcavationEarthMover.ID);
    bench.profile.getData().getSkillLine("excavation").setAdaptation(mover, 1);
    ErosionTest.configure(mover, "cooldownMillisBase", 0D);
    ErosionTest.configure(mover, "cooldownMillisFactor", 0D);
    ErosionTest.configure(mover, "hungerCost", 0);
  }

  private void field() {
    StasisBench.cast(bench, CX, Y, CZ);
  }

  private FakeLiving mob(double dx, double dz, String ground) {
    int x = (int) Math.floor(CX + dx);
    int z = (int) Math.floor(CZ + dz);
    bench.world.set(x, Y - 1, z, ground);
    return MutationKit.zombie(bench.world, CX + dx, Y, CZ + dz);
  }

  private List<FakeLiving> crowd(int count) {
    List<FakeLiving> mobs = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      mobs.add(mob((i % 4) - 1.5D, (i / 4) - 1D, "grass_block"));
    }
    return mobs;
  }

  private void earthMover() {
    bench.player.holding(FakeItem.tool("iron_shovel", 250));
    boolean sneaking = bench.player.isSneaking();
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.player.setSneaking(sneaking);
    bench.advance(1);
  }

  private int clods() {
    int clods = 0;
    for (FakeWorld.DisplayRequest request : bench.world.blockDisplays()) {
      if (Math.abs(request.location().y() - (Y + 3D)) < 1.0E-6D) {
        clods++;
      }
    }
    return clods;
  }

  private void endField() {
    bench.advance(StasisBench.FIELD_TICKS + 10);
  }

  @Test
  void castNearFieldLiftsOneClodPerPinnedMob() {
    learn(1);
    field();
    crowd(3);

    earthMover();

    assertThat(clods()).isEqualTo(3);
  }

  @Test
  void clodCapHoldsByLevel() {
    learn(1);
    field();
    crowd(8);
    earthMover();
    assertThat(clods()).isEqualTo(6);
  }

  @Test
  void theTopLevelLiftsMoreClods() {
    learn(3);
    field();
    crowd(8);
    earthMover();
    assertThat(clods()).isEqualTo(8);
  }

  @Test
  void aCastFarFromTheFieldLiftsNothing() {
    learn(1);
    field();
    crowd(2);
    bench.player.teleport(new Loc(bench.world, 0.5D, Y, 30.5D, 0F, 0F), TeleportCause.PLUGIN);

    earthMover();

    assertThat(clods()).isZero();
  }

  @Test
  void mobsOnStoneOrPlacedBlocksGetNoClod() {
    learn(1);
    field();
    mob(-1.5D, 0D, "grass_block");
    mob(1.5D, 0D, "stone");
    PlacedBlocks marks = PlacedBlocks.install();
    try {
      mob(0D, 1.5D, "dirt");
      XpProvenance.recordPlacement(bench.world.blockAt((int) Math.floor(CX), Y - 1, (int) Math.floor(CZ + 1.5D)),
          bench.player);
      earthMover();
    } finally {
      marks.uninstall();
    }

    assertThat(clods()).isEqualTo(1);
  }

  @Test
  void clodsDropWhenTheFieldEnds() {
    learn(1);
    field();
    FakeLiving zombie = mob(-1.5D, 0D, "grass_block");
    earthMover();
    double before = zombie.damageTaken();
    bench.advance(StasisBench.FIELD_TICKS / 2);
    assertThat(zombie.damageTaken()).as("held while the field stands").isEqualTo(before);

    endField();

    double expected = ExcavationEarthMover.scaledDamage(bench.player, 5D);
    assertThat(zombie.damageTaken() - before).isGreaterThanOrEqualTo(expected - 1.0E-6D);
    assertThat(zombie.effect(SLOWNESS)).isNotNull();
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(2);
  }

  @Test
  void onlyOneCastPerField() {
    learn(1);
    field();
    FakeLiving zombie = mob(-1.5D, 0D, "grass_block");
    earthMover();
    earthMover();
    assertThat(clods()).isEqualTo(1);
    double before = zombie.damageTaken();

    endField();

    double expected = ExcavationEarthMover.scaledDamage(bench.player, 5D);
    assertThat(zombie.damageTaken() - before).isLessThan(expected * 2D);
  }

  @Test
  void noBlockIsChanged() {
    learn(1);
    field();
    crowd(4);
    earthMover();
    endField();

    for (int i = 0; i < 4; i++) {
      int x = (int) Math.floor(CX + (i % 4) - 1.5D);
      int z = (int) Math.floor(CZ - 1D);
      assertThat(bench.world.blockAt(x, Y - 1, z).type().path()).isEqualTo("grass_block");
    }
  }

  @Test
  void claimedGroundGivesNoClod() {
    learn(1);
    field();
    mob(-1.5D, 0D, "grass_block");
    mob(1.5D, 0D, "grass_block");
    BlockRef claimed = bench.world.blockAt((int) Math.floor(CX + 1.5D), Y - 1, (int) Math.floor(CZ));
    Protector claim = refusing(claimed);
    AdaptApi.protection().register(claim);
    try {
      earthMover();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(clods()).isEqualTo(1);
  }

  @Test
  void playersGetOneVisibleHalfDamageClod() {
    learn(1);
    field();
    FakePlayer other = rival();
    earthMover();
    assertThat(clods()).isEqualTo(1);

    bench.advance(31);

    double expected = ExcavationEarthMover.scaledDamage(bench.player, 5D) * 0.5D;
    assertThat(other.damageTaken()).isCloseTo(expected, within(expected * 0.5D));
    assertThat(other.effect(SLOWNESS)).isNull();
  }

  @Test
  void shieldBlocksThePlayerClod() {
    learn(1);
    field();
    FakePlayer other = rival();
    other.setBlocking(true);
    earthMover();

    bench.advance(31);

    assertThat(other.damageTaken()).isZero();
  }

  @Test
  void bossesTakeHalf() {
    learn(1);
    field();
    FakeLiving zombie = mob(-1.5D, 0D, "grass_block");
    FakeLiving boss = mob(1.5D, 0D, "grass_block");
    boss.trait(EntityTrait.BOSS);
    earthMover();
    double zombieBefore = zombie.damageTaken();
    double bossBefore = boss.damageTaken();

    endField();

    assertThat(boss.damageTaken() - bossBefore).isCloseTo((zombie.damageTaken() - zombieBefore) * 0.5D, within(1.0E-6D));
  }

  @Test
  void displaysAreRemovedOnShutdown() {
    learn(1);
    field();
    FakeLiving zombie = mob(-1.5D, 0D, "grass_block");
    earthMover();
    double before = zombie.damageTaken();

    bench.restart();
    endField();

    assertThat(zombie.damageTaken()).as("a clod left by a stopped server never falls").isEqualTo(before);
  }

  private FakePlayer rival() {
    int x = (int) Math.floor(CX + 1.5D);
    int z = (int) Math.floor(CZ);
    bench.world.set(x, Y - 1, z, "sand");
    return bench.platform.player("Rival", CX + 1.5D, Y, CZ);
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
        return check != ProtectionCheck.BLOCK_BREAK || location.blockX() != at.x() || location.blockY() != at.y()
            || location.blockZ() != at.z();
      }
    };
  }
}
