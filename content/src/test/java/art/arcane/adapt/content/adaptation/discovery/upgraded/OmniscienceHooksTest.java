package art.arcane.adapt.content.adaptation.discovery.upgraded;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The hooks Omniscience and its Atlas offer the pair abilities. */
class OmniscienceHooksTest {
  private static final Box HERE = new Box(-8D, 50D, -8D, 24D, 80D, 24D);

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private SkillRegistry registry;
  private FakePlayer player;
  private AdaptPlayer profile;
  private Omniscience omniscience;

  @BeforeEach
  void start() {
    HostMenus menus = mock(HostMenus.class);
    when(menus.open(any(), any())).thenReturn(mock(MenuSession.class));
    platform = TestPlatform.builder(data).menus(menus).build();
    player = platform.player("Seeker", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class, SkillSwords.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    omniscience = SkillHost.of(registry.getSkill("discovery")).getUpgrades().stream().filter(Omniscience.class::isInstance)
        .map(Omniscience.class::cast).findFirst().orElseThrow();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void structureActionsAreOfferedUntilRemoved() {
    Omniscience.StructureAction action = new Omniscience.StructureAction() {
      @Override
      public @Nullable Text label(PlayerRef viewer, Omniscience.Structure structure) {
        return Text.literal("Go");
      }

      @Override
      public void run(PlayerRef viewer, Omniscience.Structure structure) {
      }
    };

    Omniscience.addStructureAction(action);
    assertThat(Omniscience.structureActions()).contains(action);
    Omniscience.removeStructureAction(action);
    assertThat(Omniscience.structureActions()).doesNotContain(action);
  }

  @Test
  void aPinnedPointShowsAmongPinsAndDestinationsWithinTheAllowance() {
    learn(1);
    Loc camp = new Loc(platform.world(), 40D, 64D, -12D);

    assertThat(omniscience.pinPoint(player, camp, Text.literal("Camp"))).isTrue();
    assertThat(omniscience.pinPoint(player, new Loc(platform.world(), 9D, 64D, 9D), Text.literal("Second"))).isFalse();

    assertThat(omniscience.record(player).waypoints).hasSize(1);
    assertThat(omniscience.pinned(player)).singleElement().satisfies((Loc at) -> assertThat(at.blockX()).isEqualTo(40));
    assertThat(omniscience.atlas().pins(player)).hasSize(1);
    assertThat(omniscience.atlas().destinations(player)).hasSize(1);
    assertThat(omniscience.firstStood(player, omniscience.record(player).waypoints.getFirst().id)).isNotNull();
  }

  @Test
  void aPlayerWithoutOmniscienceCannotPin() {
    assertThat(omniscience.pinPoint(player, new Loc(platform.world(), 4D, 64D, 4D), Text.literal("Camp"))).isFalse();
    assertThat(omniscience.pinned(player)).isEmpty();
  }

  @Test
  void theAtlasRemembersWhereYouFirstStoodInAStructure() {
    learn(1);
    platform.world().structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(Id.minecraft("village_plains"),
        Id.minecraft("jigsaw"), HERE)));

    omniscience.recordOwned(player);
    player.moveTo(new Loc(platform.world(), 6.5D, 61D, 6.5D));
    omniscience.recordOwned(player);

    Loc stood = omniscience.firstStood(player, omniscience.record(player).structures.getFirst().id);
    assertThat(stood).isNotNull();
    assertThat(stood.blockX()).isZero();
    assertThat(omniscience.firstStood(player, "structure:missing")).isNull();
  }

  @Test
  void theReadoutCarriesAddedLinesAndTellsReadersWhatItIsOn() {
    learn(1);
    LivingRef zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 0.5D, 61D, 4D)));
    List<LivingRef> reads = new ArrayList<>();
    Subscription line = Omniscience.creatureLine((PlayerRef viewer, LivingRef creature) -> "studied-line");
    Subscription read = Omniscience.onRead((PlayerRef viewer, LivingRef creature) -> reads.add(creature));

    String text = omniscience.readout(player, 1);
    Omniscience.Focus first = omniscience.focus(player);
    omniscience.readout(player, 1);
    line.cancel();
    read.cancel();
    String after = omniscience.readout(player, 1);

    assertThat(text).contains("studied-line");
    assertThat(after).doesNotContain("studied-line");
    assertThat(reads).containsExactly(zombie, zombie);
    assertThat(first).isNotNull();
    assertThat(first.target()).isSameAs(zombie);
    assertThat(omniscience.focus(player)).isEqualTo(first);
    zombie.remove();
    omniscience.readout(player, 1);
    assertThat(omniscience.focus(player)).isNull();
  }

  @Test
  void aNoteStaysOnTheReadoutUntilItsTimeIsUp() {
    learn(1);

    omniscience.note(player, Text.literal("Ravager near"), 60_000L);
    assertThat(omniscience.readout(player, 1)).contains("Ravager near");

    omniscience.note(player, Text.literal("Warden near"), 0L);
    assertThat(omniscience.readout(player, 1)).doesNotContain("Ravager near").doesNotContain("Warden near");
  }

  @Test
  void aNoteLeavesOnlyTheCreaturesBaseStatsBesideIt() {
    learn(3);
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 0.5D, 61D, 4D));
    zombie.setAttributeBase(Attributes.FOLLOW_RANGE, 31.8D);
    platform.world().add(zombie);
    String range = "31.8";
    assertThat(omniscience.readout(player, 3)).contains("Zombie").contains(range);

    omniscience.note(player, Text.literal("Ravager near"), 60_000L);
    assertThat(omniscience.readout(player, 3)).contains("Zombie").contains("Ravager near").doesNotContain(range);

    omniscience.note(player, Text.literal("Ravager near"), 0L);
    assertThat(omniscience.readout(player, 3)).contains(range);
  }

  @Test
  void nothingIsTrackedWithoutAStructureTarget() {
    learn(1);

    assertThat(omniscience.tracked(player)).isNull();
    assertThat(omniscience.visibleContainers(player)).isEmpty();
  }

  @Test
  void containersAreFoundNearestFirstWithinTheRadiusAndBudget() {
    platform.world().set(new BlockPos(6, 61, 0), FakeBlockState.of("barrel"));
    platform.world().set(new BlockPos(2, 61, 0), FakeBlockState.of("chest"));
    platform.world().set(new BlockPos(60, 61, 0), FakeBlockState.of("chest"));
    List<List<BlockRef>> found = new ArrayList<>();

    Omniscience.findContainers(new Loc(platform.world(), 0.5D, 61D, 0.5D), 16, 64, (BlockRef block) -> true, found::add);
    platform.scheduler().advance(5);

    assertThat(found).singleElement().satisfies((List<BlockRef> blocks) ->
        assertThat(blocks).extracting((BlockRef block) -> block.location().blockX()).containsExactly(2, 6));
  }

  @Test
  void anAddedPageShowsOnTheAtlasTopRowUntilCancelled() {
    learn(1);
    omniscience.addWaypoint(player, "Camp");
    AtlasRecord record = omniscience.record(player);
    Subscription page = AtlasGui.addPage(new AtlasGui.AtlasPage() {
      @Override
      public Id icon() {
        return Id.minecraft("spyglass");
      }

      @Override
      public @Nullable Text label(PlayerRef viewer) {
        return Text.literal("Survey");
      }

      @Override
      public void open(PlayerRef viewer, Runnable back) {
      }
    });

    ChestMenu shown = AtlasGui.open(omniscience, player, 1, record, 0);
    page.cancel();
    ChestMenu hidden = AtlasGui.open(omniscience, player, 1, record, 0);

    assertThat(shown.button(ChestMenu.slot(0, 2))).isNotNull();
    assertThat(shown.button(ChestMenu.slot(0, 2)).meta().role()).isEqualTo(MenuRole.ACTION);
    assertThat(hidden.button(ChestMenu.slot(0, 2))).isNull();
  }

  private void learn(int level) {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("discovery", "swords")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("discovery"), registry.getSkill("swords"), "Seeker"))
        .isEqualTo(SkillMutations.Result.MUTATED);
    profile.getData().getSkillLine("discovery").setAdaptation(omniscience, level);
  }
}
