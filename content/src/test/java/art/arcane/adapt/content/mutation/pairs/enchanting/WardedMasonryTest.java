package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockBurnEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockIgniteEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Architect, first ability: Warded Masonry wards what the Architect build tools place. */
class WardedMasonryTest {
  private static final DataKey<String> WARD = DataKey.adapt("enchanting-ward", DataCodecs.STRING);

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aCreeperBlastLeavesWardedBlocksAndTakesPlainOnes() {
    WardedMasonry ward = learn(1);
    bench.player.setLevel(5);
    List<BlockRef> built = build(2, 3);
    BlockRef plain = bricks(8);

    EntityExplodeEvent boom = explode("creeper", built.get(0), built.get(1), plain);

    assertThat(boom.blocks()).containsExactly(plain);
    assertThat(ward).isNotNull();
  }

  @Test
  void aGhastFireballAndAWitherSkullAreMobBlastsToo() {
    learn(1);
    bench.player.setLevel(5);
    BlockRef warded = build(2).get(0);

    assertThat(explode("fireball", warded).blocks()).isEmpty();
    assertThat(explode("wither_skull", warded).blocks()).isEmpty();
  }

  @Test
  void playerLitTntBreaksWardedBlocksByDefault() {
    learn(1);
    bench.player.setLevel(5);
    BlockRef warded = build(2).get(0);

    assertThat(explode("tnt", warded).blocks()).containsExactly(warded);
    assertThat(explode("end_crystal", warded).blocks()).containsExactly(warded);
    BlockExplodeEvent bed = bench.adapt.post(new BlockExplodeEvent(warded, FakeBlockState.of("red_bed"), new ArrayList<>(List.of(warded)), 1F));
    assertThat(bed.blocks()).containsExactly(warded);
  }

  @Test
  void aFireballAPlayerShotIsAPlayerBlast() {
    learn(1);
    bench.player.setLevel(5);
    BlockRef warded = build(2).get(0);
    FakeProjectile fireball = new FakeProjectile(Id.minecraft("fireball"), new Loc(bench.world, 3D, SignatureBench.Y, 3D));
    fireball.setShooter(bench.player);

    EntityExplodeEvent boom = bench.adapt.post(new EntityExplodeEvent(fireball, warded.location(), new ArrayList<>(List.of(warded)), 1F));

    assertThat(boom.blocks()).containsExactly(warded);
  }

  @Test
  void theToggleKeepsWardsAgainstPlayerExplosives() {
    WardedMasonry ward = learn(1);
    ward.getConfig().wardsResistPlayerExplosives = true;
    bench.player.setLevel(5);
    BlockRef warded = build(2).get(0);

    assertThat(explode("tnt", warded).blocks()).isEmpty();
    BlockExplodeEvent bed = bench.adapt.post(new BlockExplodeEvent(warded, FakeBlockState.of("red_bed"), new ArrayList<>(List.of(warded)), 1F));
    assertThat(bed.blocks()).isEmpty();
  }

  @Test
  void fireAndEndermenCannotTakeWardedBlocks() {
    learn(1);
    bench.player.setLevel(5);
    BlockRef warded = build(2).get(0);
    BlockRef plain = bricks(8);
    TestMob enderman = TestMob.spawn(bench.platform, "enderman", 3D, 3D);

    BlockBurnEvent burn = bench.adapt.post(new BlockBurnEvent(warded, null));
    BlockBurnEvent plainBurn = bench.adapt.post(new BlockBurnEvent(plain, null));
    EntityChangeBlockEvent lift = bench.adapt.post(new EntityChangeBlockEvent(enderman, warded, FakeBlockState.of("air")));
    EntityChangeBlockEvent plainLift = bench.adapt.post(new EntityChangeBlockEvent(enderman, plain, FakeBlockState.of("air")));
    BlockIgniteEvent spread = bench.adapt.post(new BlockIgniteEvent(bench.world.blockAt(2, SignatureBench.Y + 1, 0),
        BlockIgniteEvent.Cause.SPREAD, null, null));
    BlockIgniteEvent lit = bench.adapt.post(new BlockIgniteEvent(bench.world.blockAt(2, SignatureBench.Y + 1, 0),
        BlockIgniteEvent.Cause.FLINT, bench.player, null));

    assertThat(burn.isCancelled()).isTrue();
    assertThat(plainBurn.isCancelled()).isFalse();
    assertThat(lift.isCancelled()).isTrue();
    assertThat(plainLift.isCancelled()).isFalse();
    assertThat(spread.isCancelled()).isTrue();
    assertThat(lit.isCancelled()).isFalse();
  }

  @Test
  void otherPlayersMineWardedBlocksAtNormalSpeed() {
    learn(1);
    bench.player.setLevel(5);
    BlockRef warded = build(2).get(0);
    FakePlayer raider = bench.platform.player("Raider", 5D, SignatureBench.Y, 5D);
    bench.adapt.join(raider);

    BlockDamageEvent swing = bench.adapt.post(new BlockDamageEvent(raider, warded, FakeItem.of("stone_pickaxe"), true));

    assertThat(swing.instaBreak()).isTrue();
    assertThat(raider.hasEffect(Id.minecraft("mining_fatigue"))).isFalse();
  }

  @Test
  void theCapLapsesTheOldestWardFirst() {
    WardedMasonry ward = learn(1);
    ward.getConfig().capByLevel = new int[]{2, 2, 2};
    bench.player.setLevel(5);

    List<BlockRef> built = build(2, 3, 4);

    assertThat(warded(built.get(0))).isFalse();
    assertThat(warded(built.get(1))).isTrue();
    assertThat(warded(built.get(2))).isTrue();
  }

  @Test
  void aWardCostsALevelPerBlockCountAndLevellessBuildsStayPlain() {
    WardedMasonry ward = learn(1);
    ward.getConfig().blocksPerLevelByLevel = new int[]{2, 2, 2};
    bench.player.setLevel(2);

    List<BlockRef> built = build(2, 3, 4, 5, 6);

    assertThat(bench.player.level()).isZero();
    assertThat(built.stream().filter(WardedMasonryTest::warded).count()).isEqualTo(4L);
    assertThat(warded(built.get(4))).isFalse();
  }

  @Test
  void aHigherLevelWardsMoreBlocksPerLevelSpent() {
    learn(3);
    bench.player.setLevel(5);

    build(range(2, 202));

    assertThat(bench.player.level()).isEqualTo(3);
  }

  @Test
  void theFirstLevelPaysMoreLevelsForTheSameBuild() {
    learn(1);
    bench.player.setLevel(5);

    build(range(2, 202));

    assertThat(bench.player.level()).isEqualTo(4);
  }

  @Test
  void aBreakClearsTheWardAndFreesItsSlot() {
    WardedMasonry ward = learn(1);
    ward.getConfig().capByLevel = new int[]{2, 2, 2};
    bench.player.setLevel(5);
    List<BlockRef> built = build(2, 3);

    bench.adapt.post(new BlockBreakEvent(bench.player, built.get(0), true, 0));
    BlockRef later = build(4).get(0);

    assertThat(warded(built.get(0))).isFalse();
    assertThat(warded(built.get(1))).isTrue();
    assertThat(warded(later)).isTrue();
  }

  @Test
  void byHandPlacementsAreWardedAtTheTopLevel() {
    learn(3);
    bench.player.setLevel(5);

    BlockRef placed = place(3);

    assertThat(warded(placed)).isTrue();
    assertThat(bench.player.level()).isEqualTo(4);
  }

  @Test
  void byHandPlacementsBelowTheTopLevelStayPlain() {
    learn(2);
    bench.player.setLevel(5);

    BlockRef placed = place(2);

    assertThat(warded(placed)).isFalse();
    assertThat(bench.player.level()).isEqualTo(5);
  }

  @Test
  void unpaidBuildsAndOtherAdaptationsWardNothing() {
    learn(1);
    bench.player.setLevel(5);
    bench.player.holding(new FakeItem(Id.minecraft("stone_bricks"), 8));
    BlockRef free = bench.world.blockAt(2, SignatureBench.Y, 0);
    BlockRef other = bench.world.blockAt(3, SignatureBench.Y, 0);

    BuildBatches.start(BuildBatch.of(owner(), bench.player).place(free, FakeBlockState.of("stone_bricks")).free().build());
    bench.advance(4);
    BuildBatches.start(BuildBatch.of(bench.registry.getAdaptation(Id.parse("adapt:architect/upgrade/wrecking_hand")), bench.player)
        .place(other, FakeBlockState.of("stone_bricks")).build());
    bench.advance(4);

    assertThat(free.type()).isEqualTo(Id.minecraft("stone_bricks"));
    assertThat(warded(free)).isFalse();
    assertThat(warded(other)).isFalse();
  }

  @Test
  void aProtectedBlockIsNeitherPlacedNorWarded() {
    learn(1);
    bench.player.setLevel(5);
    Protector claim = new Claim();
    AdaptApi.protection().register(claim);
    List<BlockRef> built;
    try {
      built = build(2);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(built.get(0).isAir()).isTrue();
    assertThat(warded(built.get(0))).isFalse();
    assertThat(bench.player.level()).isEqualTo(5);
  }

  private WardedMasonry learn(int level) {
    bench.ability("enchanting", "architect", AbilitySlot.FIRST, level);
    return bench.handler("enchanting", "architect", AbilitySlot.FIRST, WardedMasonry.class);
  }

  private art.arcane.adapt.api.content.Adaptation<?> owner() {
    return bench.registry.getAdaptation(MasterBuilder.ID);
  }

  private static int[] range(int from, int to) {
    int[] xs = new int[to - from];
    for (int i = 0; i < xs.length; i++) {
      xs[i] = from + i;
    }
    return xs;
  }

  /** Master Builder lays bricks at each x, paid from the player's stack, and the blocks come back. */
  private List<BlockRef> build(int... xs) {
    bench.player.holding(new FakeItem(Id.minecraft("stone_bricks"), 512));
    BuildBatch.Builder batch = BuildBatch.of(owner(), bench.player).pace(64);
    List<BlockRef> blocks = new ArrayList<>();
    for (int x : xs) {
      BlockRef block = bench.world.blockAt(x, SignatureBench.Y, 0);
      blocks.add(block);
      batch.place(block, FakeBlockState.of("stone_bricks"));
    }
    BuildBatches.start(batch.build());
    bench.advance(10 + xs.length / 8);
    return blocks;
  }

  private BlockRef bricks(int x) {
    bench.world.set(x, SignatureBench.Y, 0, "stone_bricks");
    return bench.world.blockAt(x, SignatureBench.Y, 0);
  }

  private BlockRef place(int x) {
    BlockRef block = bricks(x);
    bench.adapt.post(new BlockPlaceEvent(bench.player, block, FakeBlockState.of("air"), bench.world.blockAt(x, SignatureBench.Y - 1, 0),
        new FakeItem(Id.minecraft("stone_bricks"), 1), Hand.MAIN_HAND));
    return block;
  }

  private EntityExplodeEvent explode(String type, BlockRef... blocks) {
    TestMob source = TestMob.spawn(bench.platform, type, 3D, 3D);
    return bench.adapt.post(new EntityExplodeEvent(source, blocks[0].location(), new ArrayList<>(List.of(blocks)), 1F));
  }

  private static boolean warded(BlockRef block) {
    return block.hasData() && block.data().has(WARD);
  }

  private record Claim() implements Protector {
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
      return check != ProtectionCheck.BLOCK_PLACE;
    }
  }
}
