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
import art.arcane.adapt.content.adaptation.hunter.HunterTrophySkinner;
import art.arcane.adapt.content.adaptation.hunter.HunterWounds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Brewing leading Hunter, first ability: a creature your splash or lingering brew reaches leaves a Blood Trail for you.
 * From the top level, killing it while the trail is live rolls Trophy Skinner's trophy as if the kill were clean.
 */
public final class ScentBrew extends PairAbility<ScentBrew.Config> {
  private static final double RANGE = 48D;
  private static final int MAX_TRACKED = 32;
  private final HunterWounds trails = new HunterWounds(this, (PlayerRef player) -> {
  });
  private final Map<UUID, Scent> scents = new ConcurrentHashMap<>();

  public ScentBrew(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
    setInterval(250L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().trailTicksByLevel, level) * 50L, 0), 1);
    statLore(v, level >= getConfig().cleanKillLevel ? "+" : "-", 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0 && !e.affected().isEmpty()) {
      fire(thrower, null, e.potion().location(), false, new Reach(List.copyOf(e.affected().keySet())));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    UUID brewer = e.isCancelled() ? null : Brews.cloudBrewer(e.cloud());
    PlayerRef owner = brewer == null ? null : AdaptApi.platform().host().player(brewer);
    if (owner != null && getActiveLevel(owner) > 0) {
      scent(owner, getActiveLevel(owner), e.affected());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    Scent scent = scents.remove(e.entity().uuid());
    PlayerRef killer = e.killer();
    if (scent == null || killer == null || !killer.uuid().equals(scent.hunter()) || scent.until() < System.currentTimeMillis()
        || scent.level() < getConfig().cleanKillLevel || Mutations.farmed(killer, e.entity())) {
      return;
    }
    HunterTrophySkinner skinner = PairAbility.owned(HunterTrophySkinner.ID, HunterTrophySkinner.class);
    if (skinner == null || !skinner.isEnabled()) {
      return;
    }
    int learned = Brews.parentLevel(skinner, killer);
    int level = Math.max(1, learned);
    double chance = learned > 0 ? skinner.getDropChance(level) : getConfig().unlearnedDropChance;
    if (ThreadLocalRandom.current().nextDouble() < chance) {
      ItemRef trophy = skinner.buildTrophyDrop(e.entity().type(), level, false);
      if (trophy != null) {
        e.drops().add(trophy);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    trails.forget(e.player().uuid());
  }

  @Override
  public boolean hasTickDemand() {
    return !trails.isEmpty();
  }

  @Override
  public void onTick() {
    trails.tick(MAX_TRACKED, new HunterWounds.Style(getConfig().trailThickness, getConfig().displayTicks));
  }

  @Override
  public Outcome run(BlockUse use) {
    Reach reach = context(Reach.class);
    return reach != null && scent(use.player(), use.level(), reach.reached()) > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private int scent(PlayerRef hunter, int level, Collection<LivingRef> reached) {
    long ticks = byLevel(getConfig().trailTicksByLevel, level);
    long until = System.currentTimeMillis() + (ticks * 50L);
    scents.values().removeIf((Scent scent) -> scent.until() < System.currentTimeMillis());
    int marked = 0;
    for (LivingRef living : reached) {
      if (living instanceof PlayerRef || living.uuid().equals(hunter.uuid())) {
        continue;
      }
      trails.mark(hunter, living, ticks, RANGE, MAX_TRACKED);
      scents.put(living.uuid(), new Scent(hunter.uuid(), level, until));
      marked++;
    }
    return marked;
  }

  private record Reach(List<LivingRef> reached) {
  }

  private record Scent(UUID hunter, int level, long until) {
  }

  @ConfigDescription("Creatures your splash or lingering brews reach leave a Blood Trail for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the trail lasts at levels 1, 2 and 3, in ticks.", impact = "Higher values keep prey trackable longer.")
    long[] trailTicksByLevel = {200L, 400L, 600L};
    @ConfigDoc(value = "Level from which a kill on the trail counts as clean for Trophy Skinner.", impact = "Lower values grant trophies sooner.")
    int cleanKillLevel = 3;
    @ConfigDoc(value = "Trophy chance on a clean kill when Trophy Skinner is not learned.", impact = "Higher values drop trophies more often without Trophy Skinner.")
    double unlearnedDropChance = 0.25D;
    @ConfigDoc(value = "Thickness of the trail line.", impact = "Higher values draw a bolder trail.")
    double trailThickness = 0.06D;
    @ConfigDoc(value = "How long each trail segment shows, in ticks.", impact = "Higher values leave segments up longer.")
    int displayTicks = 30;
  }
}
