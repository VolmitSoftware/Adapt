package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Architect, first ability: Smoke Cage rings the pellet's cloud with tinted glass. */
class SmokeCageTest {
  private static final Id GLASS = Id.minecraft("tinted_glass");
  private static final Id GUNPOWDER = Id.minecraft("gunpowder");
  private static final int REACH = 9;
  private static final DataKey<List<String>> JOURNAL = DataKey.adapt("stealth-smoke-cage_states",
      DataCodecs.STRING_LIST);

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillArchitect.class));
    for (int x = -REACH; x <= REACH; x++) {
      for (int z = -REACH; z <= REACH + 4; z++) {
        bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aThrowRingsTheCloudOneBlockOutsideItsEdge() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "architect", AbilitySlot.FIRST, SmokeCage.class)).isNotNull();

    PairTests.throwPellet(bench, "gunpowder");
    bench.advance(10);

    List<BlockRef> low = glassAt(SignatureBench.Y);
    assertThat(low).hasSizeGreaterThan(20);
    assertThat(glassAt(SignatureBench.Y + 1)).hasSameSizeAs(low);
    assertThat(glassAt(SignatureBench.Y + 2)).isEmpty();
    double cx = 0D;
    double cz = 0D;
    for (BlockRef block : low) {
      cx += block.x() + 0.5D;
      cz += block.z() + 0.5D;
    }
    cx /= low.size();
    cz /= low.size();
    double ring = Math.ceil(SmokeThrow.RADIUS) + 1D;
    boolean[] sectors = new boolean[16];
    for (BlockRef block : low) {
      double dx = block.x() + 0.5D - cx;
      double dz = block.z() + 0.5D - cz;
      assertThat(Math.hypot(dx, dz)).isBetween(ring - 1D, ring + 1D);
      sectors[(int) Math.floor((Math.atan2(dz, dx) + Math.PI) / (2D * Math.PI) * 16D) % 16] = true;
    }
    for (boolean covered : sectors) {
      assertThat(covered).as("the ring is closed all the way round").isTrue();
    }
  }

  @Test
  void levelThreeRaisesTheRingThreeHighInsideTheBlockCap() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 3);

    PairTests.throwPellet(bench, "gunpowder");
    bench.advance(10);

    int low = glassAt(SignatureBench.Y).size();
    assertThat(glassAt(SignatureBench.Y + 2)).hasSize(low);
    assertThat(glass()).isLessThanOrEqualTo(128);
  }

  @Test
  void theRingStopsAtAClaimEdge() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 1);
    Protector claim = new ClaimEast(1D);
    AdaptApi.protection().register(claim);
    try {
      PairTests.throwPellet(bench, "gunpowder");
      bench.advance(10);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    List<BlockRef> low = glassAt(SignatureBench.Y);
    assertThat(low).isNotEmpty();
    for (BlockRef block : low) {
      assertThat(block.x()).isLessThanOrEqualTo(1);
    }
  }

  @Test
  void theGlassAndItsJournalAreGoneAfterTheTimer() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 1);
    PairTests.throwPellet(bench, "gunpowder");
    bench.advance(10);
    assertThat(glass()).isPositive();
    assertThat(journaled()).isPositive();

    bench.advance(80);

    assertThat(glass()).isZero();
    assertThat(journaled()).isZero();
  }

  @Test
  void theCooldownStopsASecondCageButNotTheThrow() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 1);
    SmokeCage cage = bench.handler("stealth", "architect", AbilitySlot.FIRST, SmokeCage.class);
    PairTests.throwPellet(bench, "gunpowder");
    bench.advance(90);
    assertThat(glass()).isZero();
    int before = bench.count(GUNPOWDER);

    press(cage);
    bench.advance(10);

    assertThat(bench.count(GUNPOWDER)).isEqualTo(before - 1);
    assertThat(glass()).isZero();
    assertThat(bench.ready(cage)).isFalse();
  }

  @Test
  void brokenGlassDropsNothing() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 1);
    PairTests.throwPellet(bench, "gunpowder");
    bench.advance(10);
    BlockRef pane = glassAt(SignatureBench.Y).get(0);

    BlockBreakEvent mined = bench.breakBlock(pane);

    assertThat(mined.dropItems()).isFalse();
    assertThat(bench.count(GLASS)).isZero();
  }

  @Test
  void withoutGunpowderNoCageRises() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 3);

    PairTests.throwPellet(bench, "dirt");
    bench.advance(10);

    assertThat(glass()).isZero();
  }

  /** Sneaks again after the pellet's own throw spacing, which runs on the wall clock. */
  private void press(SmokeCage cage) {
    cage.throwing.forget(bench.player);
    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, false));
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
  }

  private int journaled() {
    int found = 0;
    for (int chunkX = -1; chunkX <= 0; chunkX++) {
      for (int chunkZ = -1; chunkZ <= 0; chunkZ++) {
        DataHolder chunk = bench.world.chunkData(chunkX, chunkZ);
        List<String> entries = chunk == null ? null : chunk.get(JOURNAL);
        found += entries == null ? 0 : entries.size();
      }
    }
    return found;
  }

  private int glass() {
    int found = 0;
    for (int y = -2; y <= 4; y++) {
      found += glassAt(SignatureBench.Y + y).size();
    }
    return found;
  }

  private List<BlockRef> glassAt(int y) {
    List<BlockRef> found = new ArrayList<>();
    for (int x = -REACH; x <= REACH; x++) {
      for (int z = -REACH; z <= REACH + 4; z++) {
        BlockRef block = bench.world.blockAt(x, y, z);
        if (GLASS.equals(block.type())) {
          found.add(block);
        }
      }
    }
    return found;
  }

  /** A claim that refuses building east of {@code x}. */
  private record ClaimEast(double x) implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim,
                          @Nullable Id adaptation) {
      return check != ProtectionCheck.BLOCK_PLACE || location == null || location.x() <= x;
    }
  }
}
