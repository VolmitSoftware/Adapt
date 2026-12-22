package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Excavation, first ability: Unearth digs out the connected natural soft ground around you. */
class UnearthTest {
  private static final int Y = SignatureBench.Y;
  private static final Id SAND = Id.minecraft("sand");
  private static final Id SANDSTONE = Id.minecraft("sandstone");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem shovel;
  private Glows glows;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillExcavation.class));
    glows = new Glows();
    AdaptPorts.install(ViewerDisplayPort.class, glows);
    shovel = FakeItem.tool("iron_shovel", 250);
    bench.player.inventory().setMainHand(shovel);
    bench.player.setSneaking(true);
    bench.player.moveTo(new Loc(bench.world, 0.5D, Y, 0.5D, 0F, 90F));
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ViewerDisplayPort.class);
    bench.close();
  }

  @Test
  void connectedSandWithinReachIsDugDownToTheSandstone() {
    learn(1);
    beach(10, 4);
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "unearth");

    PlayerSwapHandItemsEvent swap = press();
    bench.advance(20);

    assertThat(swap.isCancelled()).isTrue();
    assertThat(type(0, Y - 1, 0).isAir()).isTrue();
    assertThat(type(0, Y - 4, 0).isAir()).isTrue();
    assertThat(type(3, Y - 3, 2).isAir()).isTrue();
    assertThat(type(0, Y - 5, 0).type()).isEqualTo(SANDSTONE);
    assertThat(type(9, Y - 1, 0).type()).isEqualTo(SAND);
    assertThat(bench.count(SAND)).isPositive();
    assertThat(cues).hasSize(1);
  }

  @Test
  void suspiciousGravelStaysInPlaceAndGlowsForTheOwner() {
    learn(1);
    beach(10, 4);
    bench.world.set(2, Y - 2, 0, "suspicious_gravel");

    press();
    bench.advance(20);

    assertThat(type(2, Y - 2, 0).type()).isEqualTo(Id.minecraft("suspicious_gravel"));
    assertThat(glows.keys).contains("2," + (Y - 2) + ",0");
  }

  @Test
  void dirtPathsFarmlandAndPlacedDirtAreNeverTaken() {
    learn(1);
    beach(10, 4);
    bench.world.set(1, Y - 1, 0, "farmland");
    bench.world.set(-2, Y - 1, 0, "dirt_path");
    bench.world.set(0, Y - 1, 2, "dirt");
    PlacedBlocks store = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(type(0, Y - 1, 2), bench.player);
      press();
      bench.advance(20);
    } finally {
      store.uninstall();
    }

    assertThat(type(1, Y - 1, 0).type()).isEqualTo(Id.minecraft("farmland"));
    assertThat(type(-2, Y - 1, 0).type()).isEqualTo(Id.minecraft("dirt_path"));
    assertThat(type(0, Y - 1, 2).type()).isEqualTo(Id.minecraft("dirt"));
    assertThat(type(0, Y - 1, 0).isAir()).isTrue();
  }

  @Test
  void aBlockTheClaimRefusesIsLeftStanding() {
    learn(1);
    beach(10, 4);
    BlockRef claimed = type(2, Y - 1, 2);
    Protector claim = refusing(claimed);
    AdaptApi.protection().register(claim);
    try {
      press();
      bench.advance(20);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(claimed.type()).isEqualTo(SAND);
    assertThat(type(1, Y - 1, 1).isAir()).isTrue();
  }

  @Test
  void aFullInventoryDropsNothingByDefault() {
    learn(1);
    beach(10, 4);
    fillInventory();

    press();
    bench.advance(20);

    assertThat(type(0, Y - 4, 0).isAir()).isTrue();
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void aFullInventoryEndsTheClearWhenThePlayerChoseThat() {
    Unearth unearth = learn(1);
    beach(10, 4);
    fillInventory();
    bench.profile.getData().getPreferences().set(unearth.getId().toString(), Unearth.STOP_WHEN_FULL.id(),
        CommonPreferences.Toggle.ON.name());

    press();
    bench.advance(20);

    assertThat(unearth.digging(bench.player)).isFalse();
    assertThat(dug(10, 4)).isEqualTo(1);
  }

  @Test
  void theShovelPaysOneDurabilityPerFourBlocks() {
    learn(1);
    beach(10, 4);

    press();
    bench.advance(20);

    int dug = dug(10, 4);
    assertThat(dug).isGreaterThan(100);
    assertThat(shovel.damage()).isEqualTo(dug / 4);
  }

  @Test
  void theClearStopsBeforeTheShovelWouldBreak() {
    learn(1);
    beach(10, 4);
    shovel.setDamage(240);

    press();
    bench.advance(20);

    assertThat(shovel.damage()).isEqualTo(249);
    assertThat(dug(10, 4)).isLessThan(45);
  }

  @Test
  void eachLevelDigsUpToItsCapAndAHigherLevelDigsMore() {
    learn(1);
    beach(16, 12);

    press();
    bench.advance(40);
    int low = dug(16, 12);
    bench.close();

    start();
    learn(2);
    beach(16, 12);
    press();
    bench.advance(40);

    assertThat(low).isEqualTo(512);
    assertThat(dug(16, 12)).isGreaterThan(low);
  }

  @Test
  void theCooldownRefusesASecondClear() {
    Unearth unearth = learn(1);
    beach(10, 4);

    press();
    bench.advance(20);
    beach(10, 4);
    press();
    bench.advance(20);

    assertThat(bench.ready(unearth)).isFalse();
    assertThat(type(0, Y - 1, 0).type()).isEqualTo(SAND);
    assertThat(unearth.cooldownMillis(1)).isEqualTo(30_000L);
    assertThat(unearth.cooldownMillis(3)).isEqualTo(15_000L);
  }

  @Test
  void withoutSneakingTheSwapIsLeftAlone() {
    learn(1);
    beach(10, 4);
    bench.player.setSneaking(false);

    PlayerSwapHandItemsEvent swap = press();
    bench.advance(20);

    assertThat(swap.isCancelled()).isFalse();
    assertThat(type(0, Y - 1, 0).type()).isEqualTo(SAND);
  }

  @Test
  void betweenUsesSuspiciousBlocksWithinReachAreOutlined() {
    Unearth unearth = learn(1);
    bench.world.set(20, Y - 3, 0, "suspicious_sand");
    bench.world.blockEntity(new BlockPos(20, Y - 3, 0));
    bench.world.set(40, Y - 3, 0, "suspicious_sand");
    bench.world.blockEntity(new BlockPos(40, Y - 3, 0));

    unearth.outline(bench.player);

    assertThat(glows.keys).contains("20," + (Y - 3) + ",0").doesNotContain("40," + (Y - 3) + ",0");
  }

  private Unearth learn(int level) {
    bench.ability("discovery", "excavation", AbilitySlot.FIRST, level);
    return bench.handler("discovery", "excavation", AbilitySlot.FIRST, Unearth.class);
  }

  /** Sand {@code depth} deep from x and z of minus to plus {@code half}, on a sandstone floor. */
  private void beach(int half, int depth) {
    for (int x = -half; x <= half; x++) {
      for (int z = -half; z <= half; z++) {
        for (int y = Y - depth; y < Y; y++) {
          bench.world.set(x, y, z, "sand");
        }
        bench.world.set(x, Y - depth - 1, z, "sandstone");
      }
    }
  }

  private int dug(int half, int depth) {
    int air = 0;
    for (int x = -half; x <= half; x++) {
      for (int z = -half; z <= half; z++) {
        for (int y = Y - depth; y < Y; y++) {
          if (type(x, y, z).isAir()) {
            air++;
          }
        }
      }
    }
    return air;
  }

  private void fillInventory() {
    for (int slot = 0; slot < 36; slot++) {
      if (slot != bench.player.inventory().heldSlot()) {
        bench.player.inventory().setItem(slot, AdaptApi.platform().host().items().create(Id.minecraft("cobblestone"), 64));
      }
    }
  }

  private PlayerSwapHandItemsEvent press() {
    ItemRef main = bench.player.inventory().mainHand();
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, main, bench.player.inventory().offHand()));
  }

  private BlockRef type(int x, int y, int z) {
    return bench.world.blockAt(x, y, z);
  }

  private static Protector refusing(BlockRef claimed) {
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
        return check != ProtectionCheck.BLOCK_BREAK || location.blockX() != claimed.x() || location.blockY() != claimed.y()
            || location.blockZ() != claimed.z();
      }
    };
  }

  /** Records the outlines shown. */
  static final class Glows implements ViewerDisplayPort {
    final List<String> keys = new CopyOnWriteArrayList<>();

    @Override
    public boolean showBlock(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block,
                             Rgb glowColor, int durationTicks) {
      keys.add(key);
      return true;
    }

    @Override
    public boolean showLine(String channel, String key, PlayerRef viewer, Loc start, Loc end, BlockStateRef block,
                            Rgb glowColor, double thickness, int durationTicks) {
      return true;
    }

    @Override
    public boolean showCuboid(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size,
                              BlockStateRef block, Rgb glowColor, int durationTicks) {
      return true;
    }

    @Override
    public boolean showPersistentBlock(String channel, String key, PlayerRef viewer, Loc location,
                                       BlockStateRef block, Rgb glowColor) {
      return true;
    }

    @Override
    public boolean isShowing(String channel, String key, UUID viewerId, Loc location) {
      return false;
    }

    @Override
    public void clearViewer(String channel, UUID viewerId) {
    }

    @Override
    public void clearViewerKey(String channel, String key, UUID viewerId) {
    }

    @Override
    public void clearChannel(String channel) {
    }
  }
}
