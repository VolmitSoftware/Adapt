package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.DeathLoot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Unarmed leading Hunter, third ability: what your Disarm knocks loose flies into your inventory, and the disarmed mob
 * can drop extra loot when it dies.
 */
public final class SnatchedWeapon extends DisarmAbility<SnatchedWeapon.Config> {
  private static final Id TROPHY = LayerLook.declare(Id.adapt("unarmed/trophy"), LayerLook.pips(0xE8C15A));
  private static final DataKey<Byte> DISARMED = DataKey.adapt("unarmed_snatched_weapon", DataCodecs.BYTE);
  private final DeathLoot loot = new DeathLoot();

  public SnatchedWeapon(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().extraRollByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void disarmed(PlayerRef player, LivingRef victim, ItemRef item, @Nullable ItemEntityRef dropped) {
    if (dropped != null) {
      fire(player, victim, victim.location(), Mutations.farmed(player, victim), dropped);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemEntityRef dropped = context(ItemEntityRef.class);
    PlayerRef player = use.player();
    if (dropped == null || !dropped.isValid()) {
      return Outcome.MISSED;
    }
    int amount = dropped.item().amount();
    UnarmedFx.flyIn(dropped.item(), dropped.location(), player);
    List<ItemRef> left = player.inventory().addItem(dropped.item().copy());
    if (!left.isEmpty() && left.get(0).amount() >= amount) {
      return Outcome.MISSED;
    }
    if (left.isEmpty()) {
      dropped.remove();
    } else {
      dropped.setItem(left.get(0));
    }
    LivingRef victim = use.target();
    if (victim != null) {
      victim.data().set(DISARMED, (byte) use.level());
      UnarmedFx.layer(victim, TROPHY, use.level(), null, 0, player);
    }
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    loot.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof LivingRef victim && victim.data().get(DISARMED) != null) {
      loot.lethal(e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    Byte level = victim.data().get(DISARMED);
    if (level == null) {
      return;
    }
    List<ItemRef> copyable = loot.copyable(e);
    PlayerRef killer = e.killer();
    if (copyable.isEmpty() || (killer != null && Mutations.farmed(killer, victim))
        || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().extraRollByLevel, level)) {
      return;
    }
    e.drops().add(copyable.get(ThreadLocalRandom.current().nextInt(copyable.size())).copy());
  }

  @ConfigDescription("What Disarm knocks loose flies into your inventory, and the disarmed mob can drop extra loot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of an extra loot roll when the disarmed mob dies, at levels 1, 2 and 3.", impact = "Higher values drop more loot.")
    double[] extraRollByLevel = {0.35D, 0.6D, 0.85D};
  }
}
