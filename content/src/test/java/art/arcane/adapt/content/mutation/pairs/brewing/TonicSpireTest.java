package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBrewingStand;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Architect, third ability: Tonic Spire radiates the potions in a framed brewing stand you own. */
class TonicSpireTest {
  private static final int STAND_X = 2;
  private static final int STAND_Y = SignatureBench.Y;
  private static final int STAND_Z = 0;

  @TempDir
  Path data;

  private SignatureBench bench;
  private BlockRef block;
  private FakeBrewingStand stand;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillArchitect.class));
    BrewTestKit.registries(bench.platform);
    bench.world.set(STAND_X, STAND_Y, STAND_Z, "brewing_stand");
    block = bench.world.blockAt(STAND_X, STAND_Y, STAND_Z);
    stand = bench.world.brewingStand(block.pos());
    BlockOwners.setOwner(block, bench.player.uuid());
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private TonicSpire spire(int level) {
    bench.ability("brewing", "architect", AbilitySlot.THIRD, level);
    return bench.handler("brewing", "architect", AbilitySlot.THIRD, TonicSpire.class);
  }

  /** Lays the frame's first {@code tiers} layers of full blocks under the stand. */
  private void frame(int tiers) {
    for (int layer = 1; layer <= tiers; layer++) {
      for (int dx = -layer; dx <= layer; dx++) {
        for (int dz = -layer; dz <= layer; dz++) {
          bench.world.set(STAND_X + dx, STAND_Y - layer, STAND_Z + dz, "stone");
        }
      }
    }
  }

  private ItemRef bottle(EffectInstance effect) {
    return BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, effect);
  }

  private void load() {
    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.LOAD, false));
  }

  private void pulse(TonicSpire spire) {
    spire.onTick();
    bench.advance(1);
  }

  private void standAt(double distance) {
    bench.player.moveTo(new Loc(bench.world, STAND_X + 0.5D + distance, STAND_Y, STAND_Z + 0.5D));
  }

  @Test
  void aStandOnAFrameGivesItsBottlesEffectsToTheOwner() {
    TonicSpire spire = spire(1);
    frame(1);
    stand.setBottle(0, bottle(EffectInstance.of(BrewTestKit.HASTE, 600, 1)));
    stand.setBottle(1, bottle(EffectInstance.of(BrewTestKit.RESISTANCE, 600, 0)));
    List<?> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.TONIC_SPIRE);
    load();

    pulse(spire);

    assertThat(bench.player.effect(BrewTestKit.HASTE).amplifier()).isEqualTo(1);
    assertThat(bench.player.effect(BrewTestKit.HASTE).durationTicks()).isEqualTo(120);
    assertThat(bench.player.hasEffect(BrewTestKit.RESISTANCE)).isTrue();
    assertThat(cues).hasSize(1);
  }

  @Test
  void aStandWithNoFrameDoesNothing() {
    TonicSpire spire = spire(3);
    stand.setBottle(0, bottle(EffectInstance.of(BrewTestKit.HASTE, 600, 0)));
    load();

    pulse(spire);

    assertThat(bench.player.hasEffect(BrewTestKit.HASTE)).isFalse();
  }

  @Test
  void reachFollowsTheFrameTierCappedByTheLevel() {
    assertThat(TonicSpire.tier(block)).isZero();
    frame(2);
    assertThat(TonicSpire.tier(block)).isEqualTo(2);
    stand.setBottle(0, bottle(EffectInstance.of(BrewTestKit.HASTE, 600, 0)));
    standAt(15D);

    TonicSpire low = spire(1);
    load();
    pulse(low);
    assertThat(bench.player.hasEffect(BrewTestKit.HASTE)).isFalse();

    bench.kit.learn("brewing", "architect", AbilitySlot.THIRD, 2);
    pulse(low);
    assertThat(bench.player.hasEffect(BrewTestKit.HASTE)).isTrue();
  }

  @Test
  void anIngredientInTheSlotStopsTheSpire() {
    TonicSpire spire = spire(1);
    frame(1);
    stand.setBottle(0, bottle(EffectInstance.of(BrewTestKit.HASTE, 600, 0)));
    stand.setIngredient(FakeItem.of("nether_wart"));
    load();

    pulse(spire);

    assertThat(bench.player.hasEffect(BrewTestKit.HASTE)).isFalse();
  }

  @Test
  void eachBottleEmptiesAfterItsFeedTime() {
    TonicSpire spire = spire(1);
    frame(1);
    stand.setBottle(0, bottle(EffectInstance.of(BrewTestKit.HASTE, 600, 0)));
    load();
    int pulses = 10 * 1200 / 80;

    for (int round = 0; round < pulses - 1; round++) {
      pulse(spire);
    }
    assertThat(stand.bottle(0).type()).isEqualTo(Id.minecraft("potion"));
    assertThat(TonicSpire.feedLeft(stand, 0)).isEqualTo(80);

    pulse(spire);

    assertThat(stand.bottle(0).type()).isEqualTo(Id.minecraft("glass_bottle"));
  }

  @Test
  void aHarmfulBottleReachesMonstersButNeverPlayersOrPets() {
    TonicSpire spire = spire(1);
    frame(1);
    stand.setBottle(0, bottle(EffectInstance.of(BrewTestKit.POISON, 600, 0)));
    FakeLiving zombie = MutationKit.zombie(bench.world, STAND_X + 4.5D, STAND_Y, 0.5D);
    FakeLiving wolf = BrewTestKit.pet(bench, STAND_X + 3.5D);
    load();

    pulse(spire);

    assertThat(zombie.hasEffect(BrewTestKit.POISON)).isTrue();
    assertThat(bench.player.hasEffect(BrewTestKit.POISON)).isFalse();
    assertThat(wolf.hasEffect(BrewTestKit.POISON)).isFalse();
  }

  @Test
  void helpfulBottlesReachTheOwnersPetsButNotMonsters() {
    TonicSpire spire = spire(1);
    frame(1);
    stand.setBottle(0, bottle(EffectInstance.of(BrewTestKit.REGENERATION, 600, 0)));
    FakeLiving zombie = MutationKit.zombie(bench.world, STAND_X + 4.5D, STAND_Y, 0.5D);
    FakeLiving wolf = BrewTestKit.pet(bench, STAND_X + 3.5D);
    load();

    pulse(spire);

    assertThat(wolf.hasEffect(BrewTestKit.REGENERATION)).isTrue();
    assertThat(zombie.hasEffect(BrewTestKit.REGENERATION)).isFalse();
  }

  @Test
  void theOwnerGoingOfflineStopsTheSpire() {
    TonicSpire spire = spire(1);
    frame(1);
    stand.setBottle(0, bottle(EffectInstance.of(BrewTestKit.HASTE, 600, 0)));
    load();
    bench.player.setOnline(false);

    pulse(spire);

    assertThat(bench.player.hasEffect(BrewTestKit.HASTE)).isFalse();
    assertThat(TonicSpire.feedLeft(stand, 0)).isNull();
  }

  @Test
  void spireEffectsDoNotCountAsRunningBrews() {
    TonicSpire spire = spire(1);
    frame(1);
    stand.setBottle(0, bottle(EffectInstance.of(BrewTestKit.HASTE, 600, 0)));
    load();

    pulse(spire);

    assertThat(bench.player.hasEffect(BrewTestKit.HASTE)).isTrue();
    assertThat(Brews.runningBrews(bench.player)).isEmpty();
  }

  @Test
  void breakingAFrameBlockEndsTheSpire() {
    TonicSpire spire = spire(1);
    frame(1);
    stand.setBottle(0, bottle(EffectInstance.of(BrewTestKit.HASTE, 600, 0)));
    load();
    pulse(spire);
    bench.player.removeEffect(BrewTestKit.HASTE);

    BlockRef corner = bench.world.blockAt(STAND_X + 1, STAND_Y - 1, STAND_Z + 1);
    bench.adapt.post(new BlockBreakEvent(bench.player, corner, true, 0));
    bench.world.set(corner.x(), corner.y(), corner.z(), "air");
    pulse(spire);

    assertThat(bench.player.hasEffect(BrewTestKit.HASTE)).isFalse();
  }

  @Test
  void aStandSomeoneElseOwnsIsNotYourSpire() {
    TonicSpire spire = spire(1);
    frame(1);
    stand.setBottle(0, bottle(EffectInstance.of(BrewTestKit.HASTE, 600, 0)));
    BlockOwners.setOwner(block, java.util.UUID.randomUUID());
    load();

    pulse(spire);

    assertThat(bench.player.hasEffect(BrewTestKit.HASTE)).isFalse();
  }
}
