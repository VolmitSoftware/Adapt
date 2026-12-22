package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.player.DiscoveryKind;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.ChunkStructures;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The accessors and extension points Discovery's own classes offer the pair abilities. */
class DiscoveryHooksTest {
  private static final Id ZOMBIE = Id.minecraft("zombie");
  private static final Id PLAYER = Id.minecraft("player");
  private static final GeneratedStructure VILLAGE = new GeneratedStructure(Id.minecraft("village_plains"),
      Id.minecraft("jigsaw"), new Box(-8D, 50D, -8D, 8D, 80D, 8D));

  @TempDir
  Path data;

  private SignatureBench bench;
  private PlayerProfile profile;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillChronos.class));
    profile = PlayerApi.profile(bench.profile);
  }

  @AfterEach
  void stop() {
    InsightReads.forget(bench.player.uuid());
    bench.close();
  }

  @Test
  void firstKillListenersHearTheKillerAndSpecies() {
    List<Id> heard = new ArrayList<>();
    Subscription subscription = SpeciesNotes.onFirstKill((PlayerRef killer, Id species) -> heard.add(species));
    SpeciesNotes.firstKill(bench.player, ZOMBIE);
    subscription.cancel();
    SpeciesNotes.firstKill(bench.player, ZOMBIE);

    assertThat(heard).containsExactly(ZOMBIE);
  }

  @Test
  void killsAreCountedPerSpecies() {
    SpeciesNotes.countKill(profile, ZOMBIE);
    SpeciesNotes.countKill(profile, ZOMBIE);

    assertThat(SpeciesNotes.kills(profile, ZOMBIE)).isEqualTo(2);
    assertThat(SpeciesNotes.kills(profile, Id.minecraft("skeleton"))).isZero();
    assertThat(DiscoveryFieldNotes.kills(bench.player, ZOMBIE)).isEqualTo(2);
  }

  @Test
  void fieldNotesReadTheBankUnderTheCap() {
    DiscoveryFieldNotes notes = learn(DiscoveryFieldNotes.class, 1);
    double cap = notes.capFor(bench.player);
    assertThat(notes.hasNotes(bench.player, ZOMBIE)).isFalse();
    assertThat(DiscoveryFieldNotes.studied(bench.player, ZOMBIE)).isFalse();

    SpeciesNotes.record(profile, ZOMBIE, cap * 0.5D, 100D);

    assertThat(notes.bonus(bench.player, ZOMBIE)).isEqualTo(cap * 0.5D);
    assertThat(notes.notesShare(bench.player, ZOMBIE)).isEqualTo(0.5D);
    assertThat(notes.hasNotes(bench.player, ZOMBIE)).isTrue();
    assertThat(DiscoveryFieldNotes.studied(bench.player, ZOMBIE)).isTrue();
    assertThat(notes.bonus(bench.player, PLAYER)).isZero();
  }

  @Test
  void fieldNotesAreCappedOnlyOnceTheBankReachesTheCap() {
    DiscoveryFieldNotes notes = learn(DiscoveryFieldNotes.class, 1);
    double cap = notes.capFor(bench.player);
    SpeciesNotes.record(profile, ZOMBIE, cap * 0.5D, 100D);
    assertThat(notes.capped(bench.player, ZOMBIE)).isFalse();

    SpeciesNotes.record(profile, ZOMBIE, cap, 100D);

    assertThat(notes.capped(bench.player, ZOMBIE)).isTrue();
  }

  @Test
  void structuresAroundHoldOnlyStructuresWhoseBoundsContainThePoint() {
    bench.world.structuresAt(new ChunkPos(0, 0), List.of(VILLAGE));

    assertThat(FirstVisits.structuresAround(new Loc(bench.world, 0.5D, 60D, 0.5D))).containsExactly(VILLAGE);
    assertThat(FirstVisits.structuresAround(new Loc(bench.world, 0.5D, 120D, 0.5D))).isEmpty();
  }

  @Test
  void pieceAroundIsTheSmallestBoxHoldingThePoint() {
    Box tower = new Box(-2D, 55D, -2D, 2D, 70D, 2D);
    bench.world.structuresAt(new ChunkPos(0, 0),
        List.of(VILLAGE, new GeneratedStructure(Id.minecraft("pillager_outpost"), Id.minecraft("jigsaw"), tower)));

    assertThat(FirstVisits.pieceAround(new Loc(bench.world, 0.5D, 60D, 0.5D))).isEqualTo(tower);
    assertThat(FirstVisits.pieceAround(new Loc(bench.world, 6.5D, 60D, 6.5D))).isEqualTo(VILLAGE.bounds());
    assertThat(FirstVisits.pieceAround(new Loc(bench.world, 0.5D, 120D, 0.5D))).isNull();
  }

  @Test
  void recordKillScalesWhatTheKillBanksAndCountsIt() {
    DiscoveryFieldNotes notes = learn(DiscoveryFieldNotes.class, 5);
    List<Id> firsts = new ArrayList<>();
    Subscription subscription = SpeciesNotes.onFirstKill((PlayerRef killer, Id species) -> firsts.add(species));

    notes.recordKill(bench.player, ZOMBIE, bench.player.location(), 2D);
    subscription.cancel();

    assertThat(notes.bonus(bench.player, ZOMBIE)).isEqualTo(notes.getConfig().bonusPerKill * 2D);
    assertThat(SpeciesNotes.kills(profile, ZOMBIE)).isEqualTo(1);
    assertThat(firsts).containsExactly(ZOMBIE);
  }

  @Test
  void anObservationBanksOncePerCooldown() {
    DiscoveryFieldNotes notes = learn(DiscoveryFieldNotes.class, 5);

    assertThat(notes.observe(bench.player, ZOMBIE)).isTrue();
    assertThat(notes.observe(bench.player, ZOMBIE)).isFalse();
    assertThat(notes.observe(bench.player, PLAYER)).isFalse();
    assertThat(notes.bonus(bench.player, ZOMBIE)).isEqualTo(notes.getConfig().bonusPerKill);
  }

  @Test
  void theSharedBankCountsOnlyWhileFieldNotesOrExplorersLuckIsHeld() {
    SpeciesNotes.record(profile, ZOMBIE, 100D, 100D);
    assertThat(SpeciesBank.has(bench.player, ZOMBIE)).isFalse();
    assertThat(SpeciesBank.bonus(bench.player, ZOMBIE)).isZero();

    bench.kit.mutate("discovery", "chronos");
    ExplorersLuck luck = bench.upgrade("discovery", ExplorersLuck.class, 1);

    assertThat(SpeciesBank.has(bench.player, ZOMBIE)).isTrue();
    assertThat(SpeciesBank.bonus(bench.player, ZOMBIE)).isEqualTo(luck.getSpeciesCap(1));
    assertThat(SpeciesBank.has(bench.player, PLAYER)).isFalse();
  }

  @Test
  void explorersLuckReadsTheBankAndTheStructureStoodIn() {
    bench.kit.mutate("discovery", "chronos");
    ExplorersLuck luck = bench.upgrade("discovery", ExplorersLuck.class, 1);
    double cap = luck.getSpeciesCap(1);
    SpeciesNotes.record(profile, ZOMBIE, cap * 0.25D, 100D);

    assertThat(luck.banked(bench.player, ZOMBIE)).isEqualTo(cap * 0.25D);
    assertThat(luck.knowledge(bench.player, ZOMBIE)).isEqualTo(0.25D);
    assertThat(luck.currentStructure(bench.player)).isNull();

    bench.world.structuresAt(new ChunkPos(0, 0), List.of(VILLAGE));
    luck.onTick();

    assertThat(luck.currentStructure(bench.player)).isEqualTo(VILLAGE);
  }

  @Test
  void firstVisitsTellListenersAndCountBiomes() {
    List<GeneratedStructure> visits = new ArrayList<>();
    Subscription subscription = FirstVisits.onVisit(Id.adapt("test/visits"),
        (PlayerRef player, GeneratedStructure structure) -> visits.add(structure));
    bench.world.structuresAt(new ChunkPos(0, 0), List.of(VILLAGE));

    assertThat(FirstVisits.record(profile, bench.player, List.of())).isEqualTo(FirstVisits.Visit.BIOME);
    assertThat(FirstVisits.record(profile, bench.player, List.of(VILLAGE))).isEqualTo(FirstVisits.Visit.STRUCTURE);
    subscription.cancel();
    Id biome = bench.world.blockAt(bench.player.location()).biome();

    assertThat(visits).containsExactly(VILLAGE);
    assertThat(FirstVisits.biomeCount(profile)).isEqualTo(1);
    assertThat(FirstVisits.biomeLogged(profile, biome)).isTrue();
    assertThat(DiscoveryTrailblazer.biomeCount(bench.player)).isEqualTo(1);
    assertThat(DiscoveryTrailblazer.logged(bench.player, biome)).isTrue();
    assertThat(DiscoveryTrailblazer.logged(bench.player, VILLAGE.structure())).isTrue();
    assertThat(DiscoveryTrailblazer.logged(bench.player, Id.minecraft("stronghold"))).isFalse();
  }

  @Test
  void heroDiscountIsPublicAndNeverBelowOne() {
    assertThat(DiscoveryVillagerAtt.heroDiscount(1, 0)).isEqualTo(1);
    assertThat(DiscoveryVillagerAtt.heroDiscount(20, 0)).isEqualTo(6);
  }

  @Test
  void theCartographerPulseRemembersItsLastFind() {
    DiscoveryCartographerPulse pulse = learn(DiscoveryCartographerPulse.class, 1);
    assertThat(pulse.lastFind(bench.player.uuid())).isNull();
    Loc village = new Loc(bench.world, 40D, SignatureBench.Y, 40D);
    for (Id type : DiscoveryCartographerPulse.SEARCHED_TYPES) {
      bench.world.nearestStructure(type, village);
    }
    bench.player.holding(new FakeItem(Id.minecraft("compass"), 1));
    bench.player.setSneaking(true);
    bench.adapt.post(new art.arcane.adapt.platform.event.player.PlayerInteractEvent(bench.player,
        art.arcane.adapt.platform.event.player.InteractAction.RIGHT_CLICK_AIR, art.arcane.adapt.platform.entity.Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, art.arcane.adapt.platform.event.player.UseResult.DENY,
        art.arcane.adapt.platform.event.player.UseResult.DEFAULT));

    assertThat(pulse.lastFind(bench.player.uuid())).isNotNull();
    bench.adapt.post(new PlayerQuitEvent(bench.player));
    assertThat(pulse.lastFind(bench.player.uuid())).isNull();
  }

  @Test
  void findsSayTheirKindAndNoveltyListenersHearTheXp() {
    SkillDiscovery skill = (SkillDiscovery) bench.registry.getSkill("discovery");
    List<DiscoveryFindEvent> finds = new ArrayList<>();
    bench.adapt.bus().register(new Object(), DiscoveryFindEvent.class, finds::add);
    List<Double> novelty = new ArrayList<>();
    Subscription subscription = SkillDiscovery.onNoveltyXp((PlayerRef player, Double amount) -> novelty.add(amount));

    assertThat(skill.seeBiome(bench.player, Id.minecraft("badlands"))).isTrue();
    subscription.cancel();

    assertThat(finds).anySatisfy((DiscoveryFindEvent find) -> {
      assertThat(find.kind()).isEqualTo(DiscoveryKind.BIOME);
      assertThat(find.chunk()).isFalse();
    });
    assertThat(novelty).singleElement().satisfies((Double amount) -> assertThat(amount).isPositive());
    assertThat(new DiscoveryFindEvent(bench.player, bench.player.location(), null).chunk()).isTrue();
  }

  @Test
  void naturalSpawnGearIsFoundAndSpawnerGearIsNot() {
    FakeLiving natural = bench.world.add(new FakeLiving(ZOMBIE, new Loc(bench.world, 3D, SignatureBench.Y, 3D)));
    natural.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_sword", 250));
    natural.setEquipment(EquipmentSlot.HEAD, FakeItem.of("carved_pumpkin"));
    FakeLiving caged = bench.world.add(new FakeLiving(ZOMBIE, new Loc(bench.world, 5D, SignatureBench.Y, 5D)));
    caged.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_sword", 250));

    bench.adapt.post(new CreatureSpawnEvent(natural, natural.location(), CreatureSpawnEvent.Reason.NATURAL));
    bench.adapt.post(new CreatureSpawnEvent(caged, caged.location(), CreatureSpawnEvent.Reason.SPAWNER));

    assertThat(FoundGear.isFound(natural.equipment(EquipmentSlot.MAIN_HAND))).isTrue();
    assertThat(FoundGear.isFound(natural.equipment(EquipmentSlot.HEAD))).isFalse();
    assertThat(FoundGear.isFound(caged.equipment(EquipmentSlot.MAIN_HAND))).isFalse();
    FakeItem chestLoot = FakeItem.tool("golden_axe", 32);
    FoundGear.mark(chestLoot);
    assertThat(FoundGear.isFound(chestLoot)).isTrue();
  }

  @Test
  void gearRolledInALootChestIsFound() {
    FakeItem sword = FakeItem.tool("iron_sword", 250);
    FakeItem bread = FakeItem.of("bread");
    PlayerLootGenerateEvent roll = new PlayerLootGenerateEvent(bench.player,
        new Loc(bench.world, 2D, SignatureBench.Y, 2D));
    roll.setLoot(null, List.of(sword, bread));

    bench.adapt.post(roll);

    assertThat(FoundGear.isFound(roll.loot().get(0))).isTrue();
    assertThat(FoundGear.isFound(roll.loot().get(1))).isFalse();
    assertThat(FoundGear.isFound(FakeItem.tool("iron_sword", 250))).isFalse();
  }

  @Test
  void aHeldLookBecomesAReadThatExpires() {
    LivingRef zombie = bench.world.add(new FakeLiving(ZOMBIE, new Loc(bench.world, 0.5D, SignatureBench.Y, 4D)));
    long now = AdaptApi.clock().millis();

    InsightReads.observe(bench.player, zombie, now - 1000L, 500L);
    assertThat(InsightReads.readWithin(bench.player, zombie, 10_000L)).isFalse();
    InsightReads.observe(bench.player, zombie, now - 400L, 500L);

    assertThat(InsightReads.readWithin(bench.player, zombie, 10_000L)).isTrue();
    assertThat(InsightReads.readWithin(bench.player, zombie, 100L)).isFalse();
    assertThat(InsightReads.recent(bench.player, 10_000L)).containsExactly(zombie);
    InsightReads.forget(bench.player.uuid());
    assertThat(InsightReads.recent(bench.player, 10_000L)).isEmpty();
  }

  @Test
  void lookingAwayStartsTheReadOver() {
    LivingRef zombie = bench.world.add(new FakeLiving(ZOMBIE, new Loc(bench.world, 0.5D, SignatureBench.Y, 4D)));
    long now = AdaptApi.clock().millis();

    InsightReads.observe(bench.player, zombie, now - 1000L, 500L);
    InsightReads.observe(bench.player, null, now - 800L, 500L);
    InsightReads.observe(bench.player, zombie, now - 600L, 500L);

    assertThat(InsightReads.readWithin(bench.player, zombie, 10_000L)).isFalse();
  }

  @Test
  void insightExtraLinesComeFromEveryProvider() {
    LivingRef zombie = bench.world.add(new FakeLiving(ZOMBIE, new Loc(bench.world, 0.5D, SignatureBench.Y, 4D)));
    Subscription subscription = InsightReadout.extraLines((PlayerRef viewer, LivingRef target) -> List.of(Text.literal("bank")));

    assertThat(InsightReadout.linesFor(bench.player, zombie)).extracting(Text::resolve).containsExactly("bank");
    subscription.cancel();
    assertThat(InsightReadout.linesFor(bench.player, zombie)).isEmpty();
  }

  @Test
  void aPointScanFindsBlockEntitiesAroundTheCenterNearestFirst() {
    bench.world.set(new BlockPos(6, SignatureBench.Y, 0), FakeBlockState.of("barrel"));
    bench.world.set(new BlockPos(2, SignatureBench.Y, 0), FakeBlockState.of("chest"));
    bench.world.set(new BlockPos(40, SignatureBench.Y, 0), FakeBlockState.of("chest"));
    Loc center = new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D);

    List<BlockRef> found = KeenEyeScan.scanAround(bench.player, center, 16D, 8, (BlockRef block) -> true);

    assertThat(found).extracting(BlockRef::x).containsExactly(2, 6);
    assertThat(KeenEyeScan.scanAround(bench.player, center, 16D, 1, (BlockRef block) -> true)).hasSize(1);
  }

  @Test
  void experimentalResistanceTellsSavesAndTakesCostSourcesAndOverrides() {
    DiscoveryXpResist resist = learn(DiscoveryXpResist.class, 1);
    List<DiscoveryXpResist.ResistSave> saves = new ArrayList<>();
    Subscription listener = DiscoveryXpResist.onSave(saves::add);
    Subscription source = DiscoveryXpResist.registerCostSource((PlayerRef player, int levels) -> {
      DiscoveryXpResist.override(player, 0.9D, 1000L);
      return true;
    });
    FakeLiving zombie = bench.world.add(new FakeLiving(ZOMBIE, new Loc(bench.world, 1D, SignatureBench.Y, 1D)));
    bench.player.setLevel(0);
    bench.player.setHealth(10D);

    EntityDamageEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));
    source.cancel();
    listener.cancel();

    assertThat(hit.damage()).isCloseTo(1D, org.assertj.core.data.Offset.offset(1.0E-6D));
    assertThat(saves).singleElement().satisfies((DiscoveryXpResist.ResistSave save) -> {
      assertThat(save.levelsSpent()).isZero();
      assertThat(save.attacker()).isSameAs(zombie);
      assertThat(save.damageBefore()).isEqualTo(10D);
    });
    resist.clearCooldown(bench.player.uuid());
    bench.player.setLevel(50);
    EntityDamageEvent again = bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.VOID, Id.minecraft("out_of_world"),
        10D, FinalDamage.IDENTITY));
    assertThat(again.damage()).isLessThan(10D);
  }

  @Test
  void sixthSenseLooksUpFromAnyPointAndReportsTheNearest() {
    DiscoverySixthSense sense = learn(DiscoverySixthSense.class, 1);
    ChunkStructures structures = mock(ChunkStructures.class);
    GeneratedStructure village = new GeneratedStructure(Id.minecraft("village_plains"), DiscoveryStructures.JIGSAW,
        new Box(24D, 50D, 24D, 40D, 80D, 40D));
    when(structures.starts()).thenReturn(List.of(village));
    when(structures.references()).thenReturn(List.of());
    bench.world.generated(new ChunkPos(2, 2), CompletableFuture.completedFuture(structures));
    Loc origin = new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D);
    List<StructureSense.Sensed> sensed = new ArrayList<>();
    AtomicReference<DiscoverySixthSense.LocatedStructure> nearest = new AtomicReference<>();
    List<List<GeneratedStructure>> near = new ArrayList<>();

    assertThat(sense.sense(bench.player, origin, 64D, sensed::add)).isTrue();
    sense.nearestStructure(bench.player, origin, nearest::set);
    GeneratedStructureSearch.near(bench.player, 64, near::add);
    for (int tick = 0; tick < 200 && (nearest.get() == null || near.isEmpty()); tick++) {
      sense.onTick();
    }

    assertThat(sensed).extracting(StructureSense.Sensed::structure).contains(village.structure());
    assertThat(nearest.get()).isNotNull();
    assertThat(nearest.get().structure()).isEqualTo(village.structure());
    assertThat(near).singleElement().satisfies((List<GeneratedStructure> found) -> assertThat(found).containsExactly(village));
    assertThat(sense.target(bench.player)).isNotNull();
    assertThat(sense.target(bench.player).x()).isEqualTo(32D);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    for (Adaptation<?> adaptation : bench.registry.getSkill("discovery").getAdaptations()) {
      if (type.isInstance(adaptation)) {
        bench.profile.getData().getSkillLine("discovery").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No " + type.getSimpleName());
  }
}
