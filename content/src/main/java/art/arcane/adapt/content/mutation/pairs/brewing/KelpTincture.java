package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.adaptation.brewing.BrewResults;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Brewing leading Seaborne, second ability: your stand takes sea reagents. Dried kelp brews an awkward potion into a
 * Brine Draught, Brine Skin's regeneration whenever the drinker is in water, and a nautilus shell brews a Tide Draught
 * that gives Dolphin's Grace. The higher the level, the stronger and longer the draught.
 */
public final class KelpTincture extends PairAbility<KelpTincture.Config> {
  static final DataKey<String> DRAUGHT = DataKey.adapt("sea_draught", DataCodecs.STRING);
  static final DataKey<Integer> DRAUGHT_TICKS = DataKey.adapt("sea_draught_ticks", DataCodecs.INT);
  static final DataKey<Integer> DRAUGHT_LEVEL = DataKey.adapt("sea_draught_level", DataCodecs.INT);
  private static final String BRINE = "brine";
  private static final String TIDE = "tide";
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Id DOLPHINS_GRACE = Id.minecraft("dolphins_grace");
  private static final int PULSE_TICKS = 40;
  private final BrewingRecipe brine;
  private final BrewingRecipe tide;
  private final Map<UUID, TaskHandle> soaks = new ConcurrentHashMap<>();

  public KelpTincture(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dried_kelp"));
    brine = recipe(slot, BRINE, Id.minecraft("dried_kelp"), Rgb.of(0x2E8B57));
    tide = recipe(slot, TIDE, Id.minecraft("nautilus_shell"), Rgb.of(0x40E0D0));
    registerBrewingRecipe(brine);
    registerBrewingRecipe(tide);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().draughtTicksByLevel, level) * 50L, 0), 1);
    statLore(v, Format.f(byLevel(getConfig().strengthByLevel, level)), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(AdaptBrewCompleteEvent e) {
    BrewingRecipe recipe = StandBrews.recipe(this, e);
    PlayerRef brewer = recipe == null ? null : StandBrews.brewer(e);
    Optional<BrewingStandRef> stand = StandBrews.stand(e);
    int level = brewer == null ? 0 : getActiveLevel(brewer);
    if (stand.isEmpty() || level <= 0) {
      return;
    }
    for (int slot : StandBrews.filled(stand.get(), recipe)) {
      ItemRef bottle = stand.get().bottle(slot);
      bottle.data().set(DRAUGHT_TICKS, byLevel(getConfig().draughtTicksByLevel, level));
      bottle.data().set(DRAUGHT_LEVEL, byLevel(getConfig().strengthByLevel, level));
      stand.get().setBottle(slot, bottle);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    if (e.isCancelled() || !e.item().data().has(DRAUGHT)) {
      return;
    }
    if (getActiveLevel(e.player()) > 0) {
      fire(e.player(), null, e.player().location(), false, e);
    } else {
      drink(e.player(), e.item());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    TaskHandle soak = soaks.remove(e.player().uuid());
    if (soak != null) {
      soak.cancel();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    drink(use.player(), e.item());
    return Outcome.INSTANT;
  }

  private void drink(PlayerRef player, ItemRef item) {
    int ticks = item.data().getOrDefault(DRAUGHT_TICKS, byLevel(getConfig().draughtTicksByLevel, 1));
    int amplifier = Math.max(0, item.data().getOrDefault(DRAUGHT_LEVEL, 1) - 1);
    if (TIDE.equals(item.data().get(DRAUGHT))) {
      Brews.give(player, EffectInstance.of(DOLPHINS_GRACE, ticks, amplifier));
      return;
    }
    TaskHandle previous = soaks.remove(player.uuid());
    if (previous != null) {
      previous.cancel();
    }
    AtomicInteger pulses = new AtomicInteger(Math.max(1, ticks / PULSE_TICKS));
    AtomicBoolean healing = new AtomicBoolean();
    TaskHandle soak = AdaptApi.scheduler().repeatEntity(player, () -> {
      // Each pulse outlasts the gap to the next, so a missing effect was cleared by milk, death or a command.
      if (pulses.decrementAndGet() < 0 || !player.isOnline() || (healing.get() && !player.hasEffect(REGENERATION))) {
        TaskHandle done = soaks.remove(player.uuid());
        if (done != null) {
          done.cancel();
        }
        return;
      }
      healing.set(player.isInWater());
      if (healing.get()) {
        Brews.give(player, EffectInstance.of(REGENERATION, PULSE_TICKS + 10, amplifier));
      }
    }, 0L, PULSE_TICKS, () -> soaks.remove(player.uuid()));
    soaks.put(player.uuid(), soak);
  }

  private BrewingRecipe recipe(MutationSlot slot, String kind, Id reagent, Rgb color) {
    ItemRef draught = BrewResults.result(Id.adapt(kind + "_draught"), () -> Potions.of(Potions.Type.REGULAR)
        .setName(Text.key(PairMessages.signatureKey(slot) + "." + kind).resolve()).setColor(color).build());
    draught.data().set(DRAUGHT, kind);
    return new BrewingRecipe(Id.adapt("brewing-" + kind + "-draught"), reagent,
        Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("awkward")), draught, 400, 20);
  }

  @ConfigDescription("Dried kelp and nautilus shells brew Brine and Tide Draughts for life in the water.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a draught lasts when brewed at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the draught going longer.")
    int[] draughtTicksByLevel = {2400, 4800, 7200};
    @ConfigDoc(value = "Strength of Brine Skin's regeneration and Dolphin's Grace at levels 1, 2 and 3.", impact = "Higher values heal and swim faster.")
    int[] strengthByLevel = {1, 2, 2};
  }
}
