package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingSoulVault;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Rift, third ability: a kill landed by an unseen hit sends some of its drops straight into your ender
 * chest, as Void Magnet routes them. Cutpurse loot is handed over by Death Mark itself and stays in your inventory.
 */
public final class QuietSpoils extends PairAbility<QuietSpoils.Config> {
  private final Map<UUID, Strike> unseen = new ConcurrentHashMap<>();

  public QuietSpoils(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shulker_shell"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().dropsByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null || combat.target() instanceof PlayerRef || !StealthKit.unseenBy(combat.attacker(), combat.target())) {
      return;
    }
    if (unseen.size() > getConfig().maxTracked) {
      unseen.clear();
    }
    unseen.put(combat.target().uuid(), new Strike(combat.attacker().uuid(), System.currentTimeMillis()));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    Strike strike = unseen.remove(e.entity().uuid());
    PlayerRef killer = e.killer();
    if (strike == null || killer == null || e.entity() instanceof PlayerRef || !killer.uuid().equals(strike.player())
        || System.currentTimeMillis() - strike.at() > getConfig().strikeMillis || e.drops().isEmpty()
        || getActiveLevel(killer) <= 0) {
      return;
    }
    fire(killer, e.entity(), e.entity().location(), Mutations.farmed(killer, e.entity()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    int left = byLevel(getConfig().dropsByLevel, use.level());
    int sent = 0;
    List<ItemRef> drops = e.drops();
    for (ListIterator<ItemRef> it = drops.listIterator(); it.hasNext() && sent < left; ) {
      ItemRef drop = it.next();
      if (drop == null || drop.isEmpty() || EnchantingSoulVault.linked(drop)) {
        continue;
      }
      UnarmedFx.flyTo(drop.copy(), e.entity().location().add(0, 0.6D, 0), e.entity().location().add(0, 1, 0));
      List<ItemRef> overflow = player.enderChest().addItem(drop.copy());
      sent++;
      if (overflow.isEmpty()) {
        it.remove();
      } else {
        it.set(overflow.getFirst());
        break;
      }
    }
    if (sent == 0) {
      return Outcome.MISSED;
    }
    cue(e.entity().location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("rift_pull")), FxPriority.TRAIL,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.only(player).sound(Sounds.ENTITY_ITEM_PICKUP, 0.21F, 1.23F));
    return Outcome.INSTANT;
  }

  private record Strike(UUID player, long at) {
  }

  @ConfigDescription("A kill landed by an unseen hit sends some of its drops into your ender chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Drops sent to your ender chest per unseen kill at levels 1, 2 and 3.", impact = "Higher values send more of the loot away.")
    int[] dropsByLevel = {2, 3, 5};
    @ConfigDoc(value = "How recent the unseen hit must be when the mob dies, in milliseconds.", impact = "Higher values count kills that bled out later.")
    long strikeMillis = 1_000L;
    @ConfigDoc(value = "Struck mobs tracked at once before the record is cleared.", impact = "Bounds memory.")
    int maxTracked = 4096;
  }
}
