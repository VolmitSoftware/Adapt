package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BrewingStartEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeBrewingStand;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Brewing, third ability: Distillery Row brews a whole row of stands from one ingredient. */
class DistilleryRowTest {
  private static final int Y = SignatureBench.Y;
  private static final int Z = 10;
  private static final Id GHAST_TEAR = Id.minecraft("ghast_tear");
  private static final int FUEL = 7;

  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "brewing", SkillBrewing.class);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  private DistilleryRow learn(int level) {
    return rig.learn(AbilitySlot.THIRD, level, DistilleryRow.class);
  }

  /** A stand at {@code x} along the row line, owned by {@code owner}, with three bottles and some fuel. */
  private FakeBrewingStand stand(int x, UUID owner, boolean bottled) {
    rig.bench.world.set(new BlockPos(x, Y, Z), FakeBlockState.of("brewing_stand"));
    BlockRef block = rig.bench.world.blockAt(x, Y, Z);
    BlockOwners.setOwner(block, owner);
    FakeBrewingStand stand = rig.bench.world.brewingStand(block.pos());
    for (int slot = 0; slot < 3 && bottled; slot++) {
      stand.setBottle(slot, FakeItem.of("potion"));
    }
    stand.setFuelLevel(FUEL);
    return stand;
  }

  /** A row of {@code count} stands two blocks apart, the source first. */
  private List<FakeBrewingStand> row(int count) {
    List<FakeBrewingStand> stands = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      stands.add(stand(i * 2, rig.bench.player.uuid(), true));
    }
    return stands;
  }

  /** The source gets a ghast tear and the platform announces the brew start, as Paper does. */
  private void startBrew(FakeBrewingStand source) {
    source.setIngredient(new FakeItem(GHAST_TEAR, 3));
    rig.bench.adapt.post(new BrewingStartEvent(source.block(), 400));
    source.setFuelLevel(source.fuelLevel() - 1);
    source.setBrewingTime(400);
  }

  /** Vanilla's next tick for a stand holding a brewable ingredient and fuel: it starts and burns a charge. */
  private static void vanillaStart(FakeBrewingStand stand) {
    if (!stand.ingredient().isEmpty() && stand.fuelLevel() > 0) {
      stand.setBrewingTime(400);
      stand.setFuelLevel(stand.fuelLevel() - 1);
    }
  }

  /** Vanilla finishes a brew: the ingredient is used up and the bottles turn. */
  private static void vanillaFinish(FakeBrewingStand stand) {
    stand.setBrewingTime(0);
    ItemRefs.shrink(stand);
    for (int slot = 0; slot < 3; slot++) {
      if (!stand.bottle(slot).isEmpty()) {
        stand.setBottle(slot, FakeItem.of("splash_potion"));
      }
    }
  }

  private static boolean shared(FakeBrewingStand stand) {
    return GHAST_TEAR.equals(stand.ingredient().type()) && stand.ingredient().amount() == 1;
  }

  @Test
  void oneIngredientStartsEveryCompatibleStandInTheRow() {
    learn(1);
    List<FakeBrewingStand> stands = row(4);

    startBrew(stands.get(0));

    for (int i = 1; i < 4; i++) {
      assertThat(shared(stands.get(i))).isTrue();
    }
  }

  @Test
  void ingredientAndFuelAreSpentOnlyInTheSource() {
    learn(1);
    List<FakeBrewingStand> stands = row(4);
    startBrew(stands.get(0));
    for (int i = 1; i < 4; i++) {
      vanillaStart(stands.get(i));
    }

    rig.bench.advance(1);

    for (int i = 1; i < 4; i++) {
      assertThat(stands.get(i).fuelLevel()).isEqualTo(FUEL);
      assertThat(stands.get(i).brewingTime()).isEqualTo(stands.get(0).brewingTime());
    }
    for (FakeBrewingStand stand : stands) {
      vanillaFinish(stand);
    }
    rig.bench.advance(1);

    assertThat(stands.get(0).ingredient().amount()).isEqualTo(2);
    assertThat(stands.get(0).fuelLevel()).isEqualTo(FUEL - 1);
    for (int i = 1; i < 4; i++) {
      assertThat(stands.get(i).ingredient().isEmpty()).isTrue();
      assertThat(stands.get(i).bottle(0).type()).isEqualTo(Id.minecraft("splash_potion"));
    }
  }

  @Test
  void theRowSizeIsCappedByLevel() {
    learn(1);
    List<FakeBrewingStand> stands = row(6);

    startBrew(stands.get(0));

    assertThat(stands.stream().filter(DistilleryRowTest::shared).count()).isEqualTo(3);
  }

  @Test
  void aHigherLevelLengthensTheRow() {
    learn(2);
    List<FakeBrewingStand> stands = row(7);

    startBrew(stands.get(0));

    assertThat(stands.stream().filter(DistilleryRowTest::shared).count()).isEqualTo(5);
  }

  @Test
  void anotherPlayersStandNeverJoinsTheRow() {
    learn(3);
    FakeBrewingStand source = stand(0, rig.bench.player.uuid(), true);
    FakeBrewingStand theirs = stand(2, UUID.randomUUID(), true);
    FakeBrewingStand beyond = stand(4, rig.bench.player.uuid(), true);

    startBrew(source);

    assertThat(theirs.ingredient().isEmpty()).isTrue();
    assertThat(beyond.ingredient().isEmpty()).isTrue();
  }

  @Test
  void standsWithoutCompatibleBottlesAreSkipped() {
    learn(1);
    FakeBrewingStand source = stand(0, rig.bench.player.uuid(), true);
    FakeBrewingStand empty = stand(2, rig.bench.player.uuid(), false);
    FakeBrewingStand wrong = stand(4, rig.bench.player.uuid(), true);
    wrong.setFuelLevel(0);

    startBrew(source);
    assertThat(empty.ingredient().isEmpty()).isTrue();
    assertThat(shared(wrong)).isTrue();

    rig.bench.advance(5);

    assertThat(wrong.ingredient().isEmpty()).isTrue();
    assertThat(wrong.fuelLevel()).isZero();
  }

  @Test
  void extraStandsPayNoBrewingXp() {
    learn(1);
    List<FakeBrewingStand> stands = row(4);
    double before = rig.bench.profile.getData().getSkillLine("brewing").getXp();

    startBrew(stands.get(0));
    for (FakeBrewingStand stand : stands) {
      vanillaStart(stand);
    }
    rig.bench.advance(1);
    for (FakeBrewingStand stand : stands) {
      vanillaFinish(stand);
    }
    rig.bench.advance(1);

    assertThat(rig.bench.profile.getData().getSkillLine("brewing").getXp()).isEqualTo(before);
  }

  @Test
  void breakingAStandMidBrewStopsOnlyThatStand() {
    learn(1);
    List<FakeBrewingStand> stands = row(4);
    startBrew(stands.get(0));
    for (int i = 1; i < 4; i++) {
      vanillaStart(stands.get(i));
    }
    rig.bench.advance(1);

    rig.bench.adapt.post(new BlockBreakEvent(rig.bench.player, stands.get(2).block(), true, 0));
    rig.bench.advance(1);

    assertThat(stands.get(2).ingredient().isEmpty()).isTrue();
    assertThat(shared(stands.get(1))).isTrue();
    assertThat(shared(stands.get(3))).isTrue();
    assertThat(stands.get(1).brewingTime()).isPositive();
  }

  @Test
  void theSharedIngredientCannotBeTakenOut() {
    learn(1);
    List<FakeBrewingStand> stands = row(2);
    startBrew(stands.get(0));
    rig.bench.player.openContainer(stands.get(1).block());

    InventoryClickEvent take = rig.bench.adapt.post(new InventoryClickEvent(rig.bench.player, InventoryKind.BREWING,
        InventoryKind.BREWING, 3, 3, SlotKind.CONTAINER, ClickKind.LEFT, InventoryAction.PICKUP_ALL, -1,
        stands.get(1).ingredient(), FakeItem.empty()));

    assertThat(take.isCancelled()).isTrue();
  }

  @Test
  void withoutAStartEventThePollFindsTheBrew() {
    DistilleryRow distillery = learn(1);
    List<FakeBrewingStand> stands = row(3);
    rig.bench.player.openContainer(stands.get(0).block());
    rig.place(0, Y, Z, "brewing_stand");
    BlockOwners.setOwner(stands.get(0).block(), rig.bench.player.uuid());
    stands.get(0).setIngredient(new FakeItem(GHAST_TEAR, 1));
    stands.get(0).setBrewingTime(380);

    distillery.onTick();
    rig.bench.advance(1);

    assertThat(shared(stands.get(1))).isTrue();
    assertThat(shared(stands.get(2))).isTrue();
  }

  /** Vanilla's use of one ingredient. */
  private static final class ItemRefs {
    static void shrink(FakeBrewingStand stand) {
      if (stand.ingredient().isEmpty()) {
        return;
      }
      int left = stand.ingredient().amount() - 1;
      stand.setIngredient(left <= 0 ? FakeItem.empty() : stand.ingredient().copyWithAmount(left));
    }
  }
}
