package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Excavation, second ability: Underway carries you through soft ground and closes it behind you. */
class UnderwayTest {
  private static final int Y = SignatureBench.Y;
  private static final int WALL = 90;
  private static final Id SAND = Id.minecraft("sand");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem shovel;
  private UnearthTest.Glows glows;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillExcavation.class));
    glows = new UnearthTest.Glows();
    AdaptPorts.install(ViewerDisplayPort.class, glows);
    shovel = FakeItem.tool("iron_shovel", 250);
    bench.player.inventory().setMainHand(shovel);
    bench.player.setSprinting(true);
    for (int x = -6; x <= 0; x++) {
      for (int z = -3; z <= 3; z++) {
        bench.world.set(x, Y - 1, z, "stone");
      }
    }
    for (int x = 1; x <= WALL; x++) {
      for (int z = -3; z <= 3; z++) {
        for (int y = Y - 3; y <= Y + 3; y++) {
          bench.world.set(x, y, z, "sand");
        }
      }
    }
    bench.player.moveTo(new Loc(bench.world, 0.5D, Y, 0.5D, -90F, 0F));
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ViewerDisplayPort.class);
    bench.close();
  }

  @Test
  void aDiveThroughSandRestoresEveryCellExactlyAndDropsNothing() {
    Underway underway = learn(1);
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "underway");

    PlayerSwapHandItemsEvent swap = press();
    bench.advance(20);
    assertThat(underway.diving(bench.player)).isTrue();
    assertThat(cell(5, Y).isAir()).isTrue();
    bench.advance(200);

    assertThat(swap.isCancelled()).isTrue();
    assertThat(underway.diving(bench.player)).isFalse();
    assertThat(bench.player.location().x()).isGreaterThan(25D);
    for (int x = 1; x <= 40; x++) {
      assertThat(cell(x, Y).type()).isEqualTo(SAND);
      assertThat(cell(x, Y + 1).type()).isEqualTo(SAND);
    }
    assertThat(bench.world.items()).isEmpty();
    assertThat(cues).isNotEmpty();
  }

  @Test
  void theShovelPaysOneDurabilityPerFourBlocksTravelled() {
    learn(1);

    press();
    bench.advance(220);

    assertThat(shovel.damage()).isEqualTo(8);
  }

  @Test
  void stoneEndsTheDive() {
    Underway underway = learn(1);
    bench.world.set(10, Y, 0, "stone");
    bench.world.set(10, Y + 1, 0, "stone");

    press();
    bench.advance(60);

    assertThat(underway.diving(bench.player)).isFalse();
    assertThat(cell(10, Y).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(cell(11, Y).type()).isEqualTo(SAND);
  }

  @Test
  void waterEndsTheDive() {
    Underway underway = learn(1);
    bench.world.set(10, Y, 0, "water");

    press();
    bench.advance(60);

    assertThat(underway.diving(bench.player)).isFalse();
    assertThat(cell(12, Y).type()).isEqualTo(SAND);
  }

  @Test
  void placedDirtIsNeverEntered() {
    Underway underway = learn(1);
    PlacedBlocks store = PlacedBlocks.install();
    PlayerSwapHandItemsEvent swap;
    try {
      for (int y = Y; y <= Y + 1; y++) {
        bench.world.set(1, y, 0, "dirt");
        XpProvenance.recordPlacement(cell(1, y), bench.player);
      }
      swap = press();
      bench.advance(5);
    } finally {
      store.uninstall();
    }

    assertThat(swap.isCancelled()).isFalse();
    assertThat(underway.diving(bench.player)).isFalse();
    assertThat(cell(1, Y).type()).isEqualTo(Id.minecraft("dirt"));
  }

  @Test
  void aClaimedCellEndsTheDiveWithoutOpeningIt() {
    Underway underway = learn(1);
    BlockRef claimed = cell(8, Y);
    Protector claim = new Protector() {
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
        return check != ProtectionCheck.BLOCK_BREAK || location.blockX() != claimed.x() || location.blockY() != claimed.y()
            || location.blockZ() != claimed.z();
      }
    };
    AdaptApi.protection().register(claim);
    try {
      press();
      bench.advance(60);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(underway.diving(bench.player)).isFalse();
    assertThat(claimed.type()).isEqualTo(SAND);
    assertThat(cell(9, Y).type()).isEqualTo(SAND);
  }

  @Test
  void aCellHoldingAZombieStaysOpenUntilItIsClear() {
    learn(1);
    press();
    bench.advance(12);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 1.5D, 0.5D);

    bench.advance(30);
    assertThat(cell(1, Y).isAir()).isTrue();
    assertThat(cell(2, Y).type()).isEqualTo(SAND);

    zombie.teleport(new Loc(bench.world, -4.5D, Y, 0.5D, 0F, 0F), TeleportCause.PLUGIN);
    bench.advance(2);
    assertThat(cell(1, Y).type()).isEqualTo(SAND);
  }

  @Test
  void sandRestingOnAnOpenCellDoesNotFall() {
    learn(1);
    press();
    bench.advance(12);
    BlockRef above = cell(3, Y + 2);

    EntityChangeBlockEvent fall = bench.adapt.post(new EntityChangeBlockEvent(bench.player, above, FakeBlockState.of("air")));

    assertThat(cell(3, Y + 1).isAir()).isTrue();
    assertThat(fall.isCancelled()).isTrue();
  }

  @Test
  void loggingOutMidDiveRestoresEveryCell() {
    learn(1);
    press();
    bench.advance(12);

    bench.adapt.post(new PlayerQuitEvent(bench.player));
    bench.advance(1);

    for (int x = 1; x <= 6; x++) {
      assertThat(cell(x, Y).type()).isEqualTo(SAND);
      assertThat(cell(x, Y + 1).type()).isEqualTo(SAND);
    }
  }

  @Test
  void mobsLoseTheDiverAndTheDiverTakesNoSuffocation() {
    learn(1);
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, -4.5D, 0.5D);
    zombie.setTarget(bench.player);

    press();
    bench.advance(4);
    EntityTargetEvent retarget = bench.adapt.post(new EntityTargetEvent(zombie, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
    EntityDamageEvent wall = bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.SUFFOCATION,
        Id.minecraft("in_wall"), 1D, FinalDamage.IDENTITY));

    assertThat(zombie.target()).isNull();
    assertThat(retarget.isCancelled()).isTrue();
    assertThat(wall.isCancelled()).isTrue();
  }

  @Test
  void aSecondPressEndsTheDive() {
    Underway underway = learn(1);
    press();
    bench.advance(12);

    PlayerSwapHandItemsEvent again = press();
    bench.advance(2);

    assertThat(again.isCancelled()).isTrue();
    assertThat(underway.diving(bench.player)).isFalse();
  }

  @Test
  void buriedContainersNearThePathAreOutlinedForTheDiver() {
    learn(1);
    bench.world.set(6, Y - 2, 0, "chest");
    bench.world.blockEntity(new BlockPos(6, Y - 2, 0));

    press();
    bench.advance(2);

    assertThat(glows.keys).contains("6," + (Y - 2) + ",0");
  }

  @Test
  void theCooldownRefusesAnotherDiveAndShortensWithLevel() {
    Underway underway = learn(1);
    press();
    bench.advance(220);

    bench.player.moveTo(new Loc(bench.world, 0.5D, Y, 0.5D, -90F, 0F));
    press();
    bench.advance(4);

    assertThat(underway.diving(bench.player)).isFalse();
    assertThat(bench.ready(underway)).isFalse();
    assertThat(underway.cooldownMillis(1)).isEqualTo(12_000L);
    assertThat(underway.cooldownMillis(3)).isEqualTo(8_000L);
  }

  @Test
  void theTopLevelTravelsFartherAndFaster() {
    Underway underway = learn(3);

    press();
    bench.advance(100);
    assertThat(bench.player.location().x()).isGreaterThan(30D);
    bench.advance(200);

    assertThat(underway.diving(bench.player)).isFalse();
    assertThat(bench.player.location().x()).isGreaterThan(55D);
  }

  private Underway learn(int level) {
    bench.ability("discovery", "excavation", AbilitySlot.SECOND, level);
    return bench.handler("discovery", "excavation", AbilitySlot.SECOND, Underway.class);
  }

  private PlayerSwapHandItemsEvent press() {
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().mainHand(),
        bench.player.inventory().offHand()));
  }

  private BlockRef cell(int x, int y) {
    return bench.world.blockAt(x, y, 0);
  }
}
