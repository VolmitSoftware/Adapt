package art.arcane.adapt.content.mutation.pairs.brewing;

import java.util.concurrent.ConcurrentHashMap;
import java.util.Set;
import java.util.ArrayList;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.value.Rgb;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Unarmed, first ability: Knuckle Tonic coats your fists with your drink. */
class KnuckleTonicTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private final Set<Id> shown = ConcurrentHashMap.newKeySet();
  private final List<LayerSpec> specs = new ArrayList<>();

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    AdaptPorts.install(LayerPort.class, new LayerPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public boolean show(EntityRef entity, LayerSpec spec) {
        shown.add(spec.layer());
        specs.add(spec);
        return true;
      }

      @Override
      public void hide(EntityRef entity, Id layer) {
        shown.remove(layer);
      }
    });
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillUnarmed.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    AdaptPorts.uninstall(LayerPort.class);
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void theFistLayerGoesWhenTheLastCoatedHitLands() {
    bench.ability("brewing", "unarmed", AbilitySlot.FIRST, 1);
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));
    assertThat(shown).contains(KnuckleTonic.FISTS);

    for (int hit = 0; hit < 5; hit++) {
      bench.kit.hit(bench.player, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 1.5D + hit), 2D, false);
    }

    assertThat(shown).doesNotContain(KnuckleTonic.FISTS);
  }

  @Test
  void theFistLayerGoesOnDeath() {
    bench.ability("brewing", "unarmed", AbilitySlot.FIRST, 1);
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));

    bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0,
        false, false, 0, 0, 0));

    assertThat(shown).doesNotContain(KnuckleTonic.FISTS);
  }

  @Test
  void theFistLayerGoesOnQuit() {
    bench.ability("brewing", "unarmed", AbilitySlot.FIRST, 1);
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));

    bench.adapt.post(new PlayerQuitEvent(bench.player));

    assertThat(shown).doesNotContain(KnuckleTonic.FISTS);
  }

  @Test
  void theFistLayerGoesWhenTheAbilityIsUnlearned() {
    bench.ability("brewing", "unarmed", AbilitySlot.FIRST, 1);
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));

    bench.kit.learn("brewing", "unarmed", AbilitySlot.FIRST, 0);

    assertThat(shown).doesNotContain(KnuckleTonic.FISTS);
  }

  @Test
  void aPoisonDrinkPoisonsTheNextFivePunchedMobs() {
    bench.ability("brewing", "unarmed", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "unarmed", AbilitySlot.FIRST, KnuckleTonic.class);
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));
    FakeLiving first = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    for (int hit = 0; hit < 5; hit++) {
      bench.kit.hit(bench.player, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 1.5D + hit), 2D, false);
    }
    bench.kit.hit(bench.player, first, 2D, false);

    assertThat(first.effect(BrewTestKit.POISON)).isNull();
  }

  @Test
  void theCoatGivesFourSecondsOfTheEffect() {
    bench.ability("brewing", "unarmed", AbilitySlot.FIRST, 1);
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.effect(BrewTestKit.POISON)).isEqualTo(EffectInstance.of(BrewTestKit.POISON, 80, 0));
  }

  @Test
  void aSwordHitPassesNothing() {
    bench.ability("brewing", "unarmed", AbilitySlot.FIRST, 3);
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));
    bench.player.holding(FakeItem.of("iron_sword"));
    FakeLiving zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.effect(BrewTestKit.POISON)).isNull();
  }

  @Test
  void theFistPipsGoOnlyToTheDrinkerAndCountDownPerHit() {
    bench.ability("brewing", "unarmed", AbilitySlot.FIRST, 1);
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));
    bench.kit.hit(bench.player, MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 1.5D), 2D, false);

    assertThat(specs).hasSize(2);
    assertThat(specs.get(0).value()).isEqualTo(5);
    assertThat(specs.get(1).value()).isEqualTo(4);
    assertThat(specs.get(0).viewers()).containsExactly(bench.player);
    assertThat(specs.get(1).viewers()).containsExactly(bench.player);
  }

  @Test
  void aCoatedPunchSendsTheBrewColourAndLandsOnTheTargetsNearSide() {
    bench.ability("brewing", "unarmed", AbilitySlot.FIRST, 1);
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "poison"));
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.KNUCKLE_SPARKS);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(cues).hasSize(1);
    AdaptEffectEvent cue = cues.getFirst();
    assertThat(cue.args().color("color", null)).isEqualTo(Rgb.of(0x87A363));
    assertThat(cue.args().vector("from", null)).isEqualTo(bench.player.location().position());
    assertThat(cue.location().y()).isEqualTo(SignatureBench.Y + zombie.height() * 0.6D);
    assertThat(cue.location().x()).isLessThan(3.5D);
  }
}
