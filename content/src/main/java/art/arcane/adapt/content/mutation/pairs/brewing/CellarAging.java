package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Chronos, first ability: finished potions left in your stand keep aging, gaining a tenth of their
 * length each step up to a cap. A stand is remembered when one of your brews finishes in it; the most a player has
 * aging at once is bounded.
 */
public final class CellarAging extends PairAbility<CellarAging.Config> {
  static final DataKey<Integer> AGED = DataKey.adapt("cellar_aged", DataCodecs.INT);
  private static final int STEP_PERCENT = 10;
  private static final long ROUND_MILLIS = 30_000L;
  private final Map<BlockRef, Cask> casks = new ConcurrentHashMap<>();

  public CellarAging(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("barrel"));
    setInterval(ROUND_MILLIS);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().stepMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().capPercentByLevel, level) / 100D, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BrewEvent e) {
    UUID owner = e.isCancelled() ? null : BlockOwners.owner(e.block()).orElse(null);
    PlayerRef brewer = owner == null ? null : AdaptApi.platform().host().player(owner);
    if (brewer == null || getActiveLevel(brewer) <= 0) {
      return;
    }
    long caskCount = casks.values().stream().filter((Cask cask) -> cask.owner().equals(owner)).count();
    if (caskCount < getConfig().maxStandsPerPlayer || casks.containsKey(e.block())) {
      casks.put(e.block(), new Cask(owner, System.currentTimeMillis()));
    }
  }

  @Override
  public boolean hasTickDemand() {
    return !casks.isEmpty();
  }

  @Override
  public void onTick() {
    for (Map.Entry<BlockRef, Cask> entry : casks.entrySet()) {
      BlockRef block = entry.getKey();
      Cask cask = entry.getValue();
      AdaptApi.scheduler().runAt(block.location(), () -> age(block, cask));
    }
  }

  private void age(BlockRef block, Cask cask) {
    PlayerRef owner = AdaptApi.platform().host().player(cask.owner());
    Optional<BrewingStandRef> stand = block.brewingStand();
    if (stand.isEmpty() || owner == null || !cask.owner().equals(BlockOwners.owner(block).orElse(null))) {
      casks.remove(block, cask);
      return;
    }
    int level = getActiveLevel(owner);
    long step = byLevel(getConfig().stepMillisByLevel, Math.max(1, level));
    if (level <= 0 || System.currentTimeMillis() - cask.agedAt() < step) {
      return;
    }
    casks.replace(block, cask, new Cask(cask.owner(), cask.agedAt() + step));
    fire(owner, null, block.center(), false, stand.get());
  }

  @Override
  public Outcome run(BlockUse use) {
    BrewingStandRef stand = context(BrewingStandRef.class);
    if (stand == null) {
      return Outcome.MISSED;
    }
    int cap = byLevel(getConfig().capPercentByLevel, use.level());
    int aged = 0;
    for (int slot = 0; slot < BrewingStandRef.BOTTLE_SLOTS; slot++) {
      ItemRef potion = stand.bottle(slot);
      List<EffectInstance> effects = Brews.effects(potion);
      int done = potion.isEmpty() ? cap : potion.data().getOrDefault(AGED, 0);
      if (effects.isEmpty() || done >= cap) {
        continue;
      }
      int next = Math.min(cap, done + STEP_PERCENT);
      double grow = (100D + next) / (100D + done);
      List<EffectInstance> longer = new ArrayList<>(effects.size());
      for (EffectInstance effect : effects) {
        longer.add(Brews.stretched(effect, grow));
      }
      Brews.setEffects(potion, longer);
      potion.data().set(AGED, next);
      BrewingDeclarations.AGED.write(potion, next);
      ItemVariants.apply(potion, ItemVariants.AGED.get(Math.max(0, Math.min(ItemVariants.AGED.size(),
          (int) Math.ceil(ItemVariants.AGED.size() * next / (double) Math.max(1, cap)))) - 1));
      stand.setBottle(slot, potion);
      aged++;
    }
    if (aged <= 0) {
      return Outcome.MISSED;
    }
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.DUST_FILM), FxPriority.AMBIENT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback
        .particle(Particles.ENCHANT, 8, 0.3D, 0.3D, 0.3D, 0.1D, 0D));
    return Outcome.INSTANT;
  }

  private record Cask(UUID owner, long agedAt) {
  }

  @ConfigDescription("Finished potions left in your stand slowly gain length, up to a cap.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time per aging step at levels 1, 2 and 3, in milliseconds.", impact = "Lower values age potions faster.")
    long[] stepMillisByLevel = {600_000L, 420_000L, 300_000L};
    @ConfigDoc(value = "Most extra length aging gives at levels 1, 2 and 3, in percent.", impact = "Higher values let potions age longer.")
    int[] capPercentByLevel = {25, 50, 75};
    @ConfigDoc(value = "Most stands one player has aging at once.", impact = "Higher values age bigger cellars at more cost.")
    int maxStandsPerPlayer = 16;
  }
}
