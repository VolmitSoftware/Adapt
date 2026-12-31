package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryShield;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Seaborne, third ability: in rain or water, a hit Hungry Shield takes costs no food, up to a limit
 * a hit, and the rain soaks a little more of it.
 */
public final class RainShield extends PairAbility<RainShield.Config> {
  private final Map<UUID, Pantry> refunds = new ConcurrentHashMap<>();

  public RainShield(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
    requires(HerbalismHungryShield.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().soakByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().refundFoodByLevel, level), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.damage() <= 0D || getActiveLevel(player) <= 0
        || HerbalismParts.level(HerbalismHungryShield.ID, player) <= 0 || !HerbalismParts.wet(player)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void refund(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Pantry pantry = refunds.remove(player.uuid());
    if (pantry == null) {
      return;
    }
    int food = Math.min(pantry.food(), player.foodLevel() + pantry.limit());
    if (food > player.foodLevel()) {
      player.setFoodLevel(food);
    }
    if (pantry.saturation() > player.saturation()) {
      player.setSaturation(Math.min(pantry.saturation(), player.foodLevel()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    refunds.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    e.setDamage(Math.max(0D, e.damage() - byLevel(getConfig().soakByLevel, use.level())));
    refunds.put(player.uuid(), new Pantry(player.foodLevel(), player.saturation(),
        byLevel(getConfig().refundFoodByLevel, use.level())));
    cue(player.location().add(0D, 1D, 0D), new FxCue(Id.adapt("herbalism/rain_shield"), FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.SPLASH, 8, 0.4D));
    return Outcome.INSTANT;
  }

  private record Pantry(int food, float saturation, int limit) {
  }

  @ConfigDescription("While wet, hits Hungry Shield takes cost no food and soak more damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage the rain soaks from each hit at levels 1, 2 and 3.", impact = "Higher values take more off every wet hit.")
    double[] soakByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Most food a single hit gets back at levels 1, 2 and 3.", impact = "Higher values keep more food through heavy hits.")
    int[] refundFoodByLevel = {2, 3, 4};

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 2_500L, 2_000L};
    }
  }
}
