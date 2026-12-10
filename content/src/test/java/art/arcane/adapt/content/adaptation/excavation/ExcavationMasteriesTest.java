package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ExcavationMasteriesTest {
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id RESISTANCE = Id.minecraft("resistance");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> excavation;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    platform.items().durability("iron_shovel", 250);
    world = platform.world();
    player = platform.player("Digger", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_shovel", 250));
    adapt = TestAdapt.start(platform, List.of(SkillExcavation.class));
    profile = adapt.join(player);
    SkillRegistry registry = adapt.core().getAdaptServer().getSkillRegistry();
    excavation = registry.getSkill("excavation");
    PlayerSkillLine line = profile.getData().getSkillLine("excavation");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), excavation)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void excavationDeclaresFourMasteriesOverEveryAdaptationAndACapstone() {
    assertThat(excavation.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(Groundbreaker.ID, Dowser.ID, Earthshaper.ID, GravediggersLot.ID);
    assertThat(excavation.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(excavation, mastery)).isNotBlank();
      assertThat(mastery.members()).allMatch((Id member) -> excavation.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(excavation.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum())
        .isEqualTo(excavation.getAdaptations().size());
    assertThat(Masteries.perk(excavation, Masteries.group(excavation, Dowser.ID))).contains("20s");
    assertThat(Masteries.perk(excavation, Masteries.group(excavation, GravediggersLot.ID))).contains("4s");
    assertThat(Masteries.capstoneText(excavation)).contains("4 damage");
  }

  @Test
  void groundbreakerLinesTheTunnelUpWithTheFaceThatWasHit() {
    buy(Groundbreaker.ID);
    List<BlockRef> broken = tunnelIntoANorthFaceLookingSteeplyDown();

    assertThat(broken).anyMatch((BlockRef block) -> at(block, 0, 61, 1));
    assertThat(broken).anyMatch((BlockRef block) -> at(block, 0, 59, 1));
    assertThat(broken).noneMatch((BlockRef block) -> at(block, 0, 60, 2));
  }

  @Test
  void withoutGroundbreakerTheTunnelFollowsThePitch() {
    List<BlockRef> broken = tunnelIntoANorthFaceLookingSteeplyDown();

    assertThat(broken).anyMatch((BlockRef block) -> at(block, 0, 60, 2));
    assertThat(broken).noneMatch((BlockRef block) -> at(block, 0, 61, 1));
  }

  @Test
  void dowserOutlinesTheWholeVeinForTwentySeconds() {
    buy(Dowser.ID);
    RecordingDisplays displays = ping();

    assertThat(displays.keys()).contains("ore-6:61:0");
    assertThat(displays.shown).allMatch((Shown shown) -> shown.durationTicks() == 400);
  }

  @Test
  void withoutDowserThePingLightsOnlyTheNearestOresBriefly() {
    RecordingDisplays displays = ping();

    assertThat(displays.keys()).doesNotContain("ore-6:61:0");
    assertThat(displays.shown).allMatch((Shown shown) -> shown.durationTicks() == ExcavationSeismicPing.GLOW_DURATION_TICKS);
  }

  @Test
  void earthshaperThrowsAClodThatGivesNothingBack() {
    buy(Earthshaper.ID);
    FakeLiving zombie = wave();

    List<ProjectileRef> clods = balls();
    assertThat(clods).hasSize(1);
    double before = zombie.damageTaken();
    adapt.post(new ProjectileHitEvent(clods.get(0), zombie, null, null));
    platform.scheduler().advance(40);

    assertThat(zombie.damageTaken()).isGreaterThan(before);
    assertThat(count(DIRT)).isZero();
    assertThat(world.items()).isEmpty();
  }

  @Test
  void withoutEarthshaperTheWaveThrowsNoClod() {
    wave();

    assertThat(balls()).isEmpty();
  }

  @Test
  void gravediggersLotPutsTreasureInTheInventory() {
    buy(GravediggersLot.ID);
    digTreasure();

    assertThat(world.items()).isEmpty();
    assertThat(player.inventory().contents()).anyMatch((ItemRef item) -> item != null && !item.isEmpty()
        && !item.type().equals(Id.minecraft("iron_shovel")));
  }

  @Test
  void withoutGravediggersLotTreasureDropsOnTheGround() {
    digTreasure();

    assertThat(world.items()).hasSize(1);
  }

  @Test
  void gravediggersLotGivesResistanceWhenAGraveIsDisturbed() {
    buy(GravediggersLot.ID);
    digGrave();

    assertThat(player.hasEffect(RESISTANCE)).isTrue();
    assertThat(player.effect(RESISTANCE).durationTicks()).isEqualTo(80);
  }

  @Test
  void withoutGravediggersLotAGraveGivesNoResistance() {
    digGrave();

    assertThat(player.hasEffect(RESISTANCE)).isFalse();
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndFlingsADirtBlockOnAMeleeHit() {
    assertThat(Masteries.buyCapstone(profile.getData(), excavation)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    player.inventory().addItem(new FakeItem(DIRT, 3));
    capstone();

    EntityDamageByEntityEvent hit = hit(creeper());

    assertThat(hit.damage()).isCloseTo(6D, within(1.0E-9D));
    assertThat(count(DIRT)).isEqualTo(2);
  }

  @Test
  void theCapstoneFlingsCobblestoneWhenThereIsNoDirt() {
    player.inventory().addItem(new FakeItem(COBBLESTONE, 2));
    capstone();

    EntityDamageByEntityEvent hit = hit(creeper());

    assertThat(hit.damage()).isCloseTo(6D, within(1.0E-9D));
    assertThat(count(COBBLESTONE)).isEqualTo(1);
  }

  @Test
  void theCapstoneAddsNothingWithAnEmptyInventory() {
    capstone();

    assertThat(hit(creeper()).damage()).isCloseTo(2D, within(1.0E-9D));
  }

  @Test
  void aMeleeHitFlingsNothingWithoutTheCapstone() {
    player.inventory().addItem(new FakeItem(DIRT, 3));
    buy(Groundbreaker.ID);
    buy(Dowser.ID);
    buy(Earthshaper.ID);
    buy(GravediggersLot.ID);

    EntityDamageByEntityEvent hit = hit(creeper());

    assertThat(hit.damage()).isCloseTo(2D, within(1.0E-9D));
    assertThat(count(DIRT)).isEqualTo(3);
  }

  /**
   * Digs into the north face of a block below and ahead while looking down at 77 degrees, so the pitch alone picks a
   * flat plane and the struck face an upright one.
   */
  private List<BlockRef> tunnelIntoANorthFaceLookingSteeplyDown() {
    learn(ExcavationTunneler.class, 5);
    for (int x = -1; x <= 1; x++) {
      for (int y = 59; y <= 61; y++) {
        world.set(x, y, 1, "dirt");
      }
      world.set(x, 60, 2, "dirt");
    }
    world.set(-1, 60, 0, "dirt");
    world.set(1, 60, 0, "dirt");
    float pitch = (float) Math.toDegrees(Math.atan2(62.62D - 60.5D, 0.5D));
    player.moveTo(new Loc(world, 0.5D, 61D, 0.5D, 0F, pitch));
    player.setSneaking(true);
    platform.protection().attemptBreak(player, world.blockAt(0, 60, 1));
    platform.scheduler().advance(5);
    return platform.protection().broken();
  }

  /** Digs beside a five-block diamond vein whose far end lies beyond the three ores a masterworked ping lights. */
  private RecordingDisplays ping() {
    RecordingDisplays displays = new RecordingDisplays();
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    ExcavationSeismicPing seismic = learn(ExcavationSeismicPing.class, 5);
    seismic.getConfig().pingChanceBase = 1D;
    seismic.getConfig().maxPingChance = 1D;
    world.set(3, 60, 0, "diamond_ore");
    world.set(4, 60, 0, "diamond_ore");
    world.set(5, 60, 0, "diamond_ore");
    world.set(6, 60, 0, "diamond_ore");
    world.set(6, 61, 0, "diamond_ore");
    adapt.post(new BlockBreakEvent(player, world.set(0, 60, 0, "dirt").blockAt(0, 60, 0), true, 0));
    adapt.awaitTicks(() -> !displays.shown.isEmpty(), 5_000L);
    platform.scheduler().advance(2);
    return displays;
  }

  private FakeLiving wave() {
    learn(ExcavationEarthMover.class, 5);
    learn(ExcavationClodHurler.class, 5);
    FakeLiving zombie = world.add(new FakeLiving(Id.minecraft("zombie"), new Loc(world, 2.5D, 61D, 0.5D)));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    player.setSneaking(true);
    player.setFoodLevel(20);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
    for (int tick = 0; tick < 30 && balls().isEmpty(); tick++) {
      platform.scheduler().advance(1);
    }
    return zombie;
  }

  private void digTreasure() {
    ExcavationTreasureHunter treasure = learn(ExcavationTreasureHunter.class, 5);
    treasure.getConfig().treasureChanceBase = 1D;
    treasure.getConfig().maxTreasureChance = 1D;
    adapt.post(new BlockBreakEvent(player, world.set(0, 60, 0, "sand").blockAt(0, 60, 0), true, 0));
  }

  private void digGrave() {
    ExcavationGraveDigger grave = learn(ExcavationGraveDigger.class, 5);
    grave.getConfig().maxLootChance = 0D;
    grave.getConfig().lootChanceBase = 0D;
    grave.getConfig().graveChanceBase = 1D;
    grave.getConfig().maxGraveChance = 1D;
    adapt.post(new BlockBreakEvent(player, world.set(0, 60, 0, "dirt").blockAt(0, 60, 0), true, 0));
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), excavation, Masteries.group(excavation, mastery)))
        .isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(Groundbreaker.ID);
    buy(Dowser.ID);
    buy(Earthshaper.ID);
    buy(GravediggersLot.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), excavation)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = excavation.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("excavation").setAdaptation(adaptation, level);
    return adaptation;
  }

  private FakeLiving creeper() {
    FakeLiving creeper = world.add(new FakeLiving(Id.minecraft("creeper"), new Loc(world, 2.5D, 61D, 0.5D)));
    creeper.trait(EntityTrait.MONSTER);
    creeper.trait(EntityTrait.ENEMY);
    return creeper;
  }

  private EntityDamageByEntityEvent hit(FakeLiving target) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY));
  }

  private List<ProjectileRef> balls() {
    List<ProjectileRef> found = new ArrayList<>();
    for (EntityRef entity : world.entities()) {
      if (entity instanceof ProjectileRef ball && SNOWBALL.equals(ball.type()) && ball.isValid()) {
        found.add(ball);
      }
    }
    return found;
  }

  private int count(Id type) {
    int total = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && type.equals(item.type())) {
        total += item.amount();
      }
    }
    return total;
  }

  private static boolean at(BlockRef block, int x, int y, int z) {
    return block.x() == x && block.y() == y && block.z() == z;
  }

  private record Shown(String key, int durationTicks) {
  }

  /** Records the ore markers a ping shows. */
  private static final class RecordingDisplays implements ViewerDisplayPort {
    final List<Shown> shown = new CopyOnWriteArrayList<>();

    List<String> keys() {
      return shown.stream().map(Shown::key).toList();
    }

    @Override
    public boolean showBlock(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block,
                             Rgb glowColor, int durationTicks) {
      shown.add(new Shown(key, durationTicks));
      return true;
    }

    @Override
    public boolean showLine(String channel, String key, PlayerRef viewer, Loc start, Loc end, BlockStateRef block,
                            Rgb glowColor, double thickness, int durationTicks) {
      return true;
    }

    @Override
    public boolean showCuboid(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size,
                              BlockStateRef block, Rgb glowColor, boolean inside, int durationTicks) {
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
