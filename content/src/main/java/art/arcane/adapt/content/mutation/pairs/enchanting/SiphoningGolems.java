package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.HashSet;
import java.util.Set;

/**
 * Enchanting leading Golemancy, second ability: a mob in enchanted gear killed by your golem pays you part of the
 * experience Arcane Siphon would.
 */
public final class SiphoningGolems extends PairAbility<SiphoningGolems.Config> {
  private static final EquipmentSlot[] GEAR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET, EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND};

  public SiphoningGolems(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("soul_lantern"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    if (e.platformCancelled() || e.killer() != null || victim instanceof PlayerRef) {
      return;
    }
    LastDamage last = victim.lastDamage();
    PlayerRef owner = last == null ? null : GolemOwners.owner(last.damager());
    if (owner == null || getActiveLevel(owner) <= 0 || enchantments(victim) <= 0) {
      return;
    }
    fire(owner, null, victim.location(), Mutations.farmed(owner, victim), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    int enchantments = e == null ? 0 : enchantments(e.entity());
    int experience = (int) Math.round(enchantments * getConfig().experiencePerEnchantment
        * byLevel(getConfig().shareByLevel, use.level()));
    if (experience <= 0) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    owner.giveExp(experience);
    LastDamage last = e.entity().lastDamage();
    Loc corpse = e.entity().location().add(0, 1D, 0);
    Loc golem = last == null || last.damager() == null ? corpse : last.damager().location().add(0, 1D, 0);
    EnchantingCues.feed(this, golem, corpse, golem, AdaptParticles.GLYPH.type(), AdaptParticles.GLYPH.type(), null,
        FxPriority.AMBIENT, owner, (FxEmitter ignored) -> {
        });
    EnchantingCues.feed(this, owner.eyeLocation(), golem, owner.location().add(0, 1.1D, 0), AdaptParticles.RUNE_LINE.type(),
        AdaptParticles.GLYPH.type(), null, FxPriority.AMBIENT, owner, (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 6, 0, 0, 0, 0.3D, 0.03D));
    return Outcome.INSTANT;
  }

  /** How many different enchantments the mob's gear carries, as Arcane Siphon counts them. */
  private static int enchantments(LivingRef mob) {
    Set<Id> found = new HashSet<>();
    for (EquipmentSlot slot : GEAR) {
      ItemRef worn = mob.equipment(slot);
      if (worn != null && !worn.isEmpty()) {
        found.addAll(worn.enchantments().keySet());
      }
    }
    return found.size();
  }

  @ConfigDescription("Mobs in enchanted gear your golems kill pay you part of Arcane Siphon's experience.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Experience a full siphon pays for each enchantment on the mob's gear.", impact = "Higher values pay more experience.")
    double experiencePerEnchantment = 12D;
    @ConfigDoc(value = "Share of the siphon you get from a golem's kill at levels 1, 2 and 3.", impact = "Higher values pay more experience.")
    double[] shareByLevel = {0.3D, 0.5D, 0.7D};
  }
}
