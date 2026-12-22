package art.arcane.adapt.content.adaptation.brewing.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.content.adaptation.brewing.BrewHookKit;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Bandolier slot lookups and Witch's Shelf's hostile filter, radius, apply listener and point splash. */
class BrewingUpgradeHooksTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillSwords.class));
    BrewHookKit.registries(bench.platform);
    bench.kit.mutate("brewing", "swords");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private ItemRef own(EffectInstance effect) {
    return BrewHookKit.brewed(bench.player, Potions.Type.REGULAR, effect);
  }

  private void carryBandolier(ItemRef... potions) {
    MasterDistiller distiller = bench.upgrade("brewing", MasterDistiller.class, 1);
    AlchemistsBandolier bandolier = (AlchemistsBandolier) distiller.getTools().getFirst();
    AlchemistsBandolier.Data loaded = new AlchemistsBandolier.Data();
    loaded.potions = Base64.getEncoder().encodeToString(AdaptApi.platform().host().items().serializeItems(List.of(potions)));
    bench.player.inventory().setItem(5, bandolier.create(loaded));
  }

  @Test
  void slotLookupsSplitBeneficialAndHarmfulPotionsInSlotOrder() {
    carryBandolier(own(EffectInstance.of(BrewHookKit.POISON, 600, 0)), own(EffectInstance.of(BrewHookKit.SPEED, 600, 0)),
        own(EffectInstance.of(BrewHookKit.WITHER, 600, 0)));

    assertThat(AlchemistsBandolier.beneficialSlots(bench.player)).extracting(AlchemistsBandolier.Loaded::index).containsExactly(1);
    assertThat(AlchemistsBandolier.harmfulSlots(bench.player, 5)).extracting(AlchemistsBandolier.Loaded::index).containsExactly(0, 2);
    assertThat(AlchemistsBandolier.harmfulSlots(bench.player, 1)).extracting(AlchemistsBandolier.Loaded::index).containsExactly(0);
    assertThat(AlchemistsBandolier.slots(bench.player, (ItemRef potion) -> true, 9)).hasSize(3);
  }

  @Test
  void replaceWritesTheSlotBackAndAnEmptyBottleLeavesTheBandolier() {
    carryBandolier(own(EffectInstance.of(BrewHookKit.POISON, 600, 0)), own(EffectInstance.of(BrewHookKit.SPEED, 600, 0)));
    AlchemistsBandolier.Loaded poison = AlchemistsBandolier.harmfulSlots(bench.player, 1).getFirst();
    ItemRef stronger = own(EffectInstance.of(BrewHookKit.POISON, 900, 1));

    poison.bandolier().replace(bench.player, poison, stronger);

    AlchemistsBandolier.Loaded written = AlchemistsBandolier.harmfulSlots(bench.player, 1).getFirst();
    assertThat(written.index()).isZero();
    assertThat(Brews.effects(written.potion())).containsExactly(EffectInstance.of(BrewHookKit.POISON, 900, 1));

    written.bandolier().replace(bench.player, written, AdaptApi.platform().host().items().create(Id.minecraft("glass_bottle"), 1));

    assertThat(AlchemistsBandolier.harmfulSlots(bench.player, 5)).isEmpty();
    assertThat(AlchemistsBandolier.beneficialSlots(bench.player)).extracting(AlchemistsBandolier.Loaded::index).containsExactly(0);
  }

  @Test
  void carriedAndMatchingDosesSearchEveryBandolierSlotFirst() {
    carryBandolier(own(EffectInstance.of(BrewHookKit.POISON, 600, 0)), own(EffectInstance.of(BrewHookKit.REGENERATION, 600, 0)));
    bench.player.inventory().setItem(1, own(EffectInstance.of(BrewHookKit.REGENERATION, 300, 0)));

    BrewingDoses.Dose carried = BrewingDoses.findCarried(bench.player, (List<EffectInstance> effects) ->
        Brews.carries(effects, List.of(BrewHookKit.REGENERATION)));
    BrewingDoses.Dose matching = BrewingDoses.findMatching(bench.player, (ItemRef potion) ->
        Brews.carries(BrewingDoses.effects(potion), List.of(BrewHookKit.REGENERATION)));

    assertThat(carried.effects()).containsExactly(EffectInstance.of(BrewHookKit.REGENERATION, 600, 0));
    assertThat(matching.effects()).containsExactly(EffectInstance.of(BrewHookKit.REGENERATION, 600, 0));
    BrewingDoses.take(bench.player, carried);
    assertThat(AlchemistsBandolier.slots(bench.player, BrewingDoses::opened, 9)).extracting(AlchemistsBandolier.Loaded::index)
        .containsExactly(1);
  }

  @Test
  void hostileMeansAnUntamedEnemyMob() {
    assertThat(WitchsShelf.hostile(BrewHookKit.zombie(bench, 3.5D))).isTrue();
    assertThat(WitchsShelf.hostile(BrewHookKit.pet(bench, 2.5D))).isFalse();
    assertThat(WitchsShelf.hostile(bench.player)).isFalse();
    assertThat(WitchsShelf.hostile(null)).isFalse();
  }

  @Test
  void splashRadiusAddsTheShelfWideningForItsHolder() {
    assertThat(WitchsShelf.splashRadius(bench.player, 4D)).isEqualTo(4D);
    WitchsShelf shelf = bench.upgrade("brewing", WitchsShelf.class, 1);

    assertThat(WitchsShelf.splashRadius(bench.player, 4D)).isEqualTo(shelf.getSplashRadius(1));
    assertThat(WitchsShelf.splashRadius(bench.player, 3D)).isEqualTo(shelf.getSplashRadius(1) - 1D);
  }

  @Test
  void aScaledSplashReachesPastVanillaRangeAndReportsPoisonToApplyListeners() {
    WitchsShelf shelf = (WitchsShelf) AdaptApi.content().adaptation(WitchsShelf.ID).orElseThrow();
    FakeLiving near = BrewHookKit.zombie(bench, 2.5D);
    FakeLiving far = BrewHookKit.zombie(bench, 6.5D);
    FakeLiving beyond = BrewHookKit.zombie(bench, 12.5D);
    List<LivingRef> reported = new ArrayList<>();
    WitchsShelf.onApply(Id.adapt("test/apply"), (PlayerRef thrower, LivingRef target) -> reported.add(target));
    ItemRef potion = BrewHookKit.brewed(bench.player, Potions.Type.SPLASH, EffectInstance.of(BrewHookKit.POISON, 900, 0));
    PotionSplashEvent splash = BrewHookKit.splash(bench, potion, new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D), near);

    WitchsShelf.splashRadius(splash.potion().uuid(), 2D);
    shelf.scale(splash);
    WitchsShelf.onApply(Id.adapt("test/apply"), (PlayerRef thrower, LivingRef target) -> {
    });

    assertThat(far.effect(BrewHookKit.POISON)).isNotNull();
    assertThat(beyond.effect(BrewHookKit.POISON)).isNull();
    assertThat(near.effect(BrewHookKit.POISON)).isNull();
    assertThat(reported).containsExactly(far);
  }

  @Test
  void splashAtLaunchesTheThrownPotionAtThePointWithItsRadius() {
    Loc at = new Loc(bench.world, 8.5D, SignatureBench.Y + 1D, 0.5D);
    ItemRef potion = BrewHookKit.brewed(bench.player, Potions.Type.SPLASH, EffectInstance.of(BrewHookKit.POISON, 900, 0));

    ProjectileRef thrown = WitchsShelf.splashAt(bench.player, at, potion, 8D);

    assertThat(thrown).isNotNull();
    assertThat(thrown.location().distance(at)).isLessThan(0.01D);
    assertThat(Brews.brewedBy(thrown.item(), bench.player)).isTrue();
    assertThat(thrown.velocity().y()).isNegative();
    assertThat(WitchsShelf.splashAt(bench.player, at, own(EffectInstance.of(BrewHookKit.SPEED, 60, 0)), 4D)).isNull();
  }
}
