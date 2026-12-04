package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsBreachwright;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/** Kinetics leading Enchanting, first ability: a smash shuts off the highest enchantment on each armor piece of a mob. */
public final class EnchantBreaker extends PairAbility<EnchantBreaker.Config> {
  private static final Id CUE_SHATTER = Id.adapt("kinetics/rune_shatter");
  private static final Id LAYER_STRIPPED = LayerLook.declare(Id.adapt("kinetics/stripped_glint"), LayerLook.pips(0xC9A8FF));
  private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
  private static final Id BOOK = Id.minecraft("enchanted_book");
  private static final int MAX_TRACKED = 64;
  private final Map<UUID, Broken> broken = new ConcurrentHashMap<>();

  public EnchantBreaker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("book"));
    requires(KineticsBreachwright.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().offTicksByLevel, level) * 50D, 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().bookChanceByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    broken.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && !(e.target() instanceof PlayerRef) && getActiveLevel(p) > 0
        && KineticsKit.learned(KineticsBreachwright.ID, p) > 0 && !broken.containsKey(e.target().uuid())) {
      fire(p, e.target(), e.target().location(), Mutations.farmed(p, e.target()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    Broken held = broken.isEmpty() ? null : broken.remove(e.entity().uuid());
    if (held == null || e.killer() == null || !e.killer().uuid().equals(held.player()) || held.taken().isEmpty()
        || ThreadLocalRandom.current().nextDouble() >= held.bookChance()) {
      return;
    }
    Taken pick = held.taken().get(ThreadLocalRandom.current().nextInt(held.taken().size()));
    ItemRef book = AdaptApi.platform().host().items().create(BOOK);
    book.setStoredEnchantment(pick.enchantment(), pick.level());
    e.entity().world().dropItemNaturally(e.entity().location().position(), book);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null || !target.isValid() || broken.size() >= MAX_TRACKED) {
      return Outcome.MISSED;
    }
    List<Taken> taken = new ArrayList<>();
    for (EquipmentSlot slot : ARMOR) {
      ItemRef piece = target.equipment(slot);
      Map<Id, Integer> enchantments = piece == null || piece.isEmpty() ? Map.of() : piece.enchantments();
      Map.Entry<Id, Integer> highest = null;
      for (Map.Entry<Id, Integer> entry : enchantments.entrySet()) {
        if (highest == null || entry.getValue() > highest.getValue()) {
          highest = entry;
        }
      }
      if (highest != null) {
        piece.removeEnchantment(highest.getKey());
        target.setEquipment(slot, piece);
        taken.add(new Taken(slot, highest.getKey(), highest.getValue()));
      }
    }
    if (taken.isEmpty()) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().offTicksByLevel, use.level());
    Broken held = new Broken(use.player().uuid(), List.copyOf(taken), byLevel(getConfig().bookChanceByLevel, use.level()));
    broken.put(target.uuid(), held);
    if (LayerPort.current().available()) {
      LayerPort.current().show(target, LayerSpec.of(LAYER_STRIPPED).value(taken.size()).forTicks(ticks));
    }
    AdaptApi.scheduler().runEntity(target, () -> restore(target, held), ticks, () -> broken.remove(target.uuid(), held));
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(CUE_SHATTER, KineticsKit.args(this).integer("pieces", taken.size()).number("height", target.height()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> fx
        .particle(Particles.ENCHANT, 12, 0, 0.3D, 0, 0.6D, 0.2D));
    return Outcome.lasting(target, ticks);
  }

  private void restore(LivingRef target, Broken held) {
    broken.remove(target.uuid(), held);
    if (!target.isValid() || target.isDead()) {
      return;
    }
    for (Taken taken : held.taken()) {
      ItemRef piece = target.equipment(taken.slot());
      if (piece != null && !piece.isEmpty() && piece.enchantmentLevel(taken.enchantment()) <= 0) {
        piece.setEnchantment(taken.enchantment(), taken.level());
        target.setEquipment(taken.slot(), piece);
      }
    }
  }

  private record Taken(EquipmentSlot slot, Id enchantment, int level) {
  }

  private record Broken(UUID player, List<Taken> taken, double bookChance) {
  }

  @ConfigDescription("A landed mace smash shuts off the highest enchantment on each piece of a mob's armor for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time the enchantments stay off at levels 1, 2 and 3, in ticks.", impact = "Higher values leave the mob exposed longer.")
    int[] offTicksByLevel = {80, 140, 200};
    @ConfigDoc(value = "Chance a kill in that time drops one of them as a book at levels 1, 2 and 3.", impact = "Higher values give more books.")
    double[] bookChanceByLevel = {0D, 0D, 0.25D};
  }
}
