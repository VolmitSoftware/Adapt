package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.adaptation.brewing.upgraded.AlchemistsBandolier;
import art.arcane.adapt.content.adaptation.brewing.upgraded.MasterDistiller;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.ProspectorsCharge;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Brewing, second ability: Blackdamp leaves a hostile-only brew cloud in a charge's blast. */
class BlackdampTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id SPEED = Id.minecraft("speed");
  private static final int CX = 0;
  private static final int CY = 50;
  private static final int CZ = 12;
  private static final int MAX_WAIT = 400;

  @TempDir
  Path data;

  private SignatureBench bench;
  private final List<ProspectorsCharge.Detonation> heard = new ArrayList<>();
  private Subscription listening = Subscription.NONE;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillBrewing.class));
    bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    for (Id effect : List.of(POISON, WEAKNESS, SLOWNESS)) {
      bench.platform.host().effect(effect, EffectCategory.HARMFUL, false);
    }
    PickaxeKit.pickaxe(bench);
    for (int x = -6; x <= 6; x++) {
      for (int y = -6; y <= 6; y++) {
        for (int z = -6; z <= 6; z++) {
          bench.world.set(CX + x, CY + y, CZ + z, "stone");
        }
      }
    }
    listening = ProspectorsCharge.onDetonated(heard::add);
  }

  @AfterEach
  void stop() {
    listening.cancel();
    bench.close();
  }

  private void learn(int level) {
    bench.ability("pickaxe", "brewing", AbilitySlot.SECOND, level);
    PickaxeKit.learn(bench, "pickaxe", Earthshaker.class, 1);
    bench.upgrade("brewing", WitchsShelf.class, 1);
  }

  private ItemRef splash(Id... effects) {
    Potions.Builder builder = Potions.of(Potions.Type.SPLASH);
    for (Id effect : effects) {
      builder.addEffect(EffectInstance.of(effect, 800, 0));
    }
    ItemRef potion = builder.build();
    Brews.stamp(potion, bench.player.uuid());
    return potion;
  }

  private void bandolier(ItemRef... potions) {
    MasterDistiller distiller = bench.upgrade("brewing", MasterDistiller.class, 1);
    AlchemistsBandolier bandolier = (AlchemistsBandolier) distiller.getTools().getFirst();
    AlchemistsBandolier.Data loaded = new AlchemistsBandolier.Data();
    try {
      Field field = AlchemistsBandolier.Data.class.getDeclaredField("potions");
      field.setAccessible(true);
      field.set(loaded, Base64.getEncoder().encodeToString(AdaptApi.platform().host().items().serializeItems(List.of(potions))));
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
    bench.player.inventory().setItem(5, bandolier.create(loaded));
  }

  private BlockRef center() {
    return bench.world.blockAt(CX, CY, CZ);
  }

  private FakeLiving zombie(double dx, double dz) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, CX + 0.5D + dx, CY + 0.5D, CZ + 0.5D + dz));
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.MONSTER);
    return bench.world.add(zombie);
  }

  /** Sets a charge into the centre with the pickaxe in hand and waits for it to go off. */
  private ProspectorsCharge.Detonation blast() {
    assertThat(ProspectorsCharge.current().detonate(bench.player, center(), 0, bench.player.inventory().mainHand())).isTrue();
    for (int tick = 0; tick < MAX_WAIT && heard.isEmpty(); tick++) {
      bench.advance(1);
    }
    assertThat(heard).hasSize(1);
    return heard.getFirst();
  }

  @Test
  void aChargeWithAHarmfulBrewLeavesACloudOfIt() {
    learn(1);
    bandolier(splash(POISON));
    FakeLiving zombie = zombie(1D, 0D);

    blast();

    assertThat(zombie.hasEffect(POISON)).isTrue();
    assertThat(EffectOwners.owner(zombie, POISON)).isEqualTo(bench.player.uuid());
  }

  @Test
  void eachChargeSpendsAQuarterDose() {
    learn(1);
    bandolier(splash(POISON));

    blast();

    ItemRef loaded = AlchemistsBandolier.slots(bench.player, (ItemRef item) -> true, 1).getFirst().potion();
    assertThat(BrewingDoses.opened(loaded)).isTrue();
  }

  @Test
  void theCloudReachesOneBlockPastTheBlast() {
    learn(1);
    bandolier(splash(POISON));
    int radius = blast().radius();
    FakeLiving inside = zombie(radius + 0.6D, 0D);
    FakeLiving outside = zombie(radius + 1.6D, 0D);

    bench.advance(25);

    assertThat(inside.hasEffect(POISON)).isTrue();
    assertThat(outside.hasEffect(POISON)).isFalse();
  }

  @Test
  void theCloudLastsLongerAtHigherLevels() {
    learn(1);
    bandolier(splash(POISON));
    blast();
    bench.advance(130);
    FakeLiving late = zombie(0.5D, 0D);
    bench.advance(10);
    assertThat(late.hasEffect(POISON)).isFalse();
  }

  @Test
  void theSecondLevelCloudStillDosesAfterTheFirstLevelsLife() {
    learn(2);
    bandolier(splash(POISON));
    blast();
    bench.advance(130);
    FakeLiving late = zombie(0.5D, 0D);
    bench.advance(10);
    assertThat(late.hasEffect(POISON)).isTrue();
  }

  @Test
  void theCloudNeverTouchesPlayersPetsOrGolems() {
    learn(3);
    bandolier(splash(POISON));
    FakePlayer rival = bench.platform.player("Rival", CX + 1.5D, CY + 0.5D, CZ + 0.5D);
    FakeLiving wolf = bench.world.add(new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, CX - 0.5D, CY + 0.5D, CZ + 0.5D)));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());
    FakeLiving golem = bench.world.add(new FakeLiving(Id.minecraft("iron_golem"), new Loc(bench.world, CX + 0.5D, CY + 0.5D, CZ + 1.5D)));

    blast();
    bench.advance(25);

    assertThat(rival.hasEffect(POISON)).isFalse();
    assertThat(wolf.hasEffect(POISON)).isFalse();
    assertThat(golem.hasEffect(POISON)).isFalse();
  }

  @Test
  void theSecondLevelSpreadsBothBrewsByVolatileMix() {
    learn(2);
    bandolier(splash(POISON));
    int radius = blast().radius();
    FakeLiving carrier = carrier(radius + 0.5D);
    FakeLiving reached = zombie(radius + 3D, 0D);

    bench.advance(25);

    assertThat(carrier.hasEffect(POISON)).isTrue();
    assertThat(reached.hasEffect(POISON)).isTrue();
    assertThat(reached.hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void theFirstLevelDoesNotSpread() {
    learn(1);
    bandolier(splash(POISON));
    int radius = blast().radius();
    carrier(radius + 0.5D);
    FakeLiving outside = zombie(radius + 3D, 0D);

    bench.advance(25);

    assertThat(outside.hasEffect(POISON)).isFalse();
  }

  /** A zombie {@code dx} from the centre already carrying the player's own Slowness. */
  private FakeLiving carrier(double dx) {
    FakeLiving carrier = zombie(dx, 0D);
    carrier.addEffect(EffectInstance.of(SLOWNESS, 400, 0));
    EffectOwners.record(carrier, SLOWNESS, bench.player.uuid(), 0);
    return carrier;
  }

  @Test
  void theThirdLevelLoadsTwoBrewsIntoOneCloud() {
    learn(3);
    bandolier(splash(POISON), splash(WEAKNESS));
    FakeLiving zombie = zombie(1D, 0D);

    blast();

    assertThat(zombie.hasEffect(POISON)).isTrue();
    assertThat(zombie.hasEffect(WEAKNESS)).isTrue();
  }

  @Test
  void aChargeWithNoDoseBlastsAsNormal() {
    learn(3);
    FakeLiving zombie = zombie(1D, 0D);

    blast();
    bench.advance(25);

    assertThat(center().isAir()).isTrue();
    assertThat(zombie.effects()).isEmpty();
  }

  @Test
  void beneficialBrewsNeverLoad() {
    learn(1);
    bandolier(splash(SPEED));
    FakeLiving zombie = zombie(1D, 0D);

    blast();

    assertThat(zombie.effects()).isEmpty();
    ItemRef loaded = AlchemistsBandolier.slots(bench.player, (ItemRef item) -> true, 1).getFirst().potion();
    assertThat(BrewingDoses.opened(loaded)).isFalse();
  }

  @Test
  void aStrangersBrewNeverLoads() {
    learn(1);
    ItemRef stranger = splash(POISON);
    Brews.stamp(stranger, UUID.randomUUID());
    bandolier(stranger);
    FakeLiving zombie = zombie(1D, 0D);

    blast();

    assertThat(zombie.effects()).isEmpty();
  }
}
