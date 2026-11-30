package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Taming, third ability: chopping logs coats your nearest pet in bark. It gets Bark Hide's absorption,
 * one stack per so many logs, which it loses as it takes hits.
 */
public final class BarkCoat extends PairAbility<BarkCoat.Config> {
  private static final String SLOT = "coat";
  private static final double POINTS_PER_STACK = 4D;
  private final Map<UUID, Integer> logs = new ConcurrentHashMap<>();

  public BarkCoat(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("birch_log"));
    needs(PlatformNeed.attribute(Attributes.MAX_ABSORPTION));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
    statLore(v, byLevel(getConfig().logsPerStackByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || !ItemKinds.isAxe(player.inventory().mainHand()) || !ItemKinds.isLog(e.block().type())
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    logs.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int chopped = logs.merge(player.uuid(), 1, Integer::sum);
    if (chopped < byLevel(getConfig().logsPerStackByLevel, use.level())) {
      return Outcome.MISSED;
    }
    List<LivingRef> pets = Pets.near(player, player.location(), getConfig().petRange);
    if (pets.isEmpty()) {
      return Outcome.MISSED;
    }
    logs.remove(player.uuid());
    LivingRef pet = pets.get(0);
    double cap = byLevel(getConfig().stacksByLevel, use.level()) * POINTS_PER_STACK;
    double next = Math.min(cap, pet.absorption() + POINTS_PER_STACK);
    AdaptAttributeService.get().applyTimed(pet, getId().toString(), SLOT, Attributes.MAX_ABSORPTION, cap,
        AttributeOperation.ADD_VALUE, getConfig().holdTicks);
    pet.setAbsorption(next);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Chopping logs coats your nearest pet in Bark Hide absorption.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most bark stacks a pet holds at levels 1, 2 and 3; each is two hearts.", impact = "Higher values pad pets more.")
    int[] stacksByLevel = {1, 2, 3};
    @ConfigDoc(value = "Logs per stack at levels 1, 2 and 3.", impact = "Lower values coat pets faster.")
    int[] logsPerStackByLevel = {8, 6, 4};
    @ConfigDoc(value = "Blocks around you the pet is found in.", impact = "Higher values reach pets farther off.")
    double petRange = 16D;
    @ConfigDoc(value = "Ticks the coat's ceiling lasts after the last stack.", impact = "Higher values keep the coat longer.")
    long holdTicks = 1_200L;
  }
}
