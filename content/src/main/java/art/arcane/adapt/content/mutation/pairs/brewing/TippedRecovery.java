package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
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
 * Brewing leading Ranged, third ability: your arrow hitting a monster under one of your potions may tip one of your
 * plain arrows with that potion. Each thrown bottle or cloud tips only a few arrows in total, however many creatures it
 * reached and however often a cloud reapplies.
 */
public final class TippedRecovery extends PairAbility<TippedRecovery.Config> {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id TIPPED_ARROW = Id.minecraft("tipped_arrow");
  private static final long DOSE_TICKS = 600L;
  private static final double ARROW_SHARE = 0.125D;
  private final Map<UUID, Dose> doses = new ConcurrentHashMap<>();
  private final Map<UUID, Tips> tipsUsed = new ConcurrentHashMap<>();

  public TippedRecovery(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honeycomb"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().tipsPerBottleByLevel, level)), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0) {
      dose(thrower.uuid(), e.potion().uuid(), e.affected().keySet(), e.effects());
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
    dose(brewer, e.cloud().uuid(), e.affected(), effects);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    if (doses.isEmpty() || !(e.hitEntity() instanceof LivingRef target) || !ARROW.equals(e.projectile().type())
        || !target.has(EntityTrait.MONSTER) || !(e.projectile().shooter() instanceof PlayerRef shooter)
        || getActiveLevel(shooter) <= 0 || Mutations.farmed(shooter, target)) {
      return;
    }
    Dose dose = doses.get(target.uuid());
    if (dose != null && dose.brewer().equals(shooter.uuid()) && dose.until() >= AdaptApi.platform().host().currentTick()) {
      fire(shooter, null, target.location(), false, dose);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Dose dose = context(Dose.class);
    Tips used = dose == null ? null : tipsUsed.get(dose.source());
    if (dose == null || (used != null && used.count() >= byLevel(getConfig().tipsPerBottleByLevel, use.level()))
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    if (player.inventory().removeItem(ARROW, 1) <= 0) {
      return Outcome.MISSED;
    }
    tipsUsed.merge(dose.source(), new Tips(1, dose.until()),
        (Tips old, Tips added) -> new Tips(old.count() + 1, Math.max(old.until(), added.until())));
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

  private void dose(UUID brewer, UUID source, Iterable<LivingRef> reached, List<EffectInstance> effects) {
    if (effects.isEmpty()) {
      return;
    }
    long now = AdaptApi.platform().host().currentTick();
    doses.values().removeIf((Dose dose) -> dose.until() < now);
    tipsUsed.values().removeIf((Tips tips) -> tips.until() < now);
    tipsUsed.computeIfPresent(source, (UUID bottle, Tips tips) -> new Tips(tips.count(), now + DOSE_TICKS));
    for (LivingRef living : reached) {
      if (!living.uuid().equals(brewer)) {
        doses.put(living.uuid(), new Dose(brewer, source, List.copyOf(effects), now + DOSE_TICKS));
      }
    }
  }

  /** Arrows a bottle or cloud has tipped, kept until its last application's doses could have run out. */
  private record Tips(int count, long until) {
  }

  /** A creature dosed by a player's brew, the bottle or cloud it came from, and the tick the mark runs out. */
  record Dose(UUID brewer, UUID source, List<EffectInstance> effects, long until) {
  }

  @ConfigDescription("Your arrows hitting monsters under your potions may tip your plain arrows, a few per potion.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a hit tips a plain arrow, at levels 1, 2 and 3.", impact = "Higher values tip arrows sooner.")
    double[] chanceByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most arrows one thrown potion or cloud can tip, at levels 1, 2 and 3.", impact = "Higher values get more tipped arrows from each potion.")
    int[] tipsPerBottleByLevel = {3, 5, 8};
  }
}
