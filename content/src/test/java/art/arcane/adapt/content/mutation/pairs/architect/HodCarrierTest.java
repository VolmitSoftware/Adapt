package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.RecordingFx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Taming, first ability: Hod Carrier restocks your hand from your pack animal's chest. */
class HodCarrierTest {
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");

  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "taming", SkillTaming.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  private RigMob packAnimal(String type, double z, UUID owner) {
    RigMob animal = new RigMob(Id.minecraft(type), new Loc(rig.bench.world, 0.5D, SignatureBench.Y, z));
    animal.trait(EntityTrait.TAMEABLE);
    animal.setTameOwner(owner);
    return rig.bench.world.add(animal);
  }

  private FakeContainer pack(RigMob animal, String type, int amount) {
    FakeContainer pack = new FakeContainer(15);
    FakeItem stack = FakeItem.of(type);
    stack.setAmount(amount);
    pack.setItem(0, stack);
    rig.bench.platform.host().animals().setPack(animal, pack);
    return pack;
  }

  private static int count(FakeContainer pack, Id type) {
    int count = 0;
    for (int slot = 0; slot < pack.size(); slot++) {
      ItemRef item = pack.item(slot);
      if (item != null && !item.isEmpty() && type.equals(item.type())) {
        count += item.amount();
      }
    }
    return count;
  }

  private void placeLast() {
    rig.bench.player.holding(FakeItem.empty());
    rig.place(1, SignatureBench.Y, 0, "cobblestone");
  }

  private ItemRef hand() {
    return rig.bench.player.inventory().mainHand();
  }

  @Test
  void placingYourLastBlockRestocksTheHandFromYourChestedDonkey() {
    rig.learn(AbilitySlot.FIRST, 1, HodCarrier.class);
    FakeContainer pack = pack(packAnimal("donkey", 6.5D, rig.bench.player.uuid()), "cobblestone", 40);

    placeLast();
    rig.bench.advance(6);

    assertThat(hand().type()).isEqualTo(COBBLESTONE);
    assertThat(hand().amount()).isEqualTo(16);
    assertThat(count(pack, COBBLESTONE)).isEqualTo(24);
  }

  @Test
  void noSupplyLineIsNeeded() {
    rig.learn(AbilitySlot.FIRST, 3, HodCarrier.class);
    pack(packAnimal("llama", 6.5D, rig.bench.player.uuid()), "cobblestone", 10);

    placeLast();
    rig.bench.advance(6);

    assertThat(hand().amount()).isEqualTo(10);
  }

  @Test
  void aPackOfOtherBlocksGivesNothing() {
    rig.learn(AbilitySlot.FIRST, 3, HodCarrier.class);
    FakeContainer pack = pack(packAnimal("donkey", 6.5D, rig.bench.player.uuid()), "oak_planks", 64);

    placeLast();
    rig.bench.advance(6);

    assertThat(hand() == null || hand().isEmpty()).isTrue();
    assertThat(count(pack, Id.minecraft("oak_planks"))).isEqualTo(64);
  }

  @Test
  void aDonkeyWithoutAChestGivesNothing() {
    rig.learn(AbilitySlot.FIRST, 3, HodCarrier.class);
    packAnimal("donkey", 6.5D, rig.bench.player.uuid());

    placeLast();
    rig.bench.advance(6);

    assertThat(hand() == null || hand().isEmpty()).isTrue();
  }

  @Test
  void anotherPlayersChestedDonkeyIsNotUsed() {
    rig.learn(AbilitySlot.FIRST, 3, HodCarrier.class);
    FakeContainer pack = pack(packAnimal("donkey", 6.5D, UUID.randomUUID()), "cobblestone", 40);

    placeLast();
    rig.bench.advance(6);

    assertThat(count(pack, COBBLESTONE)).isEqualTo(40);
  }

  @Test
  void aHandSupplyLineAlreadyRefilledLeavesThePackAlone() {
    rig.learn(AbilitySlot.FIRST, 3, HodCarrier.class);
    FakeContainer pack = pack(packAnimal("donkey", 6.5D, rig.bench.player.uuid()), "cobblestone", 40);

    placeLast();
    FakeItem refilled = FakeItem.of("cobblestone");
    refilled.setAmount(20);
    rig.bench.player.holding(refilled);
    rig.bench.advance(6);

    assertThat(count(pack, COBBLESTONE)).isEqualTo(40);
    assertThat(hand().amount()).isEqualTo(20);
  }

  @Test
  void aRestockIsCappedByLevelAndStackRoom() {
    rig.learn(AbilitySlot.FIRST, 3, HodCarrier.class);
    FakeContainer pack = pack(packAnimal("donkey", 6.5D, rig.bench.player.uuid()), "cobblestone", 64);
    pack.setItem(1, FakeItem.of("cobblestone").copyWithAmount(64));

    placeLast();
    rig.bench.advance(6);

    assertThat(hand().amount()).isEqualTo(64);
    assertThat(count(pack, COBBLESTONE)).isEqualTo(64);
  }

  @Test
  void aLlamaBeyondTheLevelReachIsNotUsed() {
    rig.learn(AbilitySlot.FIRST, 1, HodCarrier.class);
    FakeContainer pack = pack(packAnimal("llama", 12.5D, rig.bench.player.uuid()), "cobblestone", 40);

    placeLast();
    rig.bench.advance(6);

    assertThat(count(pack, COBBLESTONE)).isEqualTo(40);
  }

  @Test
  void blocksLeftInYourHandTouchNothing() {
    rig.learn(AbilitySlot.FIRST, 3, HodCarrier.class);
    FakeContainer pack = pack(packAnimal("donkey", 6.5D, rig.bench.player.uuid()), "cobblestone", 40);
    FakeItem stack = FakeItem.of("cobblestone");
    stack.setAmount(10);
    rig.bench.player.holding(stack);

    rig.bench.adapt.post(new BlockPlaceEvent(rig.bench.player,
        rig.block(1, SignatureBench.Y, 0, "cobblestone"), FakeBlockState.of("air"),
        rig.bench.world.blockAt(1, SignatureBench.Y - 1, 0), stack, Hand.MAIN_HAND));
    rig.bench.advance(6);

    assertThat(count(pack, COBBLESTONE)).isEqualTo(40);
  }

  @Test
  void theRestockShowsNoVillagerSparklesAndNoHorseSounds() {
    rig.learn(AbilitySlot.FIRST, 1, HodCarrier.class);
    pack(packAnimal("mule", 6.5D, rig.bench.player.uuid()), "cobblestone", 40);
    rig.bench.platform.fx().clear();

    placeLast();
    rig.bench.advance(6);

    assertThat(hand().amount()).isEqualTo(16);
    assertThat(rig.bench.platform.fx().particles())
        .noneMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("happy_villager")));
    assertThat(rig.bench.player.heardSounds()).noneMatch((Id sound) -> sound.path().startsWith("entity.horse."));
  }

  @Test
  void eachPackAnimalCallsWithItsOwnVoice() {
    assertThat(HodCarrier.voice(Id.minecraft("trader_llama"))).isEqualTo(Id.minecraft("entity.llama.ambient"));
    assertThat(HodCarrier.voice(Id.minecraft("llama"))).isEqualTo(Id.minecraft("entity.llama.ambient"));
    assertThat(HodCarrier.voice(Id.minecraft("mule"))).isEqualTo(Id.minecraft("entity.mule.ambient"));
    assertThat(HodCarrier.voice(Id.minecraft("donkey"))).isEqualTo(Id.minecraft("entity.donkey.ambient"));
  }

  @Test
  void aFewOfTheMovedBlocksFlyOverATickABlock() {
    assertThat(HodCarrier.flown(1)).isEqualTo(1);
    assertThat(HodCarrier.flown(16)).isEqualTo(1);
    assertThat(HodCarrier.flown(17)).isEqualTo(2);
    assertThat(HodCarrier.flown(64)).isEqualTo(4);
    assertThat(HodCarrier.flown(200)).isEqualTo(4);
    assertThat(HodCarrier.travel(3D)).isEqualTo(8);
    assertThat(HodCarrier.travel(12.4D)).isEqualTo(12);
    assertThat(HodCarrier.travel(40D)).isEqualTo(20);
  }
}
