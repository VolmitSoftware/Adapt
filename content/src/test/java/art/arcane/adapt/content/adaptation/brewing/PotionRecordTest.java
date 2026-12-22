package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Effects that came from potions are recorded per player, replaced by newer potions and dropped on removal. */
class PotionRecordTest extends BrewHooksBase {
  private final PotionRecord.Listener listener = new PotionRecord.Listener();

  @Test
  void aDrinkRecordsEachLastingEffectAndANewerPotionReplacesIt() {
    listener.on(new PlayerItemConsumeEvent(bench.player, Potions.of(Potions.Type.REGULAR)
        .addEffect(EffectInstance.of(BrewHookKit.SPEED, 600, 0)).addEffect(EffectInstance.of(BrewHookKit.INSTANT_HEALTH, 1, 0))
        .build(), Hand.MAIN_HAND, null));

    assertThat(PotionRecord.given(bench.player, BrewHookKit.SPEED)).isEqualTo(new PotionRecord.Entry(0, 600));
    assertThat(PotionRecord.given(bench.player, BrewHookKit.INSTANT_HEALTH)).isNull();

    listener.on(BrewHookKit.splash(bench, Potions.of(Potions.Type.SPLASH)
        .addEffect(EffectInstance.of(BrewHookKit.SPEED, 400, 1)).build(), bench.player.location(), bench.player));
    assertThat(PotionRecord.given(bench.player, BrewHookKit.SPEED)).isEqualTo(new PotionRecord.Entry(1, 400));
  }

  @Test
  void aCloudRoundRecordsAndRemovingTheEffectDropsIt() {
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), bench.player.location()));
    listener.on(new AreaEffectCloudApplyEvent(cloud, null, null, List.of(EffectInstance.of(BrewHookKit.POISON, 200, 0)),
        List.<LivingRef>of(bench.player)));

    assertThat(PotionRecord.given(bench.player, BrewHookKit.POISON)).isNotNull();
    listener.on(new EntityPotionEffectEvent(bench.player, BrewHookKit.POISON, EffectInstance.of(BrewHookKit.POISON, 200, 0),
        null, EntityPotionEffectEvent.Action.REMOVED, EntityPotionEffectEvent.Cause.MILK));
    assertThat(PotionRecord.given(bench.player, BrewHookKit.POISON)).isNull();
  }
}
