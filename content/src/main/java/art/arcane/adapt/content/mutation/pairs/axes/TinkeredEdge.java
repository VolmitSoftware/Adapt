package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.attribute.LegacyModifierKey;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Crafting, third ability: an axe combined from two axes in a crafting grid, as Tinkerer combines tools,
 * is marked and holds more Sunder: past Sundering Cleave's cap its hits add extra stacks of their own.
 */
public final class TinkeredEdge extends PairAbility<TinkeredEdge.Config> {
  private static final DataKey<Byte> TINKERED = DataKey.adapt("axes-tinkered-edge", DataCodecs.BYTE);
  private static final LegacyModifierKey EXTRA = LegacyModifierKey.of(Id.of("adapt", "axes-tinkered-edge"));
  private final Map<UUID, Layer> layers = new ConcurrentHashMap<>();

  public TinkeredEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
    requires(SunderingCleave.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraStacksByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    ItemRef result = e.currentItem();
    if (result == null || result.isEmpty() || !ItemKinds.isAxe(result) || getActiveLevel(player) <= 0) {
      return;
    }
    int axes = 0;
    for (ItemRef input : e.matrix()) {
      if (input == null || input.isEmpty()) {
        continue;
      }
      if (!input.type().equals(result.type())) {
        return;
      }
      axes++;
    }
    if (axes != 2) {
      return;
    }
    ItemRef marked = result.copy();
    marked.data().set(TINKERED, (byte) 1);
    e.setCurrentItem(marked);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit == null || !hit.attacker().inventory().mainHand().data().has(TINKERED)) {
      return;
    }
    PlayerRef player = hit.attacker();
    int cap = AxesKit.sunderCap(player);
    if (cap <= 0 || AxesKit.sunderStacks(player, hit.target()) < cap) {
      return;
    }
    fire(player, hit.target(), hit.target().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    SunderingCleave cleave = AxesKit.sunderingCleave(use.player());
    if (target == null || cleave == null || !target.hasAttribute(Attributes.ARMOR)) {
      return Outcome.MISSED;
    }
    int top = byLevel(getConfig().extraStacksByLevel, use.level());
    Layer old = layers.get(target.uuid());
    Layer layer = new Layer(Math.min(top, (old == null ? 0 : old.stacks()) + 1), old == null ? 1L : old.generation() + 1L);
    double shred = cleave.getShredPerStack(cleave.getActiveLevel(use.player()));
    if (!EXTRA.setTransient(target, Attributes.ARMOR, -(layer.stacks() * shred), AttributeOperation.ADD_VALUE)) {
      return Outcome.MISSED;
    }
    layers.put(target.uuid(), layer);
    AdaptApi.scheduler().runEntity(target, () -> fade(target, layer.generation()), getConfig().durationTicks,
        () -> layers.remove(target.uuid()));
    return Outcome.INSTANT;
  }

  private void fade(LivingRef target, long generation) {
    Layer layer = layers.get(target.uuid());
    if (layer != null && layer.generation() == generation) {
      EXTRA.remove(target, Attributes.ARMOR);
      layers.remove(target.uuid());
    }
  }

  private record Layer(int stacks, long generation) {
  }

  @Override
  public void unregister() {
    layers.clear();
    super.unregister();
  }

  @ConfigDescription("An axe combined from two axes holds more Sunder: past Sundering Cleave's cap it adds stacks of its own.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra Sunder stacks a marked axe can add past the cap at levels 1, 2 and 3.", impact = "Higher values strip more armor.")
    int[] extraStacksByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks the extra stacks last after the last hit that added one.", impact = "Higher values keep the extra shred longer.")
    int durationTicks = 120;
  }
}
