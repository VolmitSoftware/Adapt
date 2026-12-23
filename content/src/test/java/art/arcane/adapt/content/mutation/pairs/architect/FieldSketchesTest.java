package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.mutation.pairs.herbalism.HerbalismCueSpy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Discovery, second ability: Field Sketches keeps structure sections to load into a template. */
class FieldSketchesTest {
  private static final int Y = SignatureBench.Y;
  private static final Id BRICKS = Id.minecraft("stone_bricks");
  private static final Box HOUSE = new Box(4D, Y, 4D, 9D, Y + 4D, 9D);
  private static final int SHELL = 73;

  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    rig = new ArchitectRig(data, "discovery", SkillDiscovery.class);
    house();
    rig.bench.player.teleport(new Loc(rig.bench.world, 6.5D, Y, 6.5D), TeleportCause.PLUGIN);
  }

  @AfterEach
  void stop() {
    rig.close();
    AdaptPorts.uninstall(WorldDataPort.class);
  }

  private FieldSketches learn(int level) {
    FieldSketches sketches = rig.learn(AbilitySlot.SECOND, level, FieldSketches.class);
    rig.bench.upgrade("architect", Skyhook.class, 1);
    return sketches;
  }

  private void structure(String type) {
    Id id = Id.minecraft(type);
    rig.bench.world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(id, id, HOUSE)));
  }

  /** A stone brick hut five wide and four tall, with a chest, a spawner and reinforced deepslate inside. */
  private void house() {
    for (int x = 4; x <= 8; x++) {
      for (int z = 4; z <= 8; z++) {
        for (int y = Y; y <= Y + 3; y++) {
          if (x == 4 || x == 8 || z == 4 || z == 8 || y == Y + 3) {
            rig.bench.world.set(x, y, z, "stone_bricks");
          }
        }
      }
    }
    rig.bench.world.set(5, Y, 7, "chest");
    rig.bench.world.set(7, Y, 7, "spawner");
    rig.bench.world.set(6, Y, 5, "reinforced_deepslate");
  }

  private void walk() {
    Loc from = new Loc(rig.bench.world, 6.5D, Y, 5.5D);
    Loc to = new Loc(rig.bench.world, 6.5D, Y, 6.5D);
    rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, from, to));
  }

  private ItemRef template() {
    ItemRef template = MasonsTemplate.find().create(new MasonsTemplate.Data());
    rig.bench.player.holding(template);
    return template;
  }

  private MasonsTemplate.Data held() {
    return MasonsTemplate.find().read(rig.bench.player.inventory().mainHand()).orElseThrow();
  }

  private List<Id> types(ArchitectPattern pattern) {
    List<Id> types = new ArrayList<>();
    for (ArchitectPattern.Placement placement : pattern.placements(rig.bench.world.blockAt(40, Y, 40), 0, false)) {
      types.add(placement.state().type());
    }
    return types;
  }

  private void stampAt(BlockRef ground) {
    for (int click = 0; click < 2; click++) {
      rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
          rig.bench.player.inventory().mainHand(), ground, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
      rig.bench.advance(10);
    }
    rig.bench.advance(40);
  }

  private BlockRef awayFromHouse() {
    rig.bench.player.teleport(new Loc(rig.bench.world, 40.5D, Y, 36.5D), TeleportCause.PLUGIN);
    BlockRef ground = rig.bench.world.blockAt(40, Y - 1, 40);
    rig.bench.world.set(ground.pos(), FakeBlockState.of("grass_block"));
    return ground;
  }

  @Test
  void aFirstVisitSketchesThatStructure() {
    FieldSketches sketches = learn(1);
    structure("igloo");

    walk();

    assertThat(sketches.sketches(rig.bench.player)).hasSize(1);
    assertThat(sketches.sketches(rig.bench.player).getFirst().structure()).isEqualTo("minecraft:igloo");
  }

  @Test
  void templesNeedTheSecondLevel() {
    FieldSketches sketches = learn(1);
    structure("desert_pyramid");
    walk();
    assertThat(sketches.sketches(rig.bench.player)).isEmpty();

    rig.bench.kit.learn("architect", "discovery", AbilitySlot.SECOND, 2);
    sketches.sketchAround(rig.bench.player, new Loc(rig.bench.world, 6.5D, Y, 6.5D));

    assertThat(sketches.sketches(rig.bench.player)).hasSize(1);
    assertThat(sketches.unlocked(3)).hasSizeGreaterThan(sketches.unlocked(2).size());
    assertThat(sketches.unlocked(2)).hasSizeGreaterThan(sketches.unlocked(1).size());
  }

  @Test
  void aSketchLeavesOutSpawnersReinforcedDeepslateAndContainers() {
    FieldSketches sketches = learn(1);
    structure("igloo");
    walk();
    template();

    assertThat(sketches.load(rig.bench.player, 0)).isTrue();

    List<Id> types = types(held().pattern);
    assertThat(types).doesNotContain(Id.minecraft("spawner"), Id.minecraft("reinforced_deepslate"), Id.minecraft("chest"));
    assertThat(types).filteredOn(BRICKS::equals).hasSize(SHELL);
  }

  @Test
  void theLoadedFrameLiesAtTheSolesOnADirtPath() {
    FieldSketches sketches = learn(1);
    structure("igloo");
    walk();
    template();
    double soles = Y - 0.0625D;
    rig.bench.world.set(6, Y - 1, 6, "dirt_path");
    rig.bench.player.teleport(new Loc(rig.bench.world, 6.3D, soles, 6.5D), TeleportCause.PLUGIN);
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      assertThat(sketches.load(rig.bench.player, 0)).isTrue();

      assertThat(cues.named("architect/field_sketches")).singleElement().satisfies((HerbalismCueSpy.Sent sent) -> {
        assertThat(sent.at().y()).isEqualTo(soles + 0.5D);
        assertThat(sent.at().x()).isEqualTo(6.3D);
      });
    }
  }

  @Test
  void blocksAPlayerPlacedAreNotSketched() {
    FieldSketches sketches = learn(1);
    structure("igloo");
    rig.place(6, Y + 1, 6, "gold_block");
    walk();
    template();

    sketches.load(rig.bench.player, 0);

    assertThat(types(held().pattern)).doesNotContain(Id.minecraft("gold_block"));
  }

  @Test
  void aLoadedSketchStampsPaidThroughTheTemplateAndSpawnsNothing() {
    FieldSketches sketches = learn(1);
    structure("igloo");
    walk();
    template();
    sketches.load(rig.bench.player, 0);
    rig.bench.player.inventory().setItem(8, new FakeItem(BRICKS, 64));
    rig.bench.player.inventory().setItem(7, new FakeItem(BRICKS, 64));
    int entities = rig.bench.world.entities().size();
    BlockRef ground = awayFromHouse();

    stampAt(ground);

    int laid = 0;
    for (int x = 30; x <= 50; x++) {
      for (int z = 30; z <= 50; z++) {
        for (int y = Y; y <= Y + 4; y++) {
          laid += rig.bench.world.blockAt(x, y, z).type().equals(BRICKS) ? 1 : 0;
        }
      }
    }
    assertThat(laid).isEqualTo(SHELL);
    assertThat(rig.bench.count(BRICKS)).isEqualTo(128 - SHELL);
    assertThat(rig.bench.world.entities()).hasSize(entities);
  }

  @Test
  void protectedCellsAreRefused() {
    FieldSketches sketches = learn(1);
    structure("igloo");
    walk();
    template();
    sketches.load(rig.bench.player, 0);
    rig.bench.player.inventory().setItem(8, new FakeItem(BRICKS, 64));
    rig.bench.player.inventory().setItem(7, new FakeItem(BRICKS, 64));
    BlockRef ground = awayFromHouse();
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
        return check != ProtectionCheck.BLOCK_PLACE;
      }
    };
    AdaptApi.protection().register(claim);
    try {
      stampAt(ground);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(rig.bench.count(BRICKS)).isEqualTo(128);
  }

  @Test
  void sneakSwappingATemplateOpensTheBook() {
    learn(1);
    structure("igloo");
    walk();
    ItemRef template = template();
    rig.bench.player.setSneaking(true);

    PlayerSwapHandItemsEvent swap = rig.bench.adapt.post(new PlayerSwapHandItemsEvent(rig.bench.player, template, FakeItem.empty()));

    assertThat(swap.isCancelled()).isTrue();
  }

  @Test
  void withoutASketchTheSwapIsLeftAlone() {
    learn(1);
    ItemRef template = template();
    rig.bench.player.setSneaking(true);

    PlayerSwapHandItemsEvent swap = rig.bench.adapt.post(new PlayerSwapHandItemsEvent(rig.bench.player, template, FakeItem.empty()));

    assertThat(swap.isCancelled()).isFalse();
  }
}
