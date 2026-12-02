package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Brewing leading Ranged, third ability: an arrow Arrow Recovery gives back from a creature under one of your potions
 * may come back tipped with that potion. Arrow Recovery hands back a plain arrow a tick after the hit; this swaps one
 * of those for a tipped one.
 */
public final class TippedRecovery extends PairAbility<TippedRecovery.Config> {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id TIPPED_ARROW = Id.minecraft("tipped_arrow");
  private static final long DOSE_MILLIS = 30_000L;
  private static final double ARROW_SHARE = 0.125D;
  private final Map<UUID, Dose> doses = new ConcurrentHashMap<>();

  public TippedRecovery(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honeycomb"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0) {
      dose(thrower.uuid(), e.affected().keySet(), e.effects());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    UUID brewer = e.isCancelled() ? null : Brews.cloudBrewer(e.cloud());
    if (brewer == null) {
      return;
    }
    List<EffectInstance> effects = new ArrayList<>(e.customEffects());
    if (e.basePotion() != null) {
      effects.addAll(Brews.effects(PotionContents.of(e.basePotion())));
    }
    dose(brewer, e.affected(), effects);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(ProjectileHitEvent e) {
    if (doses.isEmpty() || !(e.hitEntity() instanceof LivingRef target) || !ARROW.equals(e.projectile().type())
        || !(e.projectile().shooter() instanceof PlayerRef shooter) || getActiveLevel(shooter) <= 0) {
      return;
    }
    Dose dose = doses.get(target.uuid());
    if (dose == null || !dose.brewer().equals(shooter.uuid()) || dose.until() < System.currentTimeMillis()) {
      return;
    }
    int before = plainArrows(shooter);
    AdaptApi.scheduler().runEntity(shooter, () -> {
      if (plainArrows(shooter) > before) {
        fire(shooter, null, shooter.location(), false, dose);
      }
    }, 2L);
  }

  @Override
  public Outcome run(BlockUse use) {
    Dose dose = context(Dose.class);
    if (dose == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    if (player.inventory().removeItem(ARROW, 1) <= 0) {
      return Outcome.MISSED;
    }
    List<EffectInstance> tipped = new ArrayList<>();
    for (EffectInstance effect : dose.effects()) {
      tipped.add(Brews.stretched(effect, ARROW_SHARE));
    }
    ItemRef arrow = AdaptApi.platform().host().items().create(TIPPED_ARROW, 1);
    arrow.setPotionContents(PotionContents.EMPTY.withCustomEffects(tipped));
    Brews.fly(arrow, use.center(), player);
    for (ItemRef leftover : player.inventory().addItem(arrow)) {
      player.world().dropItemNaturally(player.location().position(), leftover);
    }
    return Outcome.INSTANT;
  }

  private void dose(UUID brewer, Iterable<LivingRef> reached, List<EffectInstance> effects) {
    if (effects.isEmpty()) {
      return;
    }
    long now = System.currentTimeMillis();
    doses.values().removeIf((Dose dose) -> dose.until() < now);
    for (LivingRef living : reached) {
      if (!living.uuid().equals(brewer)) {
        doses.put(living.uuid(), new Dose(brewer, List.copyOf(effects), now + DOSE_MILLIS));
      }
    }
  }

  private static int plainArrows(PlayerRef player) {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (item != null && ARROW.equals(item.type())) {
        count += item.amount();
      }
    }
    return count;
  }

  /** A creature dosed by a player's brew, and when the mark runs out. */
  record Dose(UUID brewer, List<EffectInstance> effects, long until) {
  }

  @ConfigDescription("Arrows Arrow Recovery gives back from creatures under your potions may come back tipped.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a recovered arrow comes back tipped, at levels 1, 2 and 3.", impact = "Higher values tip more recovered arrows.")
    double[] chanceByLevel = {0.25D, 0.4D, 0.6D};
  }
}
