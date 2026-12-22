package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Excavation leading Golemancy, first ability: Earthwork Crew hands staked ground to Breaker and Gatherer golems. */
class EarthworkCrewTest {
  private static final Id DIRT = Id.minecraft("dirt");
  private static final int CENTER = 20;
  private static final int PLANE = 60;
  private static final DataKey<String> PLAN = DataKey.of(Id.of("adapt", "golem_job_plan"), DataCodecs.STRING);

  @TempDir
  Path data;

  private SignatureBench bench;
  private final List<GolemHandle> golems = new ArrayList<>();
  private MockedStatic<GolemancyRuntime> runtime;
  private int chestX = 38;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillGolemancy.class));
    for (int x = 0; x <= 40; x++) {
      for (int z = 0; z <= 40; z++) {
        for (int y = 55; y <= PLANE; y++) {
          bench.world.set(x, y, z, "dirt");
        }
      }
    }
    GolemRegistry registry = Mockito.mock(GolemRegistry.class);
    Mockito.when(registry.loadedOf(bench.player.uuid())).thenAnswer(call -> List.copyOf(golems));
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
  }

  @AfterEach
  void stop() {
    runtime.close();
    bench.close();
  }

  private EarthworkCrew learn(int level) {
    Ground.setUp(bench, "golemancy", AbilitySlot.FIRST, level, Map.of());
    Ground.landshaper(bench);
    Stakes.hold(bench);
    return bench.handler("excavation", "golemancy", AbilitySlot.FIRST, EarthworkCrew.class);
  }

  private void stake() {
    Stakes.click(bench, bench.world.blockAt(CENTER, PLANE, CENTER), BlockFace.UP);
  }

  private InventoryRef chest() {
    int z = 38;
    bench.world.set(chestX, PLANE + 1, z, "chest");
    InventoryRef inventory = bench.world.blockAt(chestX, PLANE + 1, z).container();
    chestX--;
    return inventory;
  }

  private DigMob golem(GolemCoreType core, double x, double z, InventoryRef chest) {
    DigMob body = bench.world.add(new DigMob(Id.minecraft("iron_golem"), new Loc(bench.world, x, PLANE + 1, z)));
    GolemHandle handle = Mockito.mock(GolemHandle.class);
    GolemState state = Mockito.mock(GolemState.class);
    UUID id = UUID.randomUUID();
    Mockito.when(handle.id()).thenReturn(id);
    Mockito.when(handle.owner()).thenReturn(bench.player.uuid());
    Mockito.when(handle.entity()).thenReturn(body);
    Mockito.when(handle.state()).thenReturn(state);
    Mockito.when(state.cores()).thenReturn(List.of(core));
    Mockito.when(state.homeChest()).thenReturn(GolemAnchor.of(bench.world.uid(), 0, 0, 0));
    Mockito.when(handle.homeInventory()).thenReturn(chest);
    Mockito.when(handle.depositHome(any())).thenAnswer(call -> {
      int moved = 0;
      for (ItemRef item : call.<List<ItemRef>>getArgument(0)) {
        int left = 0;
        for (ItemRef rest : chest.addItem(item.copy())) {
          left += rest.amount();
        }
        moved += item.amount() - left;
      }
      return moved;
    });
    Mockito.when(handle.takeHome(any(Id.class), Mockito.anyInt()))
        .thenAnswer(call -> chest.removeItem(call.<Id>getArgument(0), call.<Integer>getArgument(1)));
    golems.add(handle);
    return body;
  }

  private PlayerInteractEntityEvent hand(DigMob golem) {
    return bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem, Hand.MAIN_HAND, Vec3.ZERO));
  }

  private void hill(int x, int z, int height) {
    for (int y = PLANE + 1; y <= PLANE + height; y++) {
      bench.world.set(x, y, z, "dirt");
    }
  }

  private boolean air(int x, int y, int z) {
    return bench.world.blockAt(x, y, z).isAir();
  }

  @Test
  void aGolemHandedTheStakesCutsTheHillIntoItsChest() {
    EarthworkCrew crew = learn(1);
    hill(CENTER + 1, CENTER, 3);
    InventoryRef chest = chest();
    DigMob golem = golem(GolemCoreType.BREAKER, 30.5D, 30.5D, chest);
    stake();

    PlayerInteractEntityEvent event = hand(golem);
    bench.advance(60);

    assertThat(crew).isNotNull();
    assertThat(event.isCancelled()).isTrue();
    assertThat(air(CENTER + 1, PLANE + 1, CENTER)).isTrue();
    assertThat(air(CENTER + 1, PLANE + 3, CENTER)).isTrue();
    assertThat(chest.contains(DIRT, 3)).isTrue();
  }

  @Test
  void aGolemFillsAHoleBelowThePlaneFromItsChest() {
    learn(1);
    bench.world.set(CENTER - 1, PLANE, CENTER, "air");
    InventoryRef chest = chest();
    chest.addItem(new FakeItem(DIRT, 10));
    DigMob golem = golem(GolemCoreType.GATHERER, 30.5D, 30.5D, chest);
    stake();

    hand(golem);
    bench.advance(60);

    assertThat(bench.world.blockAt(CENTER - 1, PLANE, CENTER).type()).isEqualTo(DIRT);
    assertThat(chest.contains(DIRT, 9)).isTrue();
    assertThat(chest.contains(DIRT, 10)).isFalse();
  }

  @Test
  void aGolemWithoutTheStakesOrAnotherPlayersGolemTakesNoPlan() {
    learn(1);
    hill(CENTER, CENTER + 1, 1);
    DigMob stranger = bench.world.add(new DigMob(Id.minecraft("iron_golem"), new Loc(bench.world, 30.5D, PLANE + 1, 30.5D)));
    stake();

    hand(stranger);
    bench.advance(60);

    assertThat(air(CENTER, PLANE + 1, CENTER + 1)).isFalse();
  }

  @Test
  void aGolemWithAnotherCoreIsRefused() {
    learn(1);
    hill(CENTER, CENTER + 1, 1);
    DigMob guard = golem(GolemCoreType.GUARDIAN, 30.5D, 30.5D, chest());
    stake();

    hand(guard);
    bench.advance(60);

    assertThat(air(CENTER, PLANE + 1, CENTER + 1)).isFalse();
  }

  @Test
  void theCrewIsAsLargeAsTheLevelAllows() {
    learn(1);
    for (int x = CENTER - 3; x <= CENTER + 3; x++) {
      hill(x, CENTER + 2, 8);
    }
    DigMob first = golem(GolemCoreType.BREAKER, 30.5D, 30.5D, chest());
    DigMob second = golem(GolemCoreType.BREAKER, 31.5D, 30.5D, chest());
    stake();

    hand(first);
    bench.advance(2);
    hand(second);
    bench.advance(4);

    assertThat(first.data().has(PLAN)).as("first has a plan").isTrue();
    assertThat(second.data().has(PLAN)).isFalse();
  }

  @Test
  void aHigherLevelTakesMoreGolemsAndAFasterRate() {
    learn(3);
    for (int x = CENTER - 3; x <= CENTER + 3; x++) {
      hill(x, CENTER + 2, 8);
    }
    DigMob first = golem(GolemCoreType.BREAKER, 30.5D, 30.5D, chest());
    DigMob second = golem(GolemCoreType.BREAKER, 31.5D, 30.5D, chest());
    DigMob third = golem(GolemCoreType.GATHERER, 32.5D, 30.5D, chest());
    stake();

    hand(first);
    hand(second);
    hand(third);
    bench.advance(10);

    assertThat(first.data().has(PLAN)).isTrue();
    assertThat(second.data().has(PLAN)).isTrue();
    assertThat(third.data().has(PLAN)).isTrue();
  }

  @Test
  void theRateIsTheLevelsBlocksPerSecond() {
    learn(1);
    hill(CENTER, CENTER, 8);
    InventoryRef chest = chest();
    DigMob golem = golem(GolemCoreType.BREAKER, 30.5D, 30.5D, chest);
    stake();

    hand(golem);
    bench.advance(40);

    int left = 0;
    for (int y = PLANE + 1; y <= PLANE + 8; y++) {
      left += air(CENTER, y, CENTER) ? 0 : 1;
    }
    assertThat(8 - left).as("four blocks a second for two seconds").isBetween(6, 8);
  }

  @Test
  void thePlanPausesWhenTheOwnerIsOutOfRangeAndResumesWhenTheyReturn() {
    learn(1);
    hill(CENTER, CENTER + 1, 2);
    DigMob golem = golem(GolemCoreType.BREAKER, 30.5D, 30.5D, chest());
    stake();
    hand(golem);
    bench.player.moveTo(new Loc(bench.world, 400.5D, PLANE + 1, 400.5D));

    bench.advance(80);
    boolean whileAway = air(CENTER, PLANE + 1, CENTER + 1);
    bench.player.moveTo(new Loc(bench.world, 25.5D, PLANE + 1, 25.5D));
    bench.advance(80);

    assertThat(whileAway).isFalse();
    assertThat(air(CENTER, PLANE + 1, CENTER + 1)).isTrue();
  }

  @Test
  void aFullChestPausesTheDigAndLeavesTheGroundAlone() {
    learn(1);
    hill(CENTER, CENTER + 1, 2);
    InventoryRef chest = chest();
    for (int slot = 0; slot < chest.size(); slot++) {
      chest.setItem(slot, new FakeItem(Id.minecraft("cobblestone"), 64));
    }
    DigMob golem = golem(GolemCoreType.BREAKER, 30.5D, 30.5D, chest);
    stake();

    hand(golem);
    bench.advance(80);

    assertThat(air(CENTER, PLANE + 1, CENTER + 1)).isFalse();
    assertThat(air(CENTER, PLANE + 2, CENTER + 1)).isFalse();
  }

  @Test
  void aPlacedBlockIsNeverDug() {
    learn(1);
    hill(CENTER, CENTER + 1, 1);
    hill(CENTER, CENTER - 1, 1);
    DigMob golem = golem(GolemCoreType.BREAKER, 30.5D, 30.5D, chest());
    stake();
    BlockRef placed = bench.world.blockAt(CENTER, PLANE + 1, CENTER + 1);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenAnswer(call -> call.<BlockRef>getArgument(0).equals(placed));
      hand(golem);
      bench.advance(80);
    }

    assertThat(air(CENTER, PLANE + 1, CENTER + 1)).isFalse();
    assertThat(air(CENTER, PLANE + 1, CENTER - 1)).isTrue();
  }

  @Test
  void aDeniedBlockIsLeftAndTheRestIsDug() {
    learn(1);
    hill(CENTER, CENTER + 1, 1);
    DigMob golem = golem(GolemCoreType.BREAKER, 30.5D, 30.5D, chest());
    stake();
    Protector claim = new Claim();
    AdaptApi.protection().register(claim);
    try {
      hand(golem);
      bench.advance(80);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(air(CENTER, PLANE + 1, CENTER + 1)).as("denied cell").isFalse();
  }

  @Test
  void thePlanIsSavedWithTheGolemAndSurvivesARestart() {
    EarthworkCrew crew = learn(1);
    for (int x = CENTER - 4; x <= CENTER + 4; x++) {
      hill(x, CENTER + 2, 8);
    }
    DigMob golem = golem(GolemCoreType.BREAKER, 30.5D, 30.5D, chest());
    stake();
    hand(golem);
    bench.advance(20);

    String saved = golem.data().get(PLAN);
    EarthworkJob reloaded = EarthworkJob.load(crew, saved);

    assertThat(saved).isNotNull();
    assertThat(reloaded.save()).isEqualTo(saved);
    assertThat(reloaded.plan().maxX() - reloaded.plan().minX() + 1).isLessThanOrEqualTo(16);
    bench.restart();
    EarthworkCrew again = bench.handler("excavation", "golemancy", AbilitySlot.FIRST, EarthworkCrew.class);
    assertThat(golem.data().get(PLAN)).isEqualTo(saved);
    GolemancyRuntime.cancelJob(golems.getFirst());
    assertThat(GolemancyRuntime.assignJob(golems.getFirst(), EarthworkJob.load(again, saved))).isTrue();
    bench.advance(200);
    assertThat(air(CENTER, PLANE + 8, CENTER + 2)).isTrue();
  }

  /** Refuses every block break, as a claim the player cannot build in does. */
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
      return check != ProtectionCheck.BLOCK_BREAK;
    }
  }
}
