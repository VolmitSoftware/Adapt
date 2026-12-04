package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.GolemMending;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Crafting, third ability: Golem Mending heals more when the ingot or block you mend with was
 * crafted by you. Items you craft carry your crafter's stamp.
 */
public final class TinkeredRepairs extends PairAbility<TinkeredRepairs.Config> {
  private static final DataKey<String> CRAFTER = DataKey.adapt("crafted-by", DataCodecs.STRING);
  private static final Set<Id> REPAIRS = Set.of(Id.minecraft("iron_ingot"), Id.minecraft("copper_ingot"), Id.minecraft("snow_block"),
      Id.minecraft("bone_meal"));
  private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

  public TinkeredRepairs(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_ingot"));
    requires(GolemMending.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healMultiplierByLevel, level), 2), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void unregister() {
    pending.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void stamp(CraftItemEvent e) {
    ItemRef result = e.currentItem();
    if (e.isCancelled() || result == null || result.isEmpty() || !REPAIRS.contains(result.type()) || getActiveLevel(e.player()) <= 0) {
      return;
    }
    ItemRef stamped = result.copy();
    if (!Declarations.registered() || !HerbalismDeclarations.HANDMADE.write(stamped, e.player().uuid())) {
      stamped.data().set(CRAFTER, e.player().uuid().toString());
    }
    e.setCurrentItem(stamped);
  }

  @Handle(priority = EventPriority.LOW)
  public void mend(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    ItemRef held = player.inventory().hand(e.hand());
    if (held == null || held.isEmpty() || !REPAIRS.contains(held.type()) || !(e.clicked() instanceof MobRef body)
        || !crafter(held, player) || getActiveLevel(player) <= 0) {
      return;
    }
    GolemHandle golem = Golems.of(body).orElse(null);
    if (golem != null && player.uuid().equals(golem.owner())) {
      fire(player, null, body.location(), Mutations.farmed(player, null), body);
    }
  }

  /** Whether the player crafted the stack: the registered handmade stamp, else the stored crafter key. */
  private static boolean crafter(ItemRef held, PlayerRef player) {
    return HerbalismDeclarations.HANDMADE.read(held).map(player.uuid()::equals).orElse(false)
        || player.uuid().toString().equals(held.data().get(CRAFTER));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityRegainHealthEvent e) {
    Pending mend = pending.remove(e.entity().uuid());
    if (mend != null && System.currentTimeMillis() <= mend.until() && e.amount() > 0D) {
      e.setAmount(e.amount() * mend.multiplier());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    MobRef body = context(MobRef.class);
    if (body == null) {
      return Outcome.MISSED;
    }
    if (pending.size() > 256) {
      long now = System.currentTimeMillis();
      pending.values().removeIf((Pending mend) -> mend.until() < now);
    }
    pending.put(body.uuid(), new Pending(byLevel(getConfig().healMultiplierByLevel, use.level()),
        System.currentTimeMillis() + getConfig().windowMillis));
    return Outcome.INSTANT;
  }

  private record Pending(double multiplier, long until) {
  }

  @ConfigDescription("Golem Mending heals more with ingots and blocks you crafted yourself.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Heal multiplier for a mend with an item you crafted, at levels 1, 2 and 3.", impact = "Higher values heal more per item.")
    double[] healMultiplierByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "How long after the click the mend counts, in milliseconds.", impact = "Raise it if mends land late on a busy server.")
    long windowMillis = 250L;
  }
}
