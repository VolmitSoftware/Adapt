package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.CombatXp;
import art.arcane.adapt.content.adaptation.excavation.ExcavationGraveDigger;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSecondWind;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.excavation.Graves;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Unarmed leading Excavation, third ability: a bare-hand kill on a grave mob can roll its loot again. Inside the
 * mutation Grave Digger is fused into Gravekeeper, which opens no graves, so earthen shovel digs open the ability's own.
 */
public final class GraveBrawler extends PairAbility<GraveBrawler.Config> {
  private final Map<UUID, Long> graveReady = new ConcurrentHashMap<>();

  public GraveBrawler(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || Mutations.farmed(e.block()) || !Graves.rolls(e, getConfig().graveChance)) {
      return;
    }
    long now = System.currentTimeMillis();
    if (graveReady.getOrDefault(player.uuid(), 0L) <= now) {
      graveReady.put(player.uuid(), now + getConfig().graveCooldownMillis);
      ExcavationGraveDigger.raiseGrave(player, e.block().location());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    graveReady.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef player = e.entity() instanceof PlayerRef ? null : UnarmedSecondWind.directPlayerKiller(e);
    if (player != null && CombatXp.isGraveMob(e.entity()) && UnarmedKit.bareHanded(player) && getActiveLevel(player) > 0
        && !e.drops().isEmpty()) {
      fire(player, null, e.entity().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    List<ItemRef> again = new ArrayList<>();
    for (ItemRef drop : e.drops()) {
      again.add(drop.copy());
    }
    e.drops().addAll(again);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Earthen digs open graves; a bare-hand kill on a grave mob can roll its loot again.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance an earthen shovel dig opens a grave.", impact = "Higher values raise more grave mobs.")
    double graveChance = 0.03D;
    @ConfigDoc(value = "Milliseconds between graves for one player.", impact = "Higher values space graves out.")
    long graveCooldownMillis = 20_000L;
    @ConfigDoc(value = "Chance of the second roll at levels 1, 2 and 3.", impact = "Higher values double the loot more often.")
    double[] chanceByLevel = {0.3D, 0.6D, 1D};
  }
}
