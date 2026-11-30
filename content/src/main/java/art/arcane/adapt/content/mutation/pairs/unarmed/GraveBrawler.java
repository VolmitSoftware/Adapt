package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.CombatXp;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSecondWind;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Unarmed leading Excavation, third ability: a bare-hand kill on a Grave Digger mob can roll its loot again. */
public final class GraveBrawler extends PairAbility<GraveBrawler.Config> {
  public GraveBrawler(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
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

  @ConfigDescription("A bare-hand kill on a mob Grave Digger raised can roll its loot again.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of the second roll at levels 1, 2 and 3.", impact = "Higher values double the loot more often.")
    double[] chanceByLevel = {0.3D, 0.6D, 1D};
  }
}
