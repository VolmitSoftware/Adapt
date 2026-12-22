package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFindEvent;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.rift.upgraded.Voidborn;
import art.arcane.adapt.content.mutation.pairs.rift.RiftSaveReactions;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Discovery leading Rift, third ability: Atlas Recall sends a Void Skin save that would land among a monster pack, or at
 * world spawn, to the nearest structure spot the player has charted. Omniscience is never learned here.
 */
class AtlasRecallTest {
  private static final int FLOOR = 14;
  private static final double CHARTED_X = 100.5D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    // A save leaves the player in another region, so shutdown cleanup aimed at them is refused instead of left waiting.
    bench.platform.scheduler().setRejectEntityTasks(true);
    bench.close();
  }

  @Test
  void aBookChartsAnExploredStructureAndPointsHomeFromOutside() {
    learn(2);
    village(6);
    Loc start = bench.player.location();
    bench.player.moveTo(new Loc(bench.world, CHARTED_X, SignatureBench.Y, 0.5D));
    bench.player.setSneaking(true);
    bench.player.holding(FakeItem.of("book"));
    swingBook();
    assertThat(charted()).isNotNull().contains(",100.5,");
    bench.player.moveTo(start);
    bench.player.setCompassTarget(start);
    swingBook();
    assertThat(bench.player.compassTarget().x()).isEqualTo(CHARTED_X);
  }

  @Test
  void aBookCannotCreateARefugeInAnEmptyChunk() {
    learn(3);
    bench.player.setSneaking(true);
    bench.player.holding(FakeItem.of("book"));
    swingBook();
    assertThat(charted()).isNull();
  }

  private void swingBook() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  @Test
  void enteringANewChunkInsideAStructureChartsIt() {
    learn(1);
    village(6);

    chartAt(CHARTED_X);

    assertThat(charted()).isNotNull().contains(",100.5,");
  }

  @Test
  void enteringANewChunkOutsideAStructureChartsNothing() {
    learn(1);

    chartAt(CHARTED_X);

    assertThat(charted()).isNull();
  }

  @Test
  void enteringAStructureChunkInTheAirChartsNothing() {
    learn(1);
    village(6);
    bench.player.setOnGround(false);

    chartAt(CHARTED_X);

    assertThat(charted()).isNull();
  }

  @Test
  void enteringAStructureChunkUnderwaterChartsNothing() {
    learn(1);
    village(6);
    bench.world.set(100, SignatureBench.Y, 0, "water");

    chartAt(CHARTED_X);

    assertThat(charted()).isNull();
  }

  @Test
  void aSwarmKillingBlowSavedByVoidSkinBlinksToTheNearestChartedSpot() {
    learn(1);
    village(6);
    chartAt(CHARTED_X);
    pack(3);

    PlayerTeleportEvent blink = save(zombieHit());

    assertThat(blink.to().x()).isEqualTo(CHARTED_X);
    assertThat(blink.to().y()).isEqualTo(SignatureBench.Y);
  }

  @Test
  void aSingleCreatureKillingBlowKeepsTheLocalHop() {
    learn(1);
    village(6);
    chartAt(CHARTED_X);
    pack(1);

    PlayerTeleportEvent blink = save(zombieHit());

    assertThat(Math.abs(blink.to().x())).isLessThanOrEqualTo(FLOOR + 1D);
  }

  @Test
  void aSaveNearTheBedKeepsTheLocalHop() {
    Loc bed = new Loc(bench.world, 40.5D, SignatureBench.Y, 0.5D);

    assertThat(AtlasRecall.nearHome(bed, new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D), 96D)).isTrue();
    assertThat(AtlasRecall.nearHome(bed, new Loc(bench.world, 200.5D, SignatureBench.Y, 0.5D), 96D)).isFalse();
    assertThat(AtlasRecall.nearHome(null, new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D), 96D)).isFalse();
  }

  @Test
  void aPlayerKillingBlowIsLeftAlone() {
    learn(1);
    village(6);
    chartAt(CHARTED_X);
    pack(3);
    FakePlayer rival = bench.world.add(new FakePlayer("Rival", new Loc(bench.world, 0.5D, SignatureBench.Y, 2.5D)));

    PlayerTeleportEvent blink = save(hitBy(rival));

    assertThat(Math.abs(blink.to().x())).isLessThanOrEqualTo(FLOOR + 1D);
  }

  @Test
  void aPluginTeleportThatIsNotAVoidEscapeIsLeftAlone() {
    learn(1);
    village(6);
    chartAt(CHARTED_X);
    pack(3);
    bench.adapt.post(zombieHit());
    Loc to = new Loc(bench.world, 5.5D, SignatureBench.Y, 0.5D);

    PlayerTeleportEvent blink = bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), to,
        TeleportCause.PLUGIN));

    assertThat(blink.to()).isEqualTo(to);
  }

  @Test
  void aNetherSaveIsLeftAlone() {
    bench.world.environment(Environment.NETHER, 0L);
    learn(1);
    village(6);
    chartAt(CHARTED_X);
    pack(3);

    PlayerTeleportEvent blink = save(zombieHit());

    assertThat(Math.abs(blink.to().x())).isLessThanOrEqualTo(FLOOR + 1D);
  }

  @Test
  void aChartedSpotOutOfReachIsLeftAlone() {
    learn(1);
    village(25);
    chartAt(400.5D);
    pack(3);

    PlayerTeleportEvent blink = save(zombieHit());

    assertThat(Math.abs(blink.to().x())).isLessThanOrEqualTo(FLOOR + 1D);
  }

  @Test
  void aBlockedChartedSpotIsNudgedAfterArrival() {
    learn(1);
    village(6);
    chartAt(CHARTED_X);
    pack(3);
    bench.world.set(100, SignatureBench.Y - 1, 0, "stone");
    bench.world.set(100, SignatureBench.Y, 0, "stone");
    PlayerTeleportEvent blink = save(zombieHit());

    bench.player.moveTo(blink.to());
    bench.advance(2);

    assertThat(bench.player.location().blockX()).isEqualTo(100);
    assertThat(bench.player.location().blockY()).isEqualTo(SignatureBench.Y + 1);
  }

  @Test
  void aSpawnFallbackWithNothingChartedStaysAtSpawn() {
    learn(1);
    Loc spawn = bench.world.spawnLocation();

    PlayerTeleportEvent blink = save(hitBy(null), spawn);

    assertThat(blink.to()).isEqualTo(spawn);
  }

  @Test
  void aSpawnFallbackBlinksToTheNearestChartedSpot() {
    learn(1);
    village(6);
    chartAt(CHARTED_X);

    PlayerTeleportEvent blink = save(hitBy(null), bench.world.spawnLocation());

    assertThat(blink.to().x()).isEqualTo(CHARTED_X);
  }

  @Test
  void theTopLevelReachesFartherStructures() {
    bench.ability("discovery", "rift", AbilitySlot.THIRD, 3);
    AtlasRecall recall = bench.handler("discovery", "rift", AbilitySlot.THIRD, AtlasRecall.class);

    assertThat(recall.reach(3)).isGreaterThan(recall.reach(1));
  }

  @Test
  void aBlinkWithoutALethalHitIsLeftAlone() {
    learn(3);

    PlayerTeleportEvent blink = bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(),
        bench.world.spawnLocation(), TeleportCause.PLUGIN));

    assertThat(blink.to()).isEqualTo(bench.world.spawnLocation());
    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  private void learn(int level) {
    bench.ability("discovery", "rift", AbilitySlot.THIRD, level);
  }

  private String charted() {
    return bench.kit.adaptation("discovery", "rift", AbilitySlot.THIRD).getStorageString(bench.player, "charted", null);
  }

  /** A village whose bounds cover chunk {@code chunkX} along z 0. */
  private void village(int chunkX) {
    bench.world.structuresAt(new ChunkPos(chunkX, 0), List.of(new GeneratedStructure(Id.minecraft("village_plains"),
        Id.minecraft("jigsaw"), new Box(chunkX * 16D, 0D, -16D, chunkX * 16D + 15D, 120D, 16D))));
  }

  /** Stands at {@code x}, reports the chunk as a new find there, and walks back to the start. */
  private void chartAt(double x) {
    Loc start = bench.player.location();
    Loc at = new Loc(bench.world, x, SignatureBench.Y, 0.5D);
    bench.player.moveTo(at);
    bench.adapt.post(new DiscoveryFindEvent(bench.player, at, null));
    bench.player.moveTo(start);
  }

  private void pack(int size) {
    for (int index = 0; index < size; index++) {
      DiscoveryMob.zombie(bench, 3.5D + index, 3.5D);
    }
  }

  private EntityDamageEvent zombieHit() {
    return hitBy(DiscoveryMob.zombie(bench, 1.5D, 1.5D));
  }

  /** A 10 damage hit on a 4 health player, from {@code damager} or from nothing. */
  private EntityDamageEvent hitBy(EntityRef damager) {
    bench.player.setHealth(4D);
    if (damager == null) {
      return new EntityDamageEvent(bench.player, DamageCause.CUSTOM, Id.minecraft("generic"), 10D, FinalDamage.IDENTITY);
    }
    return new EntityDamageByEntityEvent(bench.player, damager, damager, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY);
  }

  /** Learns Voidborn, lays a floor to land on and gives the player one pearl to pay with. */
  private void ready() {
    bench.upgrade("rift", Voidborn.class, 1);
    for (int x = -FLOOR; x <= FLOOR; x++) {
      for (int z = -FLOOR; z <= FLOOR; z++) {
        bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
    bench.player.inventory().addItem(new FakeItem(Id.minecraft("ender_pearl"), 1));
  }

  /**
   * Readies Voidborn, posts {@code hit} and posts the save blink Voidborn makes. The player is placed in another region
   * so the escape's finish waits for the next tick and stays pending, as it does while a server teleport runs.
   */
  private PlayerTeleportEvent save(EntityDamageEvent hit) {
    return save(hit, null);
  }

  /** As {@link #save(EntityDamageEvent)}, with the blink sent to {@code to} instead of where Voidborn put the player. */
  private PlayerTeleportEvent save(EntityDamageEvent hit, Loc to) {
    ready();
    bench.player.setHealth(4D);
    Loc origin = bench.player.location();
    bench.platform.scheduler().foreign(bench.player);
    bench.adapt.post(hit);
    assertThat(bench.adapt.handlerFailures()).isEmpty();
    assertThat(RiftSaveReactions.escaping(bench.player)).isTrue();
    return blink(origin, to == null ? bench.player.location() : to);
  }

  private PlayerTeleportEvent blink(Loc from, Loc to) {
    RiftTeleports.blinking(bench.player, to);
    return bench.adapt.post(new PlayerTeleportEvent(bench.player, from, to, TeleportCause.PLUGIN));
  }
}
