package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Discovery, third ability: Specimen Jar bottles a studied creature's essence in your awkward potion. */
class SpecimenJarTest {
  private static final Id AWKWARD = Id.minecraft("awkward");
  private static final Id POTION = Id.minecraft("potion");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillDiscovery.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void anAwkwardPotionBecomesTheSpeciesEssence() {
    bench.ability("brewing", "discovery", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "discovery", AbilitySlot.THIRD, SpecimenJar.class);
    FakeLiving dolphin = studied("dolphin");
    bench.player.holding(awkward());
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.SPECIMEN_JAR);

    PlayerInteractEntityEvent use = use(dolphin);

    ItemRef essence = bench.player.inventory().mainHand();
    assertThat(use.isCancelled()).isTrue();
    assertThat(essence.type()).isEqualTo(POTION);
    assertThat(essence.potionContents().orElseThrow().customEffects())
        .containsExactly(EffectInstance.of(BrewTestKit.DOLPHINS_GRACE, 9600, 0).withParticles(true));
    assertThat(essence.data().get(SpecimenJar.ESSENCE)).isEqualTo("minecraft:dolphin");
    assertThat(Brews.brewedBy(essence, bench.player)).isTrue();
    assertThat(cues).hasSize(1);
  }

  @Test
  void aHigherLevelUnlocksMoreSpecies() {
    bench.ability("brewing", "discovery", AbilitySlot.THIRD, 1);
    FakeLiving breeze = studied("breeze");
    bench.player.holding(awkward());
    use(breeze);
    assertThat(bench.player.inventory().mainHand().potionContents().orElseThrow().potion()).isEqualTo(AWKWARD);

    bench.kit.learn("brewing", "discovery", AbilitySlot.THIRD, 2);
    use(breeze);

    assertThat(bench.player.inventory().mainHand().potionContents().orElseThrow().customEffects())
        .containsExactly(EffectInstance.of(BrewTestKit.JUMP_BOOST, 9600, 2).withParticles(true));
  }

  @Test
  void theTopLevelBottlesASplashEssenceWhileSneaking() {
    bench.ability("brewing", "discovery", AbilitySlot.THIRD, 3);
    FakeLiving golem = studied("iron_golem");
    bench.player.holding(awkward());
    bench.player.setSneaking(true);

    use(golem);

    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("splash_potion"));
  }

  @Test
  void aPlainGlassBottleDoesNothing() {
    bench.ability("brewing", "discovery", AbilitySlot.THIRD, 3);
    FakeLiving dolphin = studied("dolphin");
    bench.player.holding(FakeItem.of("glass_bottle"));

    PlayerInteractEntityEvent use = use(dolphin);

    assertThat(use.isCancelled()).isFalse();
    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("glass_bottle"));
  }

  @Test
  void anEssenceCannotBeBottledAgain() {
    bench.ability("brewing", "discovery", AbilitySlot.THIRD, 3);
    bench.player.holding(awkward());
    use(studied("dolphin"));
    ItemRef essence = bench.player.inventory().mainHand();

    use(studied("iron_golem"));

    assertThat(bench.player.inventory().mainHand().potionContents().orElseThrow().customEffects())
        .isEqualTo(essence.potionContents().orElseThrow().customEffects());
  }

  @Test
  void anUnstudiedSpeciesIsRefused() {
    bench.ability("brewing", "discovery", AbilitySlot.THIRD, 3);
    FakeLiving dolphin = creature("dolphin");
    bench.player.holding(awkward());

    use(dolphin);

    assertThat(bench.player.inventory().mainHand().potionContents().orElseThrow().customEffects()).isEmpty();
  }

  @Test
  void theSameCreatureIsRefusedWithinTenMinutes() {
    bench.ability("brewing", "discovery", AbilitySlot.THIRD, 3);
    FakeLiving dolphin = studied("dolphin");
    bench.player.holding(awkward());
    use(dolphin);
    bench.player.holding(awkward());

    use(dolphin);

    assertThat(bench.player.inventory().mainHand().potionContents().orElseThrow().customEffects()).isEmpty();
    FakeLiving other = creature("dolphin");
    use(other);
    assertThat(bench.player.inventory().mainHand().data().has(SpecimenJar.ESSENCE)).isTrue();
  }

  @Test
  void aSpawnerOrBredCreatureIsRefused() {
    bench.ability("brewing", "discovery", AbilitySlot.THIRD, 3);
    FakeLiving fromSpawner = studied("dolphin");
    MobOrigin.record(fromSpawner, CreatureSpawnEvent.Reason.SPAWNER);
    FakeLiving bred = creature("dolphin");
    MobOrigin.record(bred, CreatureSpawnEvent.Reason.BREEDING);
    bench.player.holding(awkward());

    use(fromSpawner);
    use(bred);

    assertThat(bench.player.inventory().mainHand().potionContents().orElseThrow().customEffects()).isEmpty();
  }

  @Test
  void noEssenceGrantsHeroOfTheVillage() {
    bench.ability("brewing", "discovery", AbilitySlot.THIRD, 3);
    SpecimenJar jar = bench.handler("brewing", "discovery", AbilitySlot.THIRD, SpecimenJar.class);
    FakeLiving villager = studied("villager");
    bench.player.holding(awkward());

    use(villager);

    assertThat(bench.player.inventory().mainHand().potionContents().orElseThrow().customEffects()).isEmpty();
    assertThat(jar.getConfig().essences).hasSize(13).noneMatch((String row) -> row.contains("hero_of_the_village"));
  }

  @Test
  void anEssenceTakesRedstoneAtAStandOnce() {
    bench.ability("brewing", "discovery", AbilitySlot.THIRD, 3);
    FakeLiving dolphin = studied("dolphin");
    bench.player.holding(awkward());
    use(dolphin);
    ItemRef essence = bench.player.inventory().mainHand();
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);

    ItemRef extended = brew(stand, essence, "redstone", "mundane");

    assertThat(extended.potionContents().orElseThrow().customEffects())
        .containsExactly(EffectInstance.of(BrewTestKit.DOLPHINS_GRACE, 19200, 0).withParticles(true));
    ItemRef again = brew(stand, extended, "glowstone_dust", "thick");
    assertThat(again.potionContents().orElseThrow().customEffects())
        .containsExactly(EffectInstance.of(BrewTestKit.DOLPHINS_GRACE, 19200, 0).withParticles(true));
  }

  @Test
  void anEssenceTakesGlowstoneForAStrongerShorterBottle() {
    bench.ability("brewing", "discovery", AbilitySlot.THIRD, 3);
    FakeLiving horse = studied("horse");
    bench.player.holding(awkward());
    use(horse);
    BlockRef stand = bench.world.set(0, SignatureBench.Y, 3, "brewing_stand").blockAt(0, SignatureBench.Y, 3);

    ItemRef stronger = brew(stand, bench.player.inventory().mainHand(), "glowstone_dust", "thick");

    assertThat(stronger.potionContents().orElseThrow().customEffects())
        .containsExactly(EffectInstance.of(BrewTestKit.SPEED, 4800, 2).withParticles(true));
  }

  private ItemRef brew(BlockRef stand, ItemRef input, String ingredient, String vanillaResult) {
    ItemRef result = input.copy();
    result.setPotionContents(result.potionContents().orElseThrow().withPotion(Id.minecraft(vanillaResult)));
    List<ItemRef> results = new ArrayList<>(List.of(result));
    BrewEvent brew = bench.adapt.post(new BrewEvent(stand, FakeItem.of(ingredient), List.of(input), results, 10, 0));
    return brew.results().getFirst();
  }

  private static ItemRef awkward() {
    return Potions.vanilla(Potions.Type.REGULAR, AWKWARD);
  }

  private FakeLiving studied(String type) {
    FakeLiving creature = creature(type);
    SpeciesNotes.record(PlayerApi.profile(bench.profile), creature.type(), 0.15D, 10D);
    return creature;
  }

  private FakeLiving creature(String type) {
    return bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(bench.world, 3.5D, SignatureBench.Y, 0.5D)));
  }

  private PlayerInteractEntityEvent use(FakeLiving creature) {
    return bench.adapt.post(new PlayerInteractEntityEvent(bench.player, creature, Hand.MAIN_HAND, Vec3.ZERO));
  }
}
