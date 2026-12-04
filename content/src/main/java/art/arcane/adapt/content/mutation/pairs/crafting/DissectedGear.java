package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;

/** Crafting leading Discovery, third ability: taking apart gear a mob dropped counts toward its Field Notes. */
public final class DissectedGear extends PairAbility<DissectedGear.Config> {
  private static final DataKey<String> SPECIES = DataKey.adapt("dropped_by_species", DataCodecs.STRING);
  /** Kills credited today per player, kept through a quit so a relog does not reset the daily cap. */
  private final Map<UUID, Tally> tallies = new ConcurrentHashMap<>();

  public DissectedGear(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
    requires(DiscoveryFieldNotes.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().killsByLevel, level)), 1);
    statLore(v, Format.f(getConfig().dailyCap), 2);
  }

  @Override
  public void unregister() {
    tallies.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerQuitEvent e) {
    LocalDate today = LocalDate.now();
    tallies.values().removeIf((Tally tally) -> !tally.counts(today));
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDeathEvent e) {
    if (e.killer() == null || e.entity() instanceof PlayerRef) {
      return;
    }
    String species = e.entity().type().toString();
    for (ItemRef drop : e.drops()) {
      if (drop != null && !drop.isEmpty() && (drop.maxStackSize() == 1 || drop.maxDamage() > 0)) {
        drop.data().set(SPECIES, species);
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.hand() == Hand.OFF_HAND) {
      return;
    }
    if (salvage(e.player())) {
      e.setCancelled(true);
    }
  }

  private boolean salvage(PlayerRef player) {
    if (!player.isSneaking() || !Salvage.SHEARS.equals(player.inventory().mainHand().type())
        || getActiveLevel(player) <= 0) {
      return false;
    }
    ItemEntityRef drop = Salvage.lookedAt(player);
    if (drop == null || drop.item().data().get(SPECIES) == null || !canSnatchItem(player, drop)) {
      return false;
    }
    return Salvage.attempt(player, drop, () -> confirm(player, "salvage:" + drop.uuid(), drop.item()),
        () -> fire(player, null, drop.location(), false, drop));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemEntityRef drop = context(ItemEntityRef.class);
    PlayerProfile profile = getPlayer(player);
    if (drop == null || !drop.isValid() || profile == null || !Parents.learned(player, DiscoveryFieldNotes.ID)) {
      return Outcome.MISSED;
    }
    ItemRef source = drop.item().copy();
    String species = source.data().get(SPECIES);
    List<ItemRef> materials = Salvage.materials(source, 0.5D);
    if (species == null || materials.isEmpty()) {
      return Outcome.MISSED;
    }
    Tally tally = tallies.computeIfAbsent(player.uuid(), (UUID id) -> new Tally());
    int kills = tally.claim(species, byLevel(getConfig().killsByLevel, use.level()), getConfig().dailyCap);
    for (int kill = 0; kill < kills; kill++) {
      SpeciesNotes.record(profile, Id.parse(species), getConfig().bonusPerKill, getConfig().speciesCap);
    }
    Salvage.replace(drop, materials);
    Salvage.wear(player, player.inventory().mainHand(), 8 * source.amount());
    cue(drop.location(), CraftingDeconstruction.deconstructCue(source, false, false, null), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.itemCrack(source), 14, 0, 0, 0, 0.15D, 0.15D)
        .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.8F, 0.9F));
    return Outcome.INSTANT;
  }

  /** Kills credited today per species, reset when the day changes. */
  static final class Tally {
    private LocalDate day = LocalDate.now();
    private final Map<String, Integer> counted = new HashMap<>();

    synchronized boolean counts(LocalDate today) {
      return day.equals(today);
    }

    synchronized int claim(String species, int wanted, int cap) {
      LocalDate today = LocalDate.now();
      if (!today.equals(day)) {
        day = today;
        counted.clear();
      }
      int already = counted.getOrDefault(species, 0);
      int granted = Math.max(0, Math.min(wanted, cap - already));
      counted.put(species, already + granted);
      return granted;
    }
  }

  @ConfigDescription("Taking apart gear a mob dropped counts toward that species' Field Notes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Kills counted per piece taken apart at levels 1, 2 and 3.", impact = "Higher values fill Field Notes faster.")
    int[] killsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Most kills a day counted this way for one species.", impact = "Higher values let more gear count each day.")
    int dailyCap = 10;
    @ConfigDoc(value = "Field Notes bonus banked per counted kill, as Field Notes banks for a real kill.", impact = "Higher values bank damage faster.")
    double bonusPerKill = 0.15D;
    @ConfigDoc(value = "Most Field Notes bonus this can bank for one species.", impact = "Higher values let dissection bank more damage.")
    double speciesCap = 2D;
  }
}
